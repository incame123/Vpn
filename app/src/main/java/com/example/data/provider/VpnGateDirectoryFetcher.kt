package com.example.data.provider

import com.example.domain.model.VpnProtocol
import com.example.domain.model.VpnServer
import com.example.domain.provider.ProviderRegistry
import com.example.vpn.OpenVpnConfigParser
import com.example.vpn.OvpnParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class ParsedDirectoryServer(
    val server: VpnServer,
    val rawOvpnConfig: String
)

sealed interface DirectoryFetchResult {
    data class Success(
        val validServers: List<ParsedDirectoryServer>,
        val skippedInvalidCount: Int
    ) : DirectoryFetchResult

    data class Error(val message: String, val isRateLimited: Boolean = false) : DirectoryFetchResult
}

/**
 * Real automatic server discovery fetcher for the official VPN Gate Academic Relay CSV API
 * (https://www.vpngate.net/api/iphone/).
 *
 * Strictly parses live CSV records, decodes embedded Base64 OpenVPN profiles, validates every
 * profile with OpenVpnConfigParser, and never fabricates servers, pings, or speeds.
 */
class VpnGateDirectoryFetcher(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    suspend fun fetchLiveVpnGateDirectory(): DirectoryFetchResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(VPNGATE_CSV_ENDPOINT)
            .header("Accept", "text/plain, text/csv, */*")
            .header("User-Agent", "VYROX-VPN-Android/1.0")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    return@withContext DirectoryFetchResult.Error(
                        message = "Server directory rate limit reached. Please try again in a moment.",
                        isRateLimited = true
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext DirectoryFetchResult.Error(
                        message = "Unable to refresh server list right now. Please try again."
                    )
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext DirectoryFetchResult.Error(
                        message = "Server directory returned an empty response."
                    )
                }
                parseVpnGateCsv(body)
            }
        } catch (_: java.net.SocketTimeoutException) {
            DirectoryFetchResult.Error("Connection timed out while refreshing servers.")
        } catch (_: java.net.UnknownHostException) {
            DirectoryFetchResult.Error("Unable to reach server directory. Check your internet connection.")
        } catch (_: Exception) {
            DirectoryFetchResult.Error("Unable to refresh server list right now.")
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parseVpnGateCsv(csvBody: String, nowEpochMs: Long = System.currentTimeMillis()): DirectoryFetchResult {
        if (csvBody.isBlank()) {
            return DirectoryFetchResult.Error("Server directory payload is empty.")
        }

        val valid = mutableListOf<ParsedDirectoryServer>()
        val seenIds = mutableSetOf<String>()
        var skipped = 0
        var sawHeaderOrMarker = false

        for (rawLine in csvBody.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("*")) {
                sawHeaderOrMarker = true
                continue
            }
            if (line.startsWith("#")) {
                sawHeaderOrMarker = true
                continue
            }

            val cols = parseCsvLine(line)
            if (cols.size < 15) {
                skipped++
                continue
            }

            val hostName = cols[0].trim()
            val ip = cols[1].trim()
            val score = cols[2].trim().toLongOrNull() ?: 0L
            val pingMs = cols[3].trim().toIntOrNull()?.takeIf { it > 0 }
            val speedBps = cols[4].trim().toLongOrNull()?.takeIf { it > 0L }
            val countryLong = cols[5].trim()
            val countryShort = cols[6].trim().uppercase().take(2)
            val numSessions = cols[7].trim().toIntOrNull()?.coerceAtLeast(0)
            val uptimeMs = cols[8].trim().toLongOrNull()?.coerceAtLeast(0L)
            val logType = cols[11].trim().takeIf { it.isNotBlank() }
            val operator = cols[12].trim().takeIf { it.isNotBlank() }
            val base64Config = cols[14].trim()

            if (ip.isEmpty() || countryShort.length != 2 || base64Config.isEmpty()) {
                skipped++
                continue
            }

            // Strict quality filter: automatically discard slow, overloaded, or high-latency volunteer relays
            val isWeakRelay = score <= 0L ||
                (speedBps != null && speedBps < MIN_QUALITY_SPEED_BPS) ||
                (pingMs != null && pingMs > MAX_REPORTED_PING_MS) ||
                (numSessions != null && numSessions > MAX_ACTIVE_SESSIONS)
            if (isWeakRelay) {
                skipped++
                continue
            }

            val decodedOvpn = runCatching {
                Base64.Mime.decode(base64Config).decodeToString()
            }.getOrNull()

            if (decodedOvpn.isNullOrBlank()) {
                skipped++
                continue
            }

            when (val parsedOvpn = OpenVpnConfigParser.parseAndValidate(decodedOvpn)) {
                is OvpnParseResult.Invalid -> {
                    skipped++
                }
                is OvpnParseResult.Valid -> {
                    val serverId = "vpngate_${hostName.lowercase().ifBlank { ip }}_${parsedOvpn.port}"
                    if (!seenIds.add(serverId)) continue

                    val cleanCountry = countryLong.ifBlank { countryShort }

                    // Convert real uptime duration into a relative stability metric only when present
                    val uptimeIndicator = uptimeMs?.let { ms ->
                        val hours = ms / 3_600_000L
                        when {
                            hours >= 72 -> 99
                            hours >= 24 -> 95
                            hours >= 6 -> 90
                            hours >= 1 -> 85
                            else -> 75
                        }
                    }

                    // Approximate relative load indicator strictly from real active session count
                    val loadIndicator = numSessions?.let { sessions ->
                        ((sessions * 100) / 150).coerceIn(1, 100)
                    }

                    val server = VpnServer(
                        id = serverId,
                        providerId = ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL,
                        providerName = "VYROX Network",
                        name = cleanCountry,
                        countryCode = countryShort,
                        countryName = cleanCountry,
                        regionCity = null,
                        hostname = parsedOvpn.remoteHost,
                        ipAddress = ip,
                        protocol = VpnProtocol.OPENVPN,
                        transport = parsedOvpn.transport,
                        port = parsedOvpn.port,
                        isAvailable = true,
                        measuredPingMs = null,
                        reportedPingMs = pingMs,
                        reportedSpeedBps = speedBps,
                        qualityScore = score,
                        activeSessions = numSessions,
                        uptimePercent = uptimeIndicator,
                        loadPercent = loadIndicator,
                        logPolicy = null,
                        operatorName = null,
                        lastCheckedEpochMs = nowEpochMs,
                        expiresAtEpochMs = nowEpochMs + DEFAULT_RELAY_TTL_MS,
                        isApprovedProvider = ProviderRegistry.isProviderApproved(
                            ProviderRegistry.PROVIDER_VPNGATE_OFFICIAL
                        ),
                        hasValidConfig = true
                    )
                    valid.add(ParsedDirectoryServer(server = server, rawOvpnConfig = decodedOvpn))
                }
            }
        }

        if (valid.isEmpty() && !sawHeaderOrMarker) {
            return DirectoryFetchResult.Error("Unable to refresh server list right now.")
        }

        // Select top quality servers across countries, then assign clean numbered location labels (never raw hostnames)
        val countryCounters = mutableMapOf<String, Int>()
        val rankedTop = valid
            .sortedWith(
                compareBy<ParsedDirectoryServer> { it.server.reportedPingMs ?: Int.MAX_VALUE }
                    .thenByDescending { it.server.transport.equals("TCP", ignoreCase = true) }
                    .thenByDescending { it.server.qualityScore }
                    .thenByDescending { it.server.reportedSpeedBps ?: 0L }
            )
            .take(MAX_CACHED_SERVERS)
            .map { item ->
                val count = (countryCounters[item.server.countryCode] ?: 0) + 1
                countryCounters[item.server.countryCode] = count
                item.copy(
                    server = item.server.copy(
                        name = "${item.server.countryName} #$count"
                    )
                )
            }

        return DirectoryFetchResult.Success(
            validServers = rankedTop,
            skippedInvalidCount = skipped
        )
    }

    /**
     * Performs a real lightweight TCP handshake reachability + latency check.
     * Returns measured milliseconds or null if unreachable (never fabricates ping).
     */
    suspend fun measureTcpLatencyMs(hostname: String, port: Int, timeoutMs: Int = 2_200): Int? =
        withContext(Dispatchers.IO) {
            if (hostname.isBlank() || port !in 1..65535) return@withContext null
            val startNs = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(hostname, port), timeoutMs)
                }
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
                elapsedMs.coerceAtLeast(1)
            } catch (_: Exception) {
                null
            }
        }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    companion object {
        const val VPNGATE_CSV_ENDPOINT = "https://www.vpngate.net/api/iphone/"
        private const val DEFAULT_RELAY_TTL_MS = 6 * 60 * 60 * 1000L // 6 hours
        private const val MAX_CACHED_SERVERS = 55
        private const val MIN_QUALITY_SPEED_BPS = 5_000_000L // Minimum 5 Mbps capacity
        private const val MAX_REPORTED_PING_MS = 300
        private const val MAX_ACTIVE_SESSIONS = 180
    }
}
