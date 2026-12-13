package com.example.domain.model

enum class ThemeMode(val label: String) {
    DARK("Dark Mode"),
    LIGHT("Light Mode"),
    SYSTEM("System Default")
}

enum class VpnProtocol(
    val displayName: String,
    val description: String,
    val isImplemented: Boolean
) {
    AUTOMATIC(
        displayName = "Automatic (Recommended)",
        description = "Automatically selects the fastest, most stable encrypted connection.",
        isImplemented = true
    ),
    OPENVPN(
        displayName = "Encrypted Tunnel",
        description = "Standard high-security encrypted VPN connection.",
        isImplemented = true
    ),
    L2TP_IPSEC(
        displayName = "Legacy Tunnel (Unavailable)",
        description = "Not enabled in this version. Use Automatic for best speed and security.",
        isImplemented = false
    )
}

enum class ProviderPermissionStatus(val label: String) {
    APPROVED("Authorized"),
    NOT_APPROVED("Not Approved (Disabled)")
}

/**
 * Provider Integration Record documenting verified third-party directory permissions and disclosures.
 */
data class ProviderIntegrationRecord(
    val providerId: String,
    val providerName: String,
    val officialDocsUrl: String,
    val permittedUseSummary: String,
    val permissionStatus: ProviderPermissionStatus,
    val supportedProtocols: List<VpnProtocol>,
    val discoveryMethod: String,
    val configRetrievalMethod: String,
    val authRequirement: String,
    val loggingDisclosure: String,
    val rateLimitDescription: String,
    val lastTermsReviewDate: String,
    val enabled: Boolean
)

data class VpnServer(
    val id: String,
    val providerId: String,
    val providerName: String,
    val name: String,
    val countryCode: String,
    val countryName: String,
    val regionCity: String? = null,
    val hostname: String,
    val ipAddress: String? = null,
    val protocol: VpnProtocol = VpnProtocol.OPENVPN,
    val transport: String = "UDP",
    val port: Int = 1194,
    val isAvailable: Boolean = true,
    val measuredPingMs: Int? = null,
    val reportedPingMs: Int? = null,
    val reportedSpeedBps: Long? = null,
    val qualityScore: Long = 0L,
    val activeSessions: Int? = null,
    val uptimePercent: Int? = null,
    val loadPercent: Int? = null,
    val logPolicy: String? = null,
    val operatorName: String? = null,
    val lastCheckedEpochMs: Long = 0L,
    val expiresAtEpochMs: Long? = null,
    val isApprovedProvider: Boolean = false,
    val hasValidConfig: Boolean = false,
    val lastUsedEpochMs: Long = 0L,
    val recentSuccessCount: Int = 0
) {
    /**
     * Best real latency value available: prefers live device-measured TCP latency,
     * falling back to provider-reported ping only when positive. Never fabricated.
     */
    val effectivePingMs: Int?
        get() = measuredPingMs ?: reportedPingMs?.takeIf { it > 0 }

    /**
     * Clean, privacy-safe public location label.
     * Never exposes raw hostnames, IPs, ports, operator names, or upstream provider tags.
     */
    val publicDisplayName: String
        get() {
            val cleanCountry = countryName.trim().ifBlank { countryCode }
            val trimmedName = name.trim()
            val looksSafe = trimmedName.isNotBlank() &&
                !trimmedName.contains("vpn", ignoreCase = true) &&
                !trimmedName.contains("relay", ignoreCase = true) &&
                !trimmedName.contains("opengw", ignoreCase = true) &&
                !trimmedName.contains("riseup", ignoreCase = true) &&
                !trimmedName.contains("public-", ignoreCase = true) &&
                !trimmedName.contains('.')
            if (looksSafe) return trimmedName

            val safeCity = regionCity?.trim()?.takeIf { city ->
                city.isNotBlank() &&
                    city.length <= 24 &&
                    !city.contains('.') &&
                    !city.contains("vpn", ignoreCase = true) &&
                    !city.equals(cleanCountry, ignoreCase = true) &&
                    city.all { ch -> ch.isLetter() || ch == ' ' || ch == '-' || ch == ',' }
            }
            return if (safeCity != null) "$cleanCountry · $safeCity" else cleanCountry
        }

    fun isExpired(nowMs: Long): Boolean =
        expiresAtEpochMs != null && expiresAtEpochMs > 0L && nowMs >= expiresAtEpochMs
}

enum class ConnectionErrorCategory(
    val title: String,
    val description: String,
    val recoverable: Boolean
) {
    SERVER_UNAVAILABLE(
        title = "Server Unavailable",
        description = "This server is currently busy or unreachable. Try another location or use Smart Auto.",
        recoverable = true
    ),
    NETWORK_UNAVAILABLE(
        title = "No Internet Connection",
        description = "No active internet connection was detected on this device. Enable Wi-Fi or mobile data and try again.",
        recoverable = true
    ),
    PERMISSION_DENIED(
        title = "VPN Permission Required",
        description = "Please allow the system VPN prompt to establish a protected connection.",
        recoverable = false
    ),
    UNSUPPORTED_PROTOCOL(
        title = "Connection Mode Unavailable",
        description = "Please switch connection mode back to Automatic in Settings.",
        recoverable = false
    ),
    INVALID_OR_EXPIRED_CONFIG(
        title = "Server List Outdated",
        description = "This server session expired. Refresh the server list to load active locations.",
        recoverable = true
    ),
    CONNECTION_TIMEOUT(
        title = "Connection Timed Out",
        description = "The server took too long to respond. Switching to another location usually resolves this.",
        recoverable = true
    ),
    NO_APPROVED_SERVERS(
        title = "No Servers Ready",
        description = "No servers are currently loaded. Tap Refresh to update available locations.",
        recoverable = false
    )
}

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Preparing(val message: String = "Preparing secure connection…") : ConnectionState
    data object RequestingPermission : ConnectionState
    data class Connecting(
        val server: VpnServer,
        val attempt: Int = 1,
        val maxAttempts: Int = 5,
        val stageLabel: String? = null
    ) : ConnectionState

    data class Connected(
        val server: VpnServer,
        val connectedSinceEpochMs: Long,
        val activeProtocolLabel: String,
        val downloadBytesPerSec: Long = 0L,
        val uploadBytesPerSec: Long = 0L,
        val sessionTotalBytes: Long = 0L,
        val publicIpAddress: String? = null
    ) : ConnectionState

    data class Reconnecting(
        val server: VpnServer?,
        val attempt: Int,
        val maxAttempts: Int,
        val reason: String
    ) : ConnectionState

    data object Disconnecting : ConnectionState

    data class Failed(
        val category: ConnectionErrorCategory,
        val detailMessage: String = category.description,
        val server: VpnServer? = null
    ) : ConnectionState
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val onboardingCompleted: Boolean = false,
    val autoConnect: Boolean = false,
    val autoReconnect: Boolean = true,
    val killSwitchEnabled: Boolean = false,
    val startOnBoot: Boolean = false,
    val connectionNotifications: Boolean = true,
    val dailyPushNotifications: Boolean = true,
    val notificationPromptShown: Boolean = false,
    val smartAutoEnabled: Boolean = true,
    val autoRefreshServers: Boolean = true,
    val preferredCountryCode: String = "",
    val selectedServerId: String? = null,
    val selectedProtocol: VpnProtocol = VpnProtocol.AUTOMATIC,
    val hapticFeedback: Boolean = true,
    val soundEffects: Boolean = false,
    val dataUsageWarning: Boolean = false,
    val lastDirectoryRefreshEpochMs: Long = 0L
)

enum class HistoryOutcome(val label: String) {
    COMPLETED("Completed"),
    FAILED("Failed"),
    TIMEOUT("Timed Out"),
    CANCELLED("Cancelled")
}

data class ConnectionHistoryRecord(
    val id: Long = 0L,
    val serverId: String,
    val serverName: String,
    val countryName: String,
    val protocolName: String,
    val startedAtEpochMs: Long,
    val durationSeconds: Long,
    val outcome: HistoryOutcome,
    val note: String = ""
)

enum class NotificationEventType {
    CONNECTED,
    DISCONNECTED,
    SERVER_SWITCH,
    FAILED,
    SERVER_LIST_UPDATED,
    APP_NOTICE
}

data class NotificationRecord(
    val id: Long = 0L,
    val type: NotificationEventType,
    val title: String,
    val message: String,
    val timestampEpochMs: Long
)

enum class DiagnosticStatus {
    NOT_TESTED,
    CHECKING,
    PASSED,
    WARNING,
    FAILED
}

data class DiagnosticItemResult(
    val status: DiagnosticStatus = DiagnosticStatus.NOT_TESTED,
    val value: String = "Not tested"
)

data class NetworkDiagnosticsState(
    val isRunning: Boolean = false,
    val internetConnectivity: DiagnosticItemResult = DiagnosticItemResult(),
    val vpnServiceStatus: DiagnosticItemResult = DiagnosticItemResult(
        status = DiagnosticStatus.NOT_TESTED,
        value = "Idle"
    ),
    val serverReachability: DiagnosticItemResult = DiagnosticItemResult(),
    val pingTest: DiagnosticItemResult = DiagnosticItemResult(
        status = DiagnosticStatus.NOT_TESTED,
        value = "-- ms"
    ),
    val dnsStatus: DiagnosticItemResult = DiagnosticItemResult(),
    val lastRunEpochMs: Long? = null
)

enum class ServerDirectoryState {
    IDLE,
    LOADING,
    REFRESHING,
    READY,
    STALE,
    EMPTY,
    UNAVAILABLE
}
