package com.example.data.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.provider.VpnGateDirectoryFetcher
import com.example.domain.model.ConnectionState
import com.example.domain.model.DiagnosticItemResult
import com.example.domain.model.DiagnosticStatus
import com.example.domain.model.NetworkDiagnosticsState
import com.example.domain.model.VpnServer
import com.example.vpn.VpnConnectionBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Real Android network diagnostics runner.
 * Reports only verified OS / socket / DNS results — never fabricates ping or status.
 */
class NetworkDiagnosticsRunner(
    private val context: Context,
    private val directoryFetcher: VpnGateDirectoryFetcher = VpnGateDirectoryFetcher(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
) {
    fun hasActiveInternet(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
    }

    fun isSystemVpnTransportActive(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    suspend fun runFullDiagnostics(targetServer: VpnServer?): NetworkDiagnosticsState =
        withContext(Dispatchers.IO) {
            val internetOnline = hasActiveInternet()
            val internetResult = if (internetOnline) {
                DiagnosticItemResult(DiagnosticStatus.PASSED, "Connected")
            } else {
                DiagnosticItemResult(DiagnosticStatus.FAILED, "Offline")
            }

            val vpnState = VpnConnectionBus.state.value
            val vpnServiceResult = when {
                vpnState is ConnectionState.Connected && isSystemVpnTransportActive() ->
                    DiagnosticItemResult(DiagnosticStatus.PASSED, "Protected Tunnel Active")
                vpnState is ConnectionState.Connected ->
                    DiagnosticItemResult(DiagnosticStatus.PASSED, "Connected")
                vpnState is ConnectionState.Connecting || vpnState is ConnectionState.Reconnecting ->
                    DiagnosticItemResult(DiagnosticStatus.WARNING, "Connecting…")
                else ->
                    DiagnosticItemResult(DiagnosticStatus.PASSED, "Ready")
            }

            val dnsResult = if (!internetOnline) {
                DiagnosticItemResult(DiagnosticStatus.FAILED, "No Internet")
            } else {
                val dnsHost = targetServer?.hostname?.takeIf { it.isNotBlank() } ?: "dns.google"
                val resolved = runCatching { InetAddress.getByName(dnsHost) }.getOrNull()
                if (resolved != null) {
                    DiagnosticItemResult(DiagnosticStatus.PASSED, "Working")
                } else {
                    DiagnosticItemResult(DiagnosticStatus.FAILED, "Resolution Failed")
                }
            }

            val (reachabilityResult, pingResult) = when {
                !internetOnline -> {
                    DiagnosticItemResult(DiagnosticStatus.FAILED, "No Internet") to
                        DiagnosticItemResult(DiagnosticStatus.FAILED, "-- ms")
                }
                targetServer == null -> {
                    DiagnosticItemResult(
                        DiagnosticStatus.WARNING,
                        "No servers loaded — tap Refresh"
                    ) to DiagnosticItemResult(DiagnosticStatus.WARNING, "-- ms")
                }
                else -> {
                    val latency = directoryFetcher.measureTcpLatencyMs(
                        hostname = targetServer.hostname,
                        port = targetServer.port
                    )
                    if (latency != null) {
                        DiagnosticItemResult(
                            DiagnosticStatus.PASSED,
                            "Reachable (${targetServer.countryName})"
                        ) to DiagnosticItemResult(DiagnosticStatus.PASSED, "$latency ms")
                    } else {
                        DiagnosticItemResult(
                            DiagnosticStatus.FAILED,
                            "Server Unreachable"
                        ) to DiagnosticItemResult(DiagnosticStatus.FAILED, "Timeout")
                    }
                }
            }

            NetworkDiagnosticsState(
                isRunning = false,
                internetConnectivity = internetResult,
                vpnServiceStatus = vpnServiceResult,
                serverReachability = reachabilityResult,
                pingTest = pingResult,
                dnsStatus = dnsResult,
                lastRunEpochMs = System.currentTimeMillis()
            )
        }

    /**
     * Safely queries public IP over HTTPS only when user explicitly taps reveal.
     */
    suspend fun fetchRealPublicIp(): String? = withContext(Dispatchers.IO) {
        if (!hasActiveInternet()) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url("https://api.ipify.org")
                .header("User-Agent", "VYROX-VPN-Android/1.0")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val ip = resp.body?.string()?.trim().orEmpty()
                if (ip.matches(Regex("^[0-9a-fA-F:.]{7,45}$"))) ip else null
            }
        }.getOrNull()
    }
}
