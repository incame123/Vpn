package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.ConnectionErrorCategory
import com.example.domain.model.ConnectionState
import com.example.domain.model.VpnServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.openvpn.ovpn3.ClientAPI_Config
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_OpenVPNClient
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Direct single-process Android VpnService backed by native OpenVPN 3 Core (libovpn3.so).
 *
 * Designed specifically for live VPN Gate / OpenVPN relays:
 * - Runs in-process with deterministic state updates (zero cross-process Binder/AIDL stalls).
 * - Enables OpenVPN 3 legacy & non-preferred data-channel algorithms + legacy TLS cert profile
 *   so SoftEther / VPN Gate relays using AES-128-CBC / SHA-1 negotiate cleanly.
 * - Reports real OpenVPN 3 handshake stages, exact native error messages, and live tunnel
 *   transport byte counters directly to VpnConnectionBus.
 */
class VyroxOpenVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionCounter = AtomicLong(0L)

    @Volatile
    private var lastStartId: Int = -1

    @Volatile
    private var activeClient: VyroxOvpn3Client? = null

    @Volatile
    private var workerThread: Thread? = null

    private var watchdogJob: Job? = null
    private var statsJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopActiveSession(userRequested = true)
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val request = VpnSessionBridge.consumeConnectRequest()
                if (request == null) {
                    stopForegroundCleanly()
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                promoteToForeground("Connecting to ${request.server.countryName}…")
                startOpenVpnSession(request)
                return START_NOT_STICKY
            }
            else -> {
                stopForegroundCleanly()
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopActiveSession(userRequested = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        // Never treat system onDestroy as a user disconnect: preserve Failed/Reconnecting states for UI & failover
        stopActiveSession(userRequested = false, stopServiceAfter = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startOpenVpnSession(request: VpnConnectRequest) {
        val currentSessionId = sessionCounter.incrementAndGet()
        teardownExistingClient()

        val server = request.server
        VpnConnectionBus.updateState(
            ConnectionState.Connecting(
                server = server,
                attempt = request.attempt,
                maxAttempts = request.maxAttempts,
                stageLabel = "Preparing secure connection…"
            )
        )

        if (!ensureNativeLibraryLoaded()) {
            VpnConnectionBus.updateState(
                ConnectionState.Failed(
                    category = ConnectionErrorCategory.SERVER_UNAVAILABLE,
                    detailMessage = "VPN engine could not be initialized on this device.",
                    server = server
                )
            )
            stopForegroundCleanly()
            stopSelfSafely()
            return
        }

        val handshakeCompleted = AtomicBoolean(false)
        val terminatedByUser = AtomicBoolean(false)
        val client = VyroxOvpn3Client(
            sessionId = currentSessionId,
            request = request,
            handshakeCompleted = handshakeCompleted,
            terminatedByUser = terminatedByUser
        )
        activeClient = client

        startHandshakeWatchdog(currentSessionId, request, client, handshakeCompleted, terminatedByUser)

        val thread = Thread({
            runCatching {
                client.executeTunnel()
            }.onFailure { err ->
                Log.e(TAG, "OpenVPN 3 execution failure", err)
                if (isCurrentSession(currentSessionId) && !terminatedByUser.get()) {
                    failSession(
                        sessionId = currentSessionId,
                        server = server,
                        category = ConnectionErrorCategory.SERVER_UNAVAILABLE,
                        detail = "Unable to connect to ${server.countryName}. Please try another location."
                    )
                }
            }
        }, "vyrox-ovpn3-$currentSessionId").apply {
            isDaemon = true
        }
        workerThread = thread
        thread.start()
    }

    private fun startHandshakeWatchdog(
        sessionId: Long,
        request: VpnConnectRequest,
        client: VyroxOvpn3Client,
        handshakeCompleted: AtomicBoolean,
        terminatedByUser: AtomicBoolean
    ) {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            delay(HANDSHAKE_TIMEOUT_MS)
            if (isCurrentSession(sessionId) && !handshakeCompleted.get() && !terminatedByUser.get()) {
                Log.w(TAG, "Handshake watchdog timed out for ${request.server.name}")
                client.markTimedOut()
                runCatching { client.stop() }
                failSession(
                    sessionId = sessionId,
                    server = request.server,
                    category = ConnectionErrorCategory.CONNECTION_TIMEOUT,
                    detail = "${request.server.countryName} server did not respond in time."
                )
            }
        }
    }

    private fun stopActiveSession(userRequested: Boolean, stopServiceAfter: Boolean = true) {
        sessionCounter.incrementAndGet()
        watchdogJob?.cancel()
        statsJob?.cancel()
        if (userRequested) {
            VpnConnectionBus.updateState(ConnectionState.Disconnecting)
        }
        teardownExistingClient()
        if (userRequested) {
            VpnConnectionBus.markServiceStopped()
        }
        stopForegroundCleanly()
        if (stopServiceAfter) {
            stopSelfSafely()
        }
    }

    private fun stopSelfSafely() {
        val idToStop = lastStartId
        if (idToStop >= 0) {
            stopSelf(idToStop)
        } else {
            stopSelf()
        }
    }

    private fun teardownExistingClient() {
        val oldClient = activeClient
        activeClient = null
        if (oldClient != null) {
            oldClient.markUserStopped()
            runCatching { oldClient.stop() }
        }
        workerThread = null
    }

    private fun isCurrentSession(sessionId: Long): Boolean = sessionCounter.get() == sessionId

    private fun failSession(
        sessionId: Long,
        server: VpnServer,
        category: ConnectionErrorCategory,
        detail: String
    ) {
        if (!isCurrentSession(sessionId)) return
        watchdogJob?.cancel()
        statsJob?.cancel()
        VpnConnectionBus.updateState(
            ConnectionState.Failed(
                category = category,
                detailMessage = detail,
                server = server
            )
        )
        stopForegroundCleanly()
        stopSelfSafely()
    }

    private fun startStatsMonitor(
        sessionId: Long,
        client: VyroxOvpn3Client,
        server: VpnServer,
        connectedSinceMs: Long,
        protocolLabel: String
    ) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            val uid = applicationInfo.uid
            var prevIn = 0L
            var prevOut = 0L
            val baseUidRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            val baseUidTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var prevUidRx = baseUidRx
            var prevUidTx = baseUidTx

            while (isActive && isCurrentSession(sessionId) && VpnConnectionBus.state.value is ConnectionState.Connected) {
                delay(1_000L)
                if (!isCurrentSession(sessionId)) break

                val nativeStats = runCatching { client.transport_stats() }.getOrNull()
                val downBps: Long
                val upBps: Long
                val totalBytes: Long

                if (nativeStats != null) {
                    val currIn = nativeStats.bytesIn.coerceAtLeast(0L)
                    val currOut = nativeStats.bytesOut.coerceAtLeast(0L)
                    downBps = (currIn - prevIn).coerceAtLeast(0L)
                    upBps = (currOut - prevOut).coerceAtLeast(0L)
                    totalBytes = currIn + currOut
                    prevIn = currIn
                    prevOut = currOut
                } else {
                    val currRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(prevUidRx)
                    val currTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(prevUidTx)
                    downBps = (currRx - prevUidRx).coerceAtLeast(0L)
                    upBps = (currTx - prevUidTx).coerceAtLeast(0L)
                    totalBytes = ((currRx - baseUidRx) + (currTx - baseUidTx)).coerceAtLeast(0L)
                    prevUidRx = currRx
                    prevUidTx = currTx
                }

                val current = VpnConnectionBus.state.value
                if (current is ConnectionState.Connected && isCurrentSession(sessionId)) {
                    VpnConnectionBus.updateState(
                        current.copy(
                            server = server,
                            connectedSinceEpochMs = connectedSinceMs,
                            activeProtocolLabel = protocolLabel,
                            downloadBytesPerSec = downBps,
                            uploadBytesPerSec = upBps,
                            sessionTotalBytes = totalBytes
                        )
                    )
                }
            }
        }
    }

    private fun promoteToForeground(statusText: String) {
        val notification = buildNotification(statusText)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }.onFailure { err ->
            Log.e(TAG, "Failed to start foreground notification", err)
        }
    }

    private fun updateForegroundNotification(statusText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(statusText))
        }
    }

    private fun stopForegroundCleanly() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "VYROX VPN Status",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows active VPN connection status."
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(MainActivity.EXTRA_FROM_VPN_NOTIFICATION, true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopInAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(MainActivity.EXTRA_FROM_VPN_NOTIFICATION, true)
            putExtra(MainActivity.EXTRA_OPEN_HOME_FOR_STOP, true)
        }
        val stopInAppPendingIntent = PendingIntent.getActivity(
            this,
            1,
            stopInAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("VYROX VPN")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Disconnect", stopInAppPendingIntent)
            .build()
    }

    /**
     * Native OpenVPN 3 client implementation bridging libovpn3.so directly to Android VpnService.Builder.
     */
    private inner class VyroxOvpn3Client(
        private val sessionId: Long,
        private val request: VpnConnectRequest,
        private val handshakeCompleted: AtomicBoolean,
        private val terminatedByUser: AtomicBoolean
    ) : ClientAPI_OpenVPNClient() {

        private val timedOut = AtomicBoolean(false)
        private val localAddresses = mutableListOf<CidrEntry>()
        private val includedRoutes = mutableListOf<CidrEntry>()
        private val excludedRoutes = mutableListOf<CidrEntry>()
        private val dnsServers = mutableListOf<String>()
        private val searchDomains = mutableListOf<String>()
        private var tunMtu: Int = DEFAULT_MTU
        private var lastNativeError: String? = null
        private var lastErrorCategory: ConnectionErrorCategory = ConnectionErrorCategory.SERVER_UNAVAILABLE

        fun markUserStopped() {
            terminatedByUser.set(true)
        }

        fun markTimedOut() {
            timedOut.set(true)
        }

        fun executeTunnel() {
            val tlsSettings = resolveTlsSettings(request.server.providerId)
            val config = ClientAPI_Config().apply {
                content = request.sanitizedOvpnConfig
                guiVersion = "VYROX-VPN-Android/1.0"
                compressionMode = "asym"
                tunPersist = true
                googleDnsFallback = true
                // Enable legacy & non-preferred data-channel algorithms for SoftEther / VPN Gate CBC relays
                enableLegacyAlgorithms = true
                enableNonPreferredDCAlgorithms = true
                if (tlsSettings.tlsCertProfileOverride.isNotEmpty()) {
                    tlsCertProfileOverride = tlsSettings.tlsCertProfileOverride
                }
                if (tlsSettings.tlsVersionMinOverride.isNotEmpty()) {
                    tlsVersionMinOverride = tlsSettings.tlsVersionMinOverride
                }
                connTimeout = NATIVE_CONN_TIMEOUT_SEC
                info = true
                allowLocalLanAccess = false
                retryOnAuthFailed = false
            }

            val eval = eval_config(config)
            if (eval.error) {
                Log.e(TAG, "eval_config error for ${request.server.id}: ${eval.message}")
                if (!terminatedByUser.get() && !timedOut.get()) {
                    failSession(
                        sessionId = sessionId,
                        server = request.server,
                        category = ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG,
                        detail = "This server session expired. Trying another location…"
                    )
                }
                return
            }

            // If a relay explicitly requests user/pass authentication, VPN Gate uses "vpn" / "vpn"
            if (!eval.autologin) {
                val creds = ClientAPI_ProvideCreds().apply {
                    username = "vpn"
                    password = "vpn"
                    replacePasswordWithSessionID = true
                    cachePassword = false
                }
                provide_creds(creds)
            }

            val status = connect()
            Log.d(TAG, "OpenVPN 3 connect() exited: error=${status.error} status=${status.status} msg=${status.message}")

            if (!isCurrentSession(sessionId)) return
            if (terminatedByUser.get() || timedOut.get()) return

            val errorMsg = when {
                !lastNativeError.isNullOrBlank() -> lastNativeError!!
                handshakeCompleted.get() -> "Connection to ${request.server.countryName} was interrupted."
                else -> "Unable to reach ${request.server.countryName} server right now."
            }
            val category = if (status.status?.contains("TIMEOUT", ignoreCase = true) == true) {
                ConnectionErrorCategory.CONNECTION_TIMEOUT
            } else {
                lastErrorCategory
            }
            failSession(
                sessionId = sessionId,
                server = request.server,
                category = category,
                detail = errorMsg
            )
        }

        override fun pause_on_connection_timeout(): Boolean = false

        override fun socket_protect(socket: Int, remote: String?, ipv6: Boolean): Boolean {
            return protect(socket)
        }

        override fun tun_builder_new(): Boolean {
            localAddresses.clear()
            includedRoutes.clear()
            excludedRoutes.clear()
            dnsServers.clear()
            searchDomains.clear()
            tunMtu = DEFAULT_MTU
            return true
        }

        override fun tun_builder_set_layer(layer: Int): Boolean = layer == 3

        override fun tun_builder_set_remote_address(address: String?, ipv6: Boolean): Boolean = true

        override fun tun_builder_add_address(
            address: String?,
            prefixLength: Int,
            gateway: String?,
            ipv6: Boolean,
            net30: Boolean
        ): Boolean {
            if (!address.isNullOrBlank()) {
                localAddresses.add(CidrEntry(address.trim(), prefixLength, ipv6))
            }
            return true
        }

        override fun tun_builder_set_route_metric_default(metric: Int): Boolean = true

        override fun tun_builder_reroute_gw(ipv4: Boolean, ipv6: Boolean, flags: Long): Boolean {
            // Bit 65536 (RGR_EMULATE_DEF1 / local) bypasses default gateway reroute when requested
            if ((flags and 65536L) != 0L) return true
            if (ipv4) includedRoutes.add(CidrEntry("0.0.0.0", 0, ipv6 = false))
            if (ipv6) includedRoutes.add(CidrEntry("::", 0, ipv6 = true))
            return true
        }

        override fun tun_builder_add_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (address.isNullOrBlank() || address == "remote_host") return false
            includedRoutes.add(CidrEntry(address.trim(), prefixLength, ipv6))
            return true
        }

        override fun tun_builder_exclude_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (!address.isNullOrBlank() && address != "remote_host") {
                excludedRoutes.add(CidrEntry(address.trim(), prefixLength, ipv6))
            }
            return true
        }

        override fun tun_builder_add_dns_server(address: String?, ipv6: Boolean): Boolean {
            if (!address.isNullOrBlank()) {
                dnsServers.add(address.trim())
            }
            return true
        }

        override fun tun_builder_add_search_domain(domain: String?): Boolean {
            if (!domain.isNullOrBlank()) {
                searchDomains.add(domain.trim())
            }
            return true
        }

        override fun tun_builder_set_mtu(mtu: Int): Boolean {
            if (mtu in 576..9000) {
                tunMtu = mtu
            }
            return true
        }

        override fun tun_builder_set_session_name(name: String?): Boolean = true

        override fun tun_builder_persist(): Boolean = true

        override fun tun_builder_teardown(disconnect: Boolean) {
            Log.d(TAG, "tun_builder_teardown(disconnect=$disconnect)")
        }

        override fun tun_builder_establish(): Int {
            return try {
                val builder = Builder()
                    .setSession("VYROX VPN · ${request.server.countryName}")
                    .setMtu(tunMtu.coerceIn(1280, 1500))
                    .setBlocking(false)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                var hasIpv4Address = false
                var hasIpv6Address = false
                for (entry in localAddresses) {
                    runCatching {
                        builder.addAddress(entry.address, entry.prefixLength)
                        if (entry.ipv6) hasIpv6Address = true else hasIpv4Address = true
                    }.onFailure { err ->
                        Log.w(TAG, "Skipped invalid TUN address ${entry.address}/${entry.prefixLength}: ${err.message}")
                    }
                }

                if (!hasIpv4Address && !hasIpv6Address) {
                    Log.e(TAG, "No valid TUN interface address provided by relay")
                    return -1
                }

                var addedIpv4Route = false
                for (route in includedRoutes) {
                    if (route.ipv6 && !hasIpv6Address) continue
                    if (!route.ipv6 && !hasIpv4Address) continue
                    val normalized = normalizeRouteAddress(route.address, route.prefixLength, route.ipv6)
                    runCatching {
                        builder.addRoute(normalized, route.prefixLength)
                        if (!route.ipv6) addedIpv4Route = true
                    }.onFailure { err ->
                        Log.w(TAG, "Skipped invalid route $normalized/${route.prefixLength}: ${err.message}")
                    }
                }

                if (hasIpv4Address && !addedIpv4Route) {
                    runCatching { builder.addRoute("0.0.0.0", 0) }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    for (ex in excludedRoutes) {
                        if (ex.ipv6 && !hasIpv6Address) continue
                        if (!ex.ipv6 && !hasIpv4Address) continue
                        runCatching {
                            val normalized = normalizeRouteAddress(ex.address, ex.prefixLength, ex.ipv6)
                            val inet = InetAddress.getByName(normalized)
                            builder.excludeRoute(IpPrefix(inet, ex.prefixLength))
                        }
                    }
                }

                var addedDns = false
                for (dns in dnsServers.distinct()) {
                    runCatching {
                        builder.addDnsServer(dns)
                        addedDns = true
                    }
                }
                if (!addedDns) {
                    runCatching { builder.addDnsServer("1.1.1.1") }
                    runCatching { builder.addDnsServer("8.8.8.8") }
                }

                for (domain in searchDomains.distinct()) {
                    runCatching { builder.addSearchDomain(domain) }
                }

                val tunInterface = builder.establish()
                if (tunInterface == null) {
                    Log.e(TAG, "VpnService.Builder.establish() returned null (permission revoked or conflicting VPN)")
                    lastErrorCategory = ConnectionErrorCategory.PERMISSION_DENIED
                    lastNativeError = "Android denied tunnel creation. Ensure no other always-on VPN is blocking VYROX VPN."
                    return -1
                }
                tunInterface.detachFd()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to establish Android TUN interface", e)
                lastNativeError = e.localizedMessage ?: "Failed to create Android VPN TUN interface."
                -1
            }
        }

        override fun event(ev: ClientAPI_Event?) {
            if (ev == null || !isCurrentSession(sessionId)) return
            val name = ev.name.orEmpty()
            val info = ev.info.orEmpty()
            Log.d(TAG, "OpenVPN3 EVENT: name=$name error=${ev.error} fatal=${ev.fatal} info=$info")

            if (terminatedByUser.get() || timedOut.get()) return

            if (ev.error || ev.fatal) {
                lastNativeError = buildReadableNativeError(name, info)
                lastErrorCategory = mapNativeErrorCategory(name)
                if (ev.fatal || name == "CONNECTION_TIMEOUT" || name == "CERT_VERIFY_FAIL" || name == "AUTH_FAILED") {
                    runCatching { stop() }
                }
                return
            }

            when (name) {
                "RESOLVE" -> emitConnectingStage("Locating server…")
                "WAIT" -> emitConnectingStage("Connecting to ${request.server.countryName}…")
                "CONNECTING" -> emitConnectingStage("Securing connection…")
                "GET_CONFIG" -> emitConnectingStage("Configuring protection…")
                "ASSIGN_IP" -> emitConnectingStage("Finalizing tunnel…")
                "RECONNECTING" -> emitConnectingStage("Reconnecting…")
                "CONNECTED" -> {
                    watchdogJob?.cancel()
                    handshakeCompleted.set(true)
                    val connectedSince = System.currentTimeMillis()
                    val protocolLabel = "Encrypted Tunnel"
                    updateForegroundNotification("Protected · ${request.server.publicDisplayName}")
                    VpnConnectionBus.updateState(
                        ConnectionState.Connected(
                            server = request.server,
                            connectedSinceEpochMs = connectedSince,
                            activeProtocolLabel = protocolLabel
                        )
                    )
                    VpnConnectionBus.notifyServerConnected(request.server)
                    startStatsMonitor(
                        sessionId = sessionId,
                        client = this,
                        server = request.server,
                        connectedSinceMs = connectedSince,
                        protocolLabel = protocolLabel
                    )
                }
            }
        }

        override fun log(info: ClientAPI_LogInfo?) {
            val text = info?.text?.trim()
            if (!text.isNullOrEmpty()) {
                Log.d(TAG, "ovpn3: $text")
            }
        }

        private fun emitConnectingStage(stage: String) {
            if (!handshakeCompleted.get() && !terminatedByUser.get() && isCurrentSession(sessionId)) {
                VpnConnectionBus.updateState(
                    ConnectionState.Connecting(
                        server = request.server,
                        attempt = request.attempt,
                        maxAttempts = request.maxAttempts,
                        stageLabel = stage
                    )
                )
            }
        }
    }

    private data class CidrEntry(
        val address: String,
        val prefixLength: Int,
        val ipv6: Boolean
    )

    companion object {
        private const val TAG = "VyroxOpenVpnService"
        private const val CHANNEL_ID = "vyrox_vpn_tunnel_channel"
        private const val NOTIFICATION_ID = 41001
        private const val DEFAULT_MTU = 1420
        private const val NATIVE_CONN_TIMEOUT_SEC = 18
        private const val HANDSHAKE_TIMEOUT_MS = 22_000L

        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"

        @Volatile
        private var nativeLoaded: Boolean = false

        private fun ensureNativeLibraryLoaded(): Boolean {
            if (nativeLoaded) return true
            return synchronized(this) {
                if (nativeLoaded) return@synchronized true
                runCatching {
                    System.loadLibrary("ovpn3")
                    nativeLoaded = true
                    true
                }.getOrElse { err ->
                    Log.e(TAG, "Unable to load libovpn3.so", err)
                    false
                }
            }
        }

        internal fun normalizeRouteAddress(address: String, prefixLength: Int, ipv6: Boolean): String {
            if (ipv6 || prefixLength !in 0..32) return address
            return runCatching {
                val inet = InetAddress.getByName(address)
                if (inet !is Inet4Address) return address
                val bytes = inet.address
                val rawInt = ((bytes[0].toInt() and 0xFF) shl 24) or
                    ((bytes[1].toInt() and 0xFF) shl 16) or
                    ((bytes[2].toInt() and 0xFF) shl 8) or
                    (bytes[3].toInt() and 0xFF)
                val mask = if (prefixLength == 0) 0 else (-1 shl (32 - prefixLength))
                val masked = rawInt and mask
                "${(masked ushr 24) and 0xFF}.${(masked ushr 16) and 0xFF}.${(masked ushr 8) and 0xFF}.${masked and 0xFF}"
            }.getOrDefault(address)
        }

        internal fun mapNativeErrorCategory(eventName: String): ConnectionErrorCategory {
            return when (eventName.uppercase()) {
                "CONNECTION_TIMEOUT", "HANDSHAKE_TIMEOUT" -> ConnectionErrorCategory.CONNECTION_TIMEOUT
                "CERT_VERIFY_FAIL", "PARSE_ERROR", "PROFILE_ERROR" -> ConnectionErrorCategory.INVALID_OR_EXPIRED_CONFIG
                "NETWORK_UNAVAILABLE" -> ConnectionErrorCategory.NETWORK_UNAVAILABLE
                else -> ConnectionErrorCategory.SERVER_UNAVAILABLE
            }
        }

        internal fun buildReadableNativeError(eventName: String, info: String): String {
            return when (eventName.uppercase()) {
                "CONNECTION_TIMEOUT" -> "Server timed out while establishing a secure connection."
                "TRANSPORT_ERROR" -> "Unable to reach this server right now."
                "CERT_VERIFY_FAIL" -> "Security check failed on this server. Trying another location."
                "AUTH_FAILED" -> "Server declined the session. Try another location."
                "TUN_SETUP_FAILED" -> "System VPN setup failed. Ensure no other VPN is active."
                else -> "Connection interrupted. Please try another location."
            }
        }

        internal data class NativeTlsSettings(
            val tlsCertProfileOverride: String,
            val tlsVersionMinOverride: String
        )

        /**
         * Resolves valid OpenVPN 3 (libovpn3.so) TLS overrides per verified provider:
         * - VPN Gate (SoftEther): uses "insecure" cert profile (OpenSSL SECLEVEL=0 for SHA-1 / RSA-1024)
         *   and exact OpenVPN 3 enum "tls_1_0" (NOT "1.0", which eval_config rejects).
         * - Riseup LEAP (modern ECDSA TLS 1.2+ AES-256-GCM): keeps native OpenVPN 3 defaults.
         */
        internal fun resolveTlsSettings(providerId: String): NativeTlsSettings {
            return when (providerId) {
                com.example.domain.provider.ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL -> NativeTlsSettings(
                    tlsCertProfileOverride = "insecure",
                    tlsVersionMinOverride = "tls_1_0"
                )
                else -> NativeTlsSettings(
                    tlsCertProfileOverride = "",
                    tlsVersionMinOverride = ""
                )
            }
        }

        fun buildConnectIntent(context: Context): Intent =
            Intent(context, VyroxOpenVpnService::class.java).apply {
                action = ACTION_CONNECT
            }

        fun buildDisconnectIntent(context: Context): Intent =
            Intent(context, VyroxOpenVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
    }
}
