package com.example.domain.smart

import com.example.domain.model.VpnServer
import com.example.domain.provider.ProviderRegistry

/**
 * Pure, testable Smart Auto server ranking and bounded failover/backoff engine.
 * Ranks strictly on real verified availability, latency, quality score, load, and local success.
 */
object SmartAutoSelector {

    const val MAX_ACCEPTABLE_MEASURED_PING_MS = 350

    fun filterEligible(
        servers: List<VpnServer>,
        nowEpochMs: Long
    ): List<VpnServer> {
        val base = servers.filter { server ->
            server.isApprovedProvider &&
                ProviderRegistry.isProviderApproved(server.providerId) &&
                server.protocol.isImplemented &&
                server.hasValidConfig &&
                server.isAvailable &&
                !server.isExpired(nowEpochMs)
        }
        // Drop sluggish relays (>350ms measured ping) whenever healthier relays are available
        val healthy = base.filter { it.measuredPingMs == null || it.measuredPingMs <= MAX_ACCEPTABLE_MEASURED_PING_MS }
        return if (healthy.isNotEmpty()) healthy else base
    }

    fun rankCandidates(
        servers: List<VpnServer>,
        preferredCountryCode: String = "",
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<VpnServer> {
        val eligible = filterEligible(servers, nowEpochMs)
        val normalizedPreferred = preferredCountryCode.trim().uppercase()

        return eligible.sortedWith(
            compareByDescending<VpnServer> {
                normalizedPreferred.isNotEmpty() && it.countryCode.equals(normalizedPreferred, ignoreCase = true)
            }
                .thenBy { it.effectivePingMs ?: Int.MAX_VALUE } // Strict ascending ping: lowest ms at top, highest ms / unknown at bottom
                .thenBy { it.measuredPingMs == null } // Prefer verified live ping on equal latency
                .thenByDescending { it.transport.equals("TCP", ignoreCase = true) }
                .thenByDescending { it.qualityScore }
                .thenBy { it.loadPercent ?: 100 }
                .thenByDescending { it.uptimePercent ?: -1 }
                .thenByDescending { it.recentSuccessCount }
                .thenBy { it.name.lowercase() }
        )
    }

    fun pickBestServer(
        servers: List<VpnServer>,
        preferredCountryCode: String = "",
        excludedServerIds: Set<String> = emptySet(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): VpnServer? {
        return rankCandidates(servers, preferredCountryCode, nowEpochMs)
            .firstOrNull { it.id !in excludedServerIds }
    }
}

/**
 * Bounded retry & exponential backoff policy for Auto Reconnect and Server Failover.
 */
object RetryBackoffPolicy {
    const val MAX_RETRY_ATTEMPTS = 5
    private const val BASE_DELAY_MS = 800L
    private const val MAX_DELAY_MS = 8_000L

    fun shouldRetry(attempt: Int, autoReconnectEnabled: Boolean, isRecoverable: Boolean): Boolean {
        return autoReconnectEnabled && isRecoverable && attempt < MAX_RETRY_ATTEMPTS
    }

    fun nextDelayMs(attempt: Int): Long {
        if (attempt <= 1) return BASE_DELAY_MS
        val multiplier = 1L shl (attempt - 1).coerceAtMost(4)
        return (BASE_DELAY_MS * multiplier).coerceAtMost(MAX_DELAY_MS)
    }
}
