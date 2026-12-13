package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ads.VyroxUnityAdManager
import com.example.data.provider.DirectoryFetchResult
import com.example.data.repository.VyroxRepository
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionErrorCategory
import com.example.domain.model.ConnectionHistoryRecord
import com.example.domain.model.ConnectionState
import com.example.domain.model.DiagnosticItemResult
import com.example.domain.model.DiagnosticStatus
import com.example.domain.model.HistoryOutcome
import com.example.domain.model.NetworkDiagnosticsState
import com.example.domain.model.NotificationEventType
import com.example.domain.model.NotificationRecord
import com.example.domain.model.ServerDirectoryState
import com.example.domain.model.ThemeMode
import com.example.domain.model.VpnProtocol
import com.example.domain.model.VpnServer
import com.example.domain.smart.RetryBackoffPolicy
import com.example.domain.smart.SmartAutoSelector
import com.example.notifications.VyroxEngagementNotificationEngine
import com.example.notifications.VyroxPushScheduler
import com.example.vpn.VpnConnectionBus
import com.example.vpn.VyroxOpenVpnController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiOneShotEvent {
    data object RequestAndroidVpnConsent : UiOneShotEvent
    data class ShowMessage(val text: String) : UiOneShotEvent
    data object NavigateToError : UiOneShotEvent
    data object ShowPostConnectInterstitial : UiOneShotEvent
    data class ShowDisconnectRewardedAd(val serverToRestoreIfSkipped: VpnServer) : UiOneShotEvent
}

class VyroxViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = VyroxRepository(appContext)
    val unityAdManager = VyroxUnityAdManager(appContext)

    private val vpnController = VyroxOpenVpnController(
        context = appContext,
        onConnectedCallback = { connectedServer ->
            viewModelScope.launch {
                repository.recordServerConnectedUsage(connectedServer.id)
            }
        }
    )

    val settings: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    val servers: StateFlow<List<VpnServer>> = repository.serversFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val history: StateFlow<List<ConnectionHistoryRecord>> = repository.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val notifications: StateFlow<List<NotificationRecord>> = repository.notificationsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val connectionState: StateFlow<ConnectionState> = VpnConnectionBus.state

    private val _directoryState = MutableStateFlow(ServerDirectoryState.IDLE)
    val directoryState: StateFlow<ServerDirectoryState> = _directoryState.asStateFlow()

    private val _directoryNotice = MutableStateFlow<String?>(null)
    val directoryNotice: StateFlow<String?> = _directoryNotice.asStateFlow()

    private val _diagnostics = MutableStateFlow(NetworkDiagnosticsState())
    val diagnostics: StateFlow<NetworkDiagnosticsState> = _diagnostics.asStateFlow()

    private val _isPublicIpRevealed = MutableStateFlow(false)
    val isPublicIpRevealed: StateFlow<Boolean> = _isPublicIpRevealed.asStateFlow()

    private val _verifiedPublicIp = MutableStateFlow<String?>(null)
    val verifiedPublicIp: StateFlow<String?> = _verifiedPublicIp.asStateFlow()

    private val _isFetchingIp = MutableStateFlow(false)
    val isFetchingIp: StateFlow<Boolean> = _isFetchingIp.asStateFlow()

    private val _events = MutableSharedFlow<UiOneShotEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private var userInitiatedDisconnect = false
    private var suppressNextConnectInterstitial = false
    private var suppressNextDisconnectRewarded = false
    private var lastInterstitialSessionStartMs = 0L
    private var failoverJob: Job? = null
    private var connectJob: Job? = null
    private var refreshJob: Job? = null
    private var pendingServerForConsent: VpnServer? = null
    private val attemptedServerIds = mutableSetOf<String>()
    private var currentAttemptCount = 0
    private var lastConnectedSessionStartMs: Long? = null
    private var lastConnectedServer: VpnServer? = null
    private var lastRefreshRequestMs: Long = 0L

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            val current = connectionState.value
            if (current is ConnectionState.Connected && !userInitiatedDisconnect) {
                viewModelScope.launch {
                    if (!repository.diagnosticsRunner.hasActiveInternet()) {
                        repository.logNotification(
                            NotificationEventType.FAILED,
                            "Network Interrupted",
                            "Device internet connectivity was lost. Auto-reconnect will resume once online."
                        )
                    }
                }
            }
        }

        override fun onAvailable(network: Network) {
            unityAdManager.onNetworkAvailable()
            val current = connectionState.value
            if (current is ConnectionState.Failed &&
                current.category == ConnectionErrorCategory.NETWORK_UNAVAILABLE &&
                settings.value.autoReconnect &&
                !userInitiatedDisconnect
            ) {
                viewModelScope.launch {
                    initiateConnectFlow(isAutoRetry = true)
                }
            } else if (servers.value.isEmpty() && _directoryState.value != ServerDirectoryState.LOADING) {
                refreshServers(manual = false)
            }
        }
    }

    init {
        unityAdManager.initialize()
        observeServersDirectoryState()
        observeConnectionLifecycleForHistoryAndFailover()
        registerNetworkMonitor()
        autoDiscoverServersOnStartup()
    }

    private fun autoDiscoverServersOnStartup() {
        viewModelScope.launch {
            repository.settingsStore.recordAppOpened()
            val currentSettings = repository.settingsFlow.first()
            if (currentSettings.dailyPushNotifications) {
                VyroxPushScheduler.scheduleAll(appContext)
            } else {
                VyroxPushScheduler.cancelAll(appContext)
            }

            val cachedServers = repository.serversFlow.first()
            val now = System.currentTimeMillis()
            val cacheAgeMs = now - currentSettings.lastDirectoryRefreshEpochMs
            val eligibleCount = SmartAutoSelector.filterEligible(cachedServers, now).size
            val shouldSync = cachedServers.isEmpty() ||
                eligibleCount < 3 ||
                (currentSettings.autoRefreshServers && cacheAgeMs > CACHE_TTL_MS)

            if (shouldSync) {
                refreshServers(manual = false)
            }
        }
    }

    private fun registerNetworkMonitor() {
        runCatching {
            val request = NetworkRequest.Builder().build()
            connectivityManager?.registerNetworkCallback(request, networkCallback)
        }
    }

    private fun observeServersDirectoryState() {
        viewModelScope.launch {
            servers.collectLatest { list ->
                if (_directoryState.value == ServerDirectoryState.LOADING ||
                    _directoryState.value == ServerDirectoryState.REFRESHING
                ) return@collectLatest

                val now = System.currentTimeMillis()
                val lastRefresh = settings.value.lastDirectoryRefreshEpochMs
                val isStale = lastRefresh > 0L && (now - lastRefresh) > CACHE_TTL_MS

                _directoryState.value = when {
                    list.isEmpty() -> ServerDirectoryState.EMPTY
                    isStale -> ServerDirectoryState.STALE
                    else -> ServerDirectoryState.READY
                }
            }
        }
    }

    private fun observeConnectionLifecycleForHistoryAndFailover() {
        viewModelScope.launch {
            connectionState.collect { state ->
                when (state) {
                    is ConnectionState.Connected -> {
                        val isNewSession = state.connectedSinceEpochMs != lastInterstitialSessionStartMs
                        lastConnectedSessionStartMs = state.connectedSinceEpochMs
                        lastConnectedServer = state.server
                        attemptedServerIds.clear()
                        currentAttemptCount = 0
                        _verifiedPublicIp.value = null
                        if (isNewSession) {
                            lastInterstitialSessionStartMs = state.connectedSinceEpochMs
                            repository.logNotification(
                                NotificationEventType.CONNECTED,
                                "VPN Connected",
                                "Secure connection active via ${state.server.publicDisplayName}."
                            )
                            unityAdManager.preloadRewarded()
                            if (suppressNextConnectInterstitial) {
                                suppressNextConnectInterstitial = false
                            } else {
                                _events.tryEmit(UiOneShotEvent.ShowPostConnectInterstitial)
                            }
                        }
                    }
                    is ConnectionState.Disconnected -> {
                        val started = lastConnectedSessionStartMs
                        val srv = lastConnectedServer
                        if (started != null && srv != null) {
                            val completedDurationSec = ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(0L)
                            repository.recordHistory(
                                ConnectionHistoryRecord(
                                    serverId = srv.id,
                                    serverName = srv.publicDisplayName,
                                    countryName = srv.countryName,
                                    protocolName = "Encrypted",
                                    startedAtEpochMs = started,
                                    durationSeconds = completedDurationSec,
                                    outcome = HistoryOutcome.COMPLETED,
                                    note = "Session ended"
                                )
                            )
                            repository.logNotification(
                                NotificationEventType.DISCONNECTED,
                                "VPN Disconnected",
                                "Disconnected from ${srv.publicDisplayName}."
                            )
                        }
                        lastConnectedSessionStartMs = null
                        lastConnectedServer = null
                        _verifiedPublicIp.value = null
                    }
                    is ConnectionState.Failed -> {
                        val srv = state.server
                        if (srv != null && (
                                state.category == ConnectionErrorCategory.SERVER_UNAVAILABLE ||
                                    state.category == ConnectionErrorCategory.CONNECTION_TIMEOUT ||
                                    state.category == ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG
                                )
                        ) {
                            repository.markServerUnavailable(srv.id)
                        }
                        repository.recordHistory(
                            ConnectionHistoryRecord(
                                serverId = srv?.id ?: "none",
                                serverName = srv?.publicDisplayName ?: "Smart Auto",
                                countryName = srv?.countryName ?: "Auto",
                                protocolName = "Encrypted",
                                startedAtEpochMs = System.currentTimeMillis(),
                                durationSeconds = 0L,
                                outcome = if (state.category == ConnectionErrorCategory.CONNECTION_TIMEOUT) {
                                    HistoryOutcome.TIMEOUT
                                } else {
                                    HistoryOutcome.FAILED
                                },
                                note = state.category.title
                            )
                        )
                        repository.logNotification(
                            NotificationEventType.FAILED,
                            state.category.title,
                            state.detailMessage
                        )

                        // Bounded automatic failover / auto reconnect only on recoverable errors
                        if (!userInitiatedDisconnect &&
                            RetryBackoffPolicy.shouldRetry(
                                attempt = currentAttemptCount,
                                autoReconnectEnabled = settings.value.autoReconnect,
                                isRecoverable = state.category.recoverable
                            )
                        ) {
                            scheduleFailoverAttempt(state.category.title)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun scheduleFailoverAttempt(reason: String) {
        failoverJob?.cancel()
        failoverJob = viewModelScope.launch {
            val nextCandidate = SmartAutoSelector.pickBestServer(
                servers = servers.value,
                preferredCountryCode = settings.value.preferredCountryCode,
                excludedServerIds = attemptedServerIds
            ) ?: return@launch

            val nextAttempt = currentAttemptCount + 1
            VpnConnectionBus.updateState(
                ConnectionState.Reconnecting(
                    server = nextCandidate,
                    attempt = nextAttempt,
                    maxAttempts = RetryBackoffPolicy.MAX_RETRY_ATTEMPTS,
                    reason = "Switching to ${nextCandidate.publicDisplayName}…"
                )
            )
            repository.logNotification(
                NotificationEventType.SERVER_SWITCH,
                "Smart Failover",
                "Switching to ${nextCandidate.publicDisplayName} (attempt $nextAttempt of ${RetryBackoffPolicy.MAX_RETRY_ATTEMPTS})."
            )
            delay(RetryBackoffPolicy.nextDelayMs(nextAttempt))
            if (!userInitiatedDisconnect) {
                connectToResolvedServer(nextCandidate, nextAttempt)
            }
        }
    }

    fun onPowerButtonClicked() {
        when (connectionState.value) {
            is ConnectionState.Disconnecting -> Unit
            is ConnectionState.RequestingPermission -> {
                pendingServerForConsent = null
                VpnConnectionBus.updateState(ConnectionState.Disconnected)
            }
            is ConnectionState.Connected,
            is ConnectionState.Connecting,
            is ConnectionState.Reconnecting,
            is ConnectionState.Preparing -> disconnectVpn()
            is ConnectionState.Disconnected,
            is ConnectionState.Failed -> initiateConnectFlow(isAutoRetry = false)
        }
    }

    /**
     * Called when the user skips/exits the post-connect Interstitial ad early.
     * Turns off the VPN cleanly without triggering the disconnect Rewarded ad loop.
     */
    fun onPostConnectInterstitialSkipped() {
        suppressNextDisconnectRewarded = true
        disconnectVpn()
        _events.tryEmit(UiOneShotEvent.ShowMessage("Ad skipped — VPN disconnected."))
    }

    /**
     * Called when the user skips the disconnect Rewarded ad without finishing.
     * Automatically reconnects the VPN in the background without re-triggering the connect Interstitial.
     */
    fun onDisconnectRewardedAdSkipped(serverToRestore: VpnServer) {
        failoverJob?.cancel()
        connectJob?.cancel()
        userInitiatedDisconnect = false
        suppressNextConnectInterstitial = true
        attemptedServerIds.clear()
        currentAttemptCount = 0
        _events.tryEmit(
            UiOneShotEvent.ShowMessage("Watch the full ad to disconnect — reconnecting VPN…")
        )
        connectJob = viewModelScope.launch {
            delay(350L)
            requestConsentOrConnect(serverToRestore, attempt = 1)
        }
    }

    fun initiateConnectFlow(isAutoRetry: Boolean = false) {
        failoverJob?.cancel()
        connectJob?.cancel()
        userInitiatedDisconnect = false
        if (!isAutoRetry) {
            attemptedServerIds.clear()
            currentAttemptCount = 0
        }

        connectJob = viewModelScope.launch {
            VpnConnectionBus.updateState(ConnectionState.Preparing("Finding the fastest available server…"))

            if (!repository.diagnosticsRunner.hasActiveInternet()) {
                VpnConnectionBus.updateState(
                    ConnectionState.Failed(ConnectionErrorCategory.NETWORK_UNAVAILABLE)
                )
                return@launch
            }

            if (!settings.value.selectedProtocol.isImplemented) {
                VpnConnectionBus.updateState(
                    ConnectionState.Failed(ConnectionErrorCategory.UNSUPPORTED_PROTOCOL)
                )
                return@launch
            }

            // If no eligible servers are available (empty, expired, or previously marked unavailable), fetch live servers first
            var allServers = servers.value
            var eligibleNow = SmartAutoSelector.filterEligible(allServers, System.currentTimeMillis())
            if (eligibleNow.isEmpty()) {
                VpnConnectionBus.updateState(ConnectionState.Preparing("Loading available locations…"))
                val fetchResult = repository.syncLiveVpnGateServers(forceRefresh = true)
                if (fetchResult is DirectoryFetchResult.Error) {
                    VpnConnectionBus.updateState(
                        ConnectionState.Failed(
                            category = ConnectionErrorCategory.NO_APPROVED_SERVERS,
                            detailMessage = fetchResult.message
                        )
                    )
                    return@launch
                }
                allServers = repository.serversFlow.first()
                eligibleNow = SmartAutoSelector.filterEligible(allServers, System.currentTimeMillis())
            }

            // Fast pre-connect reachability check if no eligible servers have live measured latency yet
            if (settings.value.smartAutoEnabled && eligibleNow.none { it.measuredPingMs != null }) {
                VpnConnectionBus.updateState(ConnectionState.Preparing("Checking server response times…"))
                repository.fastProbeCandidates(preferredCountryCode = settings.value.preferredCountryCode)
                allServers = repository.serversFlow.first()
            }

            val selectedId = settings.value.selectedServerId
            val targetServer: VpnServer? = if (!settings.value.smartAutoEnabled && selectedId != null) {
                val chosen = allServers.firstOrNull { it.id == selectedId }
                if (chosen != null && SmartAutoSelector.filterEligible(listOf(chosen), System.currentTimeMillis()).isNotEmpty()) {
                    chosen
                } else {
                    SmartAutoSelector.pickBestServer(
                        servers = allServers,
                        preferredCountryCode = settings.value.preferredCountryCode
                    )
                }
            } else {
                SmartAutoSelector.pickBestServer(
                    servers = allServers,
                    preferredCountryCode = settings.value.preferredCountryCode
                )
            }

            if (targetServer == null) {
                VpnConnectionBus.updateState(
                    ConnectionState.Failed(ConnectionErrorCategory.NO_APPROVED_SERVERS)
                )
                return@launch
            }

            requestConsentOrConnect(targetServer, attempt = 1)
        }
    }

    private suspend fun requestConsentOrConnect(targetServer: VpnServer, attempt: Int) {
        val consentIntent = VpnService.prepare(appContext)
        if (consentIntent != null) {
            pendingServerForConsent = targetServer
            VpnConnectionBus.updateState(ConnectionState.RequestingPermission)
            _events.tryEmit(UiOneShotEvent.RequestAndroidVpnConsent)
            return
        }
        connectToResolvedServer(targetServer, attempt = attempt)
    }

    fun switchToNextSmartServer() {
        failoverJob?.cancel()
        connectJob?.cancel()
        val current = connectionState.value
        val wasActive = current is ConnectionState.Connected ||
            current is ConnectionState.Connecting ||
            current is ConnectionState.Reconnecting ||
            current is ConnectionState.Preparing
        if (current is ConnectionState.Connected) {
            attemptedServerIds.add(current.server.id)
        }
        if (wasActive) {
            userInitiatedDisconnect = true
            vpnController.disconnect()
        }
        connectJob = viewModelScope.launch {
            if (wasActive) delay(450L)
            val next = SmartAutoSelector.pickBestServer(
                servers = servers.value,
                preferredCountryCode = settings.value.preferredCountryCode,
                excludedServerIds = attemptedServerIds
            )
            userInitiatedDisconnect = false
            if (next != null) {
                requestConsentOrConnect(next, attempt = 1)
            } else {
                attemptedServerIds.clear()
                initiateConnectFlow(isAutoRetry = false)
            }
        }
    }

    fun onAndroidVpnPermissionResult(granted: Boolean) {
        val pending = pendingServerForConsent
        pendingServerForConsent = null
        if (!granted) {
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.PERMISSION_DENIED,
                    server = pending
                )
            )
            return
        }
        if (pending != null) {
            connectJob = viewModelScope.launch {
                connectToResolvedServer(pending, attempt = 1)
            }
        } else {
            VpnConnectionBus.updateState(ConnectionState.Disconnected)
            _events.tryEmit(UiOneShotEvent.ShowMessage("VPN permission granted."))
        }
    }

    private suspend fun connectToResolvedServer(server: VpnServer, attempt: Int) {
        currentAttemptCount = attempt
        attemptedServerIds.add(server.id)
        val rawOvpn = repository.getDecryptedOvpnForServer(server.id)
        if (rawOvpn.isNullOrBlank()) {
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG,
                    detailMessage = "Server configuration needs a refresh. Tap Refresh Servers and try again.",
                    server = server
                )
            )
            return
        }
        vpnController.connect(
            server = server,
            rawOvpnConfig = rawOvpn,
            attempt = attempt,
            maxAttempts = RetryBackoffPolicy.MAX_RETRY_ATTEMPTS
        )
    }

    fun disconnectVpn() {
        val activeConnectedServer = (connectionState.value as? ConnectionState.Connected)?.server
        val shouldShowRewarded = activeConnectedServer != null && !suppressNextDisconnectRewarded
        suppressNextDisconnectRewarded = false

        userInitiatedDisconnect = true
        failoverJob?.cancel()
        connectJob?.cancel()
        pendingServerForConsent = null
        vpnController.disconnect()

        if (shouldShowRewarded && activeConnectedServer != null) {
            _events.tryEmit(UiOneShotEvent.ShowDisconnectRewardedAd(activeConnectedServer))
        }
    }

    fun getActiveOrPreferredServer(): VpnServer? {
        val current = connectionState.value
        if (current is ConnectionState.Connected) return current.server
        if (current is ConnectionState.Connecting) return current.server
        val selectedId = settings.value.selectedServerId
        if (!settings.value.smartAutoEnabled && selectedId != null) {
            servers.value.firstOrNull { it.id == selectedId }?.let { return it }
        }
        return SmartAutoSelector.pickBestServer(
            servers = servers.value,
            preferredCountryCode = settings.value.preferredCountryCode
        )
    }

    // --- Automatic VPN Gate Server Discovery & Manual Refresh ---

    fun refreshServers(manual: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!manual && (now - lastRefreshRequestMs) < MIN_REFRESH_INTERVAL_MS) return
        lastRefreshRequestMs = now

        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val hadCached = servers.value.isNotEmpty()
            _directoryState.value = if (hadCached) {
                ServerDirectoryState.REFRESHING
            } else {
                ServerDirectoryState.LOADING
            }
            _directoryNotice.value = null

            when (val result = repository.syncLiveVpnGateServers()) {
                is DirectoryFetchResult.Success -> {
                    val count = result.validServers.size
                    val countries = result.validServers.map { it.server.countryCode }.distinct().size
                    _directoryState.value = if (count == 0) {
                        ServerDirectoryState.EMPTY
                    } else {
                        ServerDirectoryState.READY
                    }
                    if (manual && count > 0) {
                        _directoryNotice.value = "Updated $count locations across $countries countries."
                    }
                    // Probe real TCP latency for top candidate servers in background
                    repository.probeTopServersReachability()
                }
                is DirectoryFetchResult.Error -> {
                    _directoryNotice.value = result.message
                    _directoryState.value = if (hadCached) {
                        ServerDirectoryState.STALE
                    } else {
                        ServerDirectoryState.UNAVAILABLE
                    }
                }
            }
        }
    }

    fun selectSmartAutoAndPrepareSwitch() {
        failoverJob?.cancel()
        connectJob?.cancel()
        val current = connectionState.value
        val wasActive = current is ConnectionState.Connected ||
            current is ConnectionState.Connecting ||
            current is ConnectionState.Reconnecting ||
            current is ConnectionState.Preparing

        connectJob = viewModelScope.launch {
            repository.settingsStore.setSelectedServerId(null)
            if (wasActive) {
                userInitiatedDisconnect = true
                vpnController.disconnect()
                delay(450L)
                _events.tryEmit(UiOneShotEvent.ShowMessage("Switching to Smart Auto…"))
                initiateConnectFlow(isAutoRetry = false)
            } else {
                if (current is ConnectionState.Failed) {
                    VpnConnectionBus.updateState(ConnectionState.Disconnected)
                }
                _events.tryEmit(UiOneShotEvent.ShowMessage("Smart Auto selected. Tap Connect to start."))
            }
        }
    }

    fun selectServerAndPrepareSwitch(server: VpnServer) {
        failoverJob?.cancel()
        connectJob?.cancel()
        val current = connectionState.value
        val alreadyOnSameServer = current is ConnectionState.Connected && current.server.id == server.id
        val wasActive = current is ConnectionState.Connected ||
            current is ConnectionState.Connecting ||
            current is ConnectionState.Reconnecting ||
            current is ConnectionState.Preparing

        connectJob = viewModelScope.launch {
            repository.settingsStore.setSelectedServerId(server.id)
            if (alreadyOnSameServer) {
                _events.tryEmit(UiOneShotEvent.ShowMessage("Already connected to ${server.publicDisplayName}."))
                return@launch
            }
            if (wasActive) {
                userInitiatedDisconnect = true
                vpnController.disconnect()
                delay(450L)
                userInitiatedDisconnect = false
                attemptedServerIds.clear()
                currentAttemptCount = 0
                _events.tryEmit(UiOneShotEvent.ShowMessage("Switching to ${server.publicDisplayName}…"))
                requestConsentOrConnect(server, attempt = 1)
            } else {
                if (current is ConnectionState.Failed) {
                    VpnConnectionBus.updateState(ConnectionState.Disconnected)
                }
                _events.tryEmit(UiOneShotEvent.ShowMessage("Selected ${server.publicDisplayName}. Tap Connect to start."))
            }
        }
    }

    // --- Diagnostics & Public IP ---

    fun runDiagnostics() {
        viewModelScope.launch {
            _diagnostics.value = NetworkDiagnosticsState(
                isRunning = true,
                internetConnectivity = DiagnosticItemResult(DiagnosticStatus.CHECKING, "Checking…"),
                vpnServiceStatus = DiagnosticItemResult(DiagnosticStatus.CHECKING, "Checking…"),
                serverReachability = DiagnosticItemResult(DiagnosticStatus.CHECKING, "Checking…"),
                pingTest = DiagnosticItemResult(DiagnosticStatus.CHECKING, "Checking…"),
                dnsStatus = DiagnosticItemResult(DiagnosticStatus.CHECKING, "Checking…")
            )
            val result = repository.diagnosticsRunner.runFullDiagnostics(getActiveOrPreferredServer())
            _diagnostics.value = result
        }
    }

    fun togglePublicIpVisibility() {
        val next = !_isPublicIpRevealed.value
        _isPublicIpRevealed.value = next
        if (next && _verifiedPublicIp.value == null) {
            viewModelScope.launch {
                _isFetchingIp.value = true
                _verifiedPublicIp.value = repository.diagnosticsRunner.fetchRealPublicIp()
                _isFetchingIp.value = false
            }
        }
    }

    // --- Settings Mutations ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repository.settingsStore.setThemeMode(mode) }
    fun completeOnboarding() = viewModelScope.launch { repository.settingsStore.setOnboardingCompleted(true) }
    fun setAutoConnect(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setAutoConnect(enabled) }
    fun setAutoReconnect(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setAutoReconnect(enabled) }
    fun setKillSwitchEnabled(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setKillSwitchEnabled(enabled) }
    fun setStartOnBoot(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setStartOnBoot(enabled) }
    fun setConnectionNotifications(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setConnectionNotifications(enabled) }

    fun setDailyPushNotifications(enabled: Boolean) = viewModelScope.launch {
        repository.settingsStore.setDailyPushNotifications(enabled)
        if (enabled) {
            VyroxPushScheduler.scheduleAll(appContext)
            _events.tryEmit(UiOneShotEvent.ShowMessage("Daily tips & reminders enabled (1–2 per day)."))
        } else {
            VyroxPushScheduler.cancelAll(appContext)
            _events.tryEmit(UiOneShotEvent.ShowMessage("Daily tips & reminders paused."))
        }
    }

    fun markNotificationPromptShown() = viewModelScope.launch {
        repository.settingsStore.setNotificationPromptShown(true)
    }

    fun sendPreviewPushNotification() = viewModelScope.launch {
        val tracking = repository.settingsStore.getPushDeliveryTracking()
        val payload = VyroxEngagementNotificationEngine.pickPreviewNotification(tracking.nextTipIndex)
        val posted = VyroxPushScheduler.postNotification(
            context = appContext,
            title = payload.title,
            message = payload.message,
            slot = null
        )
        if (posted) {
            val now = System.currentTimeMillis()
            repository.settingsStore.recordPushDelivered(
                nowEpochMs = now,
                dayKey = tracking.sentDayKey,
                newCountForDay = tracking.sentCountForDay,
                nextTipIndex = payload.nextTipIndex
            )
            repository.logNotification(
                type = NotificationEventType.APP_NOTICE,
                title = payload.title,
                message = payload.message
            )
            _events.tryEmit(UiOneShotEvent.ShowMessage("Sample notification sent!"))
        } else {
            _events.tryEmit(UiOneShotEvent.ShowMessage("Allow notification permission to receive push alerts."))
        }
    }

    fun setSmartAutoEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.settingsStore.setSmartAutoEnabled(enabled)
        if (enabled) repository.settingsStore.setSelectedServerId(null)
    }

    fun setAutoRefreshServers(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setAutoRefreshServers(enabled) }
    fun setPreferredCountryCode(code: String) = viewModelScope.launch { repository.settingsStore.setPreferredCountryCode(code) }
    fun setSelectedProtocol(protocol: VpnProtocol) = viewModelScope.launch {
        if (protocol.isImplemented) {
            repository.settingsStore.setSelectedProtocol(protocol)
        } else {
            _events.tryEmit(UiOneShotEvent.ShowMessage("${protocol.displayName} is not supported in v1.0."))
        }
    }

    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setHapticFeedback(enabled) }
    fun setSoundEffects(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setSoundEffects(enabled) }
    fun setDataUsageWarning(enabled: Boolean) = viewModelScope.launch { repository.settingsStore.setDataUsageWarning(enabled) }

    fun clearHistory() = viewModelScope.launch {
        repository.clearHistory()
        _events.tryEmit(UiOneShotEvent.ShowMessage("Local connection history cleared."))
    }

    fun clearNotifications() = viewModelScope.launch {
        repository.clearNotifications()
        _events.tryEmit(UiOneShotEvent.ShowMessage("All notifications cleared."))
    }

    override fun onCleared() {
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        unityAdManager.release()
        vpnController.release()
        super.onCleared()
    }

    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L // 15 minutes
        private const val MIN_REFRESH_INTERVAL_MS = 30 * 1000L // 30 seconds rate limit guard
    }
}
