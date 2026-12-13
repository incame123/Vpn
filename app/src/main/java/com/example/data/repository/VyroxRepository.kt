package com.example.data.repository

import android.content.Context
import com.example.data.diagnostics.NetworkDiagnosticsRunner
import com.example.data.local.AuthorizedServerEntity
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.NotificationLogEntity
import com.example.data.local.SettingsDataStore
import com.example.data.local.VyroxDatabase
import com.example.data.provider.DirectoryFetchResult
import com.example.data.provider.ParsedDirectoryServer
import com.example.data.provider.RiseupLeapDirectoryFetcher
import com.example.data.provider.VpnGateDirectoryFetcher
import com.example.data.security.AndroidKeystoreConfigCipher
import com.example.data.security.ConfigCipher
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionHistoryRecord
import com.example.domain.model.HistoryOutcome
import com.example.domain.model.NotificationEventType
import com.example.domain.model.NotificationRecord
import com.example.domain.model.VpnProtocol
import com.example.domain.model.VpnServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

class VyroxRepository(
    context: Context,
    val settingsStore: SettingsDataStore = SettingsDataStore(context),
    private val database: VyroxDatabase = VyroxDatabase.getInstance(context),
    private val configCipher: ConfigCipher = AndroidKeystoreConfigCipher(),
    val directoryFetcher: VpnGateDirectoryFetcher = VpnGateDirectoryFetcher(),
    val riseupFetcher: RiseupLeapDirectoryFetcher = RiseupLeapDirectoryFetcher(),
    val diagnosticsRunner: NetworkDiagnosticsRunner = NetworkDiagnosticsRunner(context, directoryFetcher)
) {
    private val historyDao = database.connectionHistoryDao()
    private val notificationDao = database.notificationLogDao()
    private val serverDao = database.authorizedServerDao()
    private val syncMutex = Mutex()

    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    val serversFlow: Flow<List<VpnServer>> = serverDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val historyFlow: Flow<List<ConnectionHistoryRecord>> = historyDao.observeAll().map { list ->
        list.map {
            ConnectionHistoryRecord(
                id = it.id,
                serverId = it.serverId,
                serverName = it.serverName,
                countryName = it.countryName,
                protocolName = it.protocolName,
                startedAtEpochMs = it.startedAtEpochMs,
                durationSeconds = it.durationSeconds,
                outcome = runCatching { HistoryOutcome.valueOf(it.outcome) }
                    .getOrDefault(HistoryOutcome.FAILED),
                note = it.note
            )
        }
    }

    val notificationsFlow: Flow<List<NotificationRecord>> = notificationDao.observeAll().map { list ->
        list.map {
            NotificationRecord(
                id = it.id,
                type = runCatching { NotificationEventType.valueOf(it.eventType) }
                    .getOrDefault(NotificationEventType.APP_NOTICE),
                title = it.title,
                message = it.message,
                timestampEpochMs = it.timestampEpochMs
            )
        }
    }

    suspend fun getDecryptedOvpnForServer(serverId: String): String? {
        val entity = serverDao.getById(serverId) ?: return null
        if (!entity.isApprovedProvider) return null
        return configCipher.decrypt(entity.encryptedOvpnPayload)
    }

    suspend fun recordServerConnectedUsage(serverId: String) {
        serverDao.recordUsage(serverId, System.currentTimeMillis(), 1)
    }

    suspend fun markServerUnavailable(serverId: String) {
        serverDao.updateReachability(
            id = serverId,
            pingMs = null,
            available = false,
            checkedAt = System.currentTimeMillis()
        )
    }

    suspend fun recordHistory(record: ConnectionHistoryRecord) {
        historyDao.insert(
            ConnectionHistoryEntity(
                serverId = record.serverId,
                serverName = record.serverName,
                countryName = record.countryName,
                protocolName = record.protocolName,
                startedAtEpochMs = record.startedAtEpochMs,
                durationSeconds = record.durationSeconds,
                outcome = record.outcome.name,
                note = record.note
            )
        )
    }

    suspend fun clearHistory() = historyDao.clearAll()

    suspend fun logNotification(
        type: NotificationEventType,
        title: String,
        message: String
    ) {
        notificationDao.insert(
            NotificationLogEntity(
                eventType = type.name,
                title = title,
                message = message,
                timestampEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearNotifications() = notificationDao.clearAll()

    /**
     * Automatically fetches live OpenVPN relays from BOTH authorized free public directories
     * in parallel:
     * 1. RiseupVPN / LEAP Public OpenVPN API (US/EU/CA, zero-log, modern AES-256-GCM)
     * 2. University of Tsukuba VPN Gate Academic Relay CSV API (global volunteer relays)
     *
     * Quality-filters weak relays, encrypts every .ovpn profile via Android Keystore,
     * and caches them locally in Room.
     */
    suspend fun syncLiveVpnGateServers(forceRefresh: Boolean = true): DirectoryFetchResult =
        syncMutex.withLock {
            if (!forceRefresh) {
                val existing = serverDao.getAllSnapshot()
                if (existing.isNotEmpty()) {
                    return@withLock DirectoryFetchResult.Success(
                        validServers = emptyList(),
                        skippedInvalidCount = 0
                    )
                }
            }
            if (!diagnosticsRunner.hasActiveInternet()) {
                return@withLock DirectoryFetchResult.Error(
                    "No active internet connection. Connect to Wi-Fi or mobile data and try again."
                )
            }

            val (riseupResult, vpnGateResult) = coroutineScope {
                val riseupDeferred = async { riseupFetcher.fetchLiveRiseupGateways() }
                val vpnGateDeferred = async { directoryFetcher.fetchLiveVpnGateDirectory() }
                riseupDeferred.await() to vpnGateDeferred.await()
            }

            val combined = mutableListOf<ParsedDirectoryServer>()
            var totalSkipped = 0
            val activeSources = mutableListOf<String>()

            if (riseupResult is DirectoryFetchResult.Success && riseupResult.validServers.isNotEmpty()) {
                combined.addAll(riseupResult.validServers)
                totalSkipped += riseupResult.skippedInvalidCount
                activeSources.add("Riseup LEAP")
            }
            if (vpnGateResult is DirectoryFetchResult.Success && vpnGateResult.validServers.isNotEmpty()) {
                combined.addAll(vpnGateResult.validServers)
                totalSkipped += vpnGateResult.skippedInvalidCount
                activeSources.add("VPN Gate")
            }

            if (combined.isEmpty()) {
                val errMsg = (vpnGateResult as? DirectoryFetchResult.Error)?.message
                    ?: (riseupResult as? DirectoryFetchResult.Error)?.message
                    ?: "Unable to fetch live OpenVPN relays from authorized directories."
                val rateLimited = (vpnGateResult as? DirectoryFetchResult.Error)?.isRateLimited == true
                return@withLock DirectoryFetchResult.Error(errMsg, isRateLimited = rateLimited)
            }

            val now = System.currentTimeMillis()
            val existingById = serverDao.getAllSnapshot().associateBy { it.id }

            val entities = combined.distinctBy { it.server.id }.mapNotNull { item ->
                val encrypted = runCatching { configCipher.encrypt(item.rawOvpnConfig) }.getOrNull()
                    ?: return@mapNotNull null
                val s = item.server
                val previous = existingById[s.id]
                AuthorizedServerEntity(
                    id = s.id,
                    providerId = s.providerId,
                    providerName = s.providerName,
                    name = s.name,
                    countryCode = s.countryCode,
                    countryName = s.countryName,
                    regionCity = s.regionCity,
                    hostname = s.hostname,
                    ipAddress = s.ipAddress,
                    protocol = s.protocol.name,
                    transport = s.transport,
                    port = s.port,
                    isAvailable = s.isAvailable,
                    measuredPingMs = previous?.measuredPingMs,
                    reportedPingMs = s.reportedPingMs,
                    reportedSpeedBps = s.reportedSpeedBps,
                    qualityScore = s.qualityScore,
                    activeSessions = s.activeSessions,
                    uptimePercent = s.uptimePercent,
                    loadPercent = s.loadPercent,
                    logPolicy = s.logPolicy,
                    operatorName = s.operatorName,
                    lastCheckedEpochMs = now,
                    expiresAtEpochMs = s.expiresAtEpochMs,
                    isApprovedProvider = s.isApprovedProvider,
                    hasValidConfig = s.hasValidConfig,
                    encryptedOvpnPayload = encrypted,
                    lastUsedEpochMs = previous?.lastUsedEpochMs ?: 0L,
                    recentSuccessCount = previous?.recentSuccessCount ?: 0
                )
            }

            serverDao.clearAllServers()
            if (entities.isNotEmpty()) {
                serverDao.upsertAll(entities)
            }
            settingsStore.setLastDirectoryRefresh(now)
            val countryCount = entities.map { it.countryCode }.distinct().size
            logNotification(
                NotificationEventType.SERVER_LIST_UPDATED,
                "Server List Updated",
                "${entities.size} locations ready across $countryCount countries."
            )

            DirectoryFetchResult.Success(
                validServers = combined,
                skippedInvalidCount = totalSkipped
            )
        }

    /**
     * Quick pre-connect TCP reachability probe on top candidate relays (max ~1.8s)
     * so Smart Auto immediately targets the lowest-ping live relay on the very first handshake.
     */
    suspend fun fastProbeCandidates(
        preferredCountryCode: String = "",
        maxToProbe: Int = 14
    ) = coroutineScope {
        if (!diagnosticsRunner.hasActiveInternet()) return@coroutineScope
        val snapshot = serverDao.getAllSnapshot()
        if (snapshot.isEmpty()) return@coroutineScope

        val preferred = preferredCountryCode.trim().uppercase()
        val ordered = snapshot
            .filter { it.isAvailable && it.isApprovedProvider }
            .sortedWith(
                compareByDescending<AuthorizedServerEntity> {
                    preferred.isNotEmpty() && it.countryCode.equals(preferred, ignoreCase = true)
                }
                    .thenByDescending { it.transport.equals("TCP", ignoreCase = true) }
                    .thenBy { it.reportedPingMs ?: Int.MAX_VALUE }
                    .thenByDescending { it.qualityScore }
            )
            .take(maxToProbe)

        probeEntityList(ordered, timeoutMs = 1_800, concurrency = 14)
    }

    /**
     * Measures real TCP handshake latency in parallel across discovered relays,
     * immediately removing unreachable TCP relays so only healthy, low-ping relays remain.
     */
    suspend fun probeTopServersReachability(maxToProbe: Int = 48) = coroutineScope {
        if (!diagnosticsRunner.hasActiveInternet()) return@coroutineScope
        val snapshot = serverDao.getAllSnapshot()
        if (snapshot.isEmpty()) return@coroutineScope

        val targets = snapshot
            .filter { it.isApprovedProvider }
            .sortedWith(
                compareByDescending<AuthorizedServerEntity> { it.transport.equals("TCP", ignoreCase = true) }
                    .thenBy { it.reportedPingMs ?: Int.MAX_VALUE }
                    .thenByDescending { it.qualityScore }
            )
            .take(maxToProbe)

        probeEntityList(targets, timeoutMs = 2_000, concurrency = 16)
    }

    private suspend fun probeEntityList(
        targets: List<AuthorizedServerEntity>,
        timeoutMs: Int,
        concurrency: Int
    ) = coroutineScope {
        val semaphore = Semaphore(permits = concurrency)
        val now = System.currentTimeMillis()
        targets.map { server ->
            async {
                semaphore.withPermit {
                    val probeHost = server.ipAddress?.takeIf { it.isNotBlank() } ?: server.hostname
                    val latency = directoryFetcher.measureTcpLatencyMs(
                        hostname = probeHost,
                        port = server.port,
                        timeoutMs = timeoutMs
                    )
                    // Dead TCP relays are immediately marked unavailable so they disappear from the list
                    val reachable = if (server.transport.equals("TCP", ignoreCase = true)) {
                        latency != null
                    } else {
                        // For UDP relays, keep available if TCP check returns latency or if server has strong reported metrics
                        latency != null || (server.reportedPingMs != null && server.reportedPingMs <= 220)
                    }
                    serverDao.updateReachability(
                        id = server.id,
                        pingMs = latency,
                        available = reachable,
                        checkedAt = now
                    )
                }
            }
        }.awaitAll()
    }

    private fun AuthorizedServerEntity.toDomain(): VpnServer = VpnServer(
        id = id,
        providerId = providerId,
        providerName = providerName,
        name = name,
        countryCode = countryCode,
        countryName = countryName,
        regionCity = regionCity,
        hostname = hostname,
        ipAddress = ipAddress,
        protocol = runCatching { VpnProtocol.valueOf(protocol) }.getOrDefault(VpnProtocol.OPENVPN),
        transport = transport,
        port = port,
        isAvailable = isAvailable,
        measuredPingMs = measuredPingMs,
        reportedPingMs = reportedPingMs,
        reportedSpeedBps = reportedSpeedBps,
        qualityScore = qualityScore,
        activeSessions = activeSessions,
        uptimePercent = uptimePercent,
        loadPercent = loadPercent,
        logPolicy = logPolicy,
        operatorName = operatorName,
        lastCheckedEpochMs = lastCheckedEpochMs,
        expiresAtEpochMs = expiresAtEpochMs,
        isApprovedProvider = isApprovedProvider,
        hasValidConfig = hasValidConfig,
        lastUsedEpochMs = lastUsedEpochMs,
        recentSuccessCount = recentSuccessCount
    )
}
