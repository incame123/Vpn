package com.example.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.example.data.local.SettingsDataStore
import com.example.data.local.VyroxDatabase
import com.example.data.security.AndroidKeystoreConfigCipher
import com.example.domain.model.VpnProtocol
import com.example.domain.model.VpnServer
import com.example.notifications.VyroxPushScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Boot receiver that restores scheduled daily reminder alarms and optionally
 * starts VyroxOpenVpnService if Start on Boot is enabled.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsDataStore(context).settingsFlow.first()
                if (settings.dailyPushNotifications) {
                    VyroxPushScheduler.scheduleAll(context.applicationContext)
                }
                if (!settings.startOnBoot) return@launch
                if (VpnService.prepare(context) != null) return@launch

                val dao = VyroxDatabase.getInstance(context).authorizedServerDao()
                val target = settings.selectedServerId?.let { dao.getById(it) }
                    ?: dao.getAllSnapshot().firstOrNull { it.isAvailable && it.isApprovedProvider }
                    ?: return@launch

                val rawOvpn = AndroidKeystoreConfigCipher().decrypt(target.encryptedOvpnPayload)
                    ?: return@launch
                val sanitized = OpenVpnConfigParser.sanitizeForOpenVpn3(rawOvpn)
                val server = VpnServer(
                    id = target.id,
                    providerId = target.providerId,
                    providerName = target.providerName,
                    name = target.name,
                    countryCode = target.countryCode,
                    countryName = target.countryName,
                    regionCity = target.regionCity,
                    hostname = target.hostname,
                    ipAddress = target.ipAddress,
                    protocol = runCatching { VpnProtocol.valueOf(target.protocol) }.getOrDefault(VpnProtocol.OPENVPN),
                    transport = target.transport,
                    port = target.port,
                    isAvailable = target.isAvailable,
                    measuredPingMs = target.measuredPingMs,
                    reportedPingMs = target.reportedPingMs,
                    reportedSpeedBps = target.reportedSpeedBps,
                    qualityScore = target.qualityScore,
                    activeSessions = target.activeSessions,
                    uptimePercent = target.uptimePercent,
                    loadPercent = target.loadPercent,
                    logPolicy = target.logPolicy,
                    operatorName = target.operatorName,
                    lastCheckedEpochMs = target.lastCheckedEpochMs,
                    expiresAtEpochMs = target.expiresAtEpochMs,
                    isApprovedProvider = target.isApprovedProvider,
                    hasValidConfig = target.hasValidConfig,
                    lastUsedEpochMs = target.lastUsedEpochMs,
                    recentSuccessCount = target.recentSuccessCount
                )
                VpnSessionBridge.setConnectRequest(
                    VpnConnectRequest(
                        server = server,
                        sanitizedOvpnConfig = sanitized,
                        attempt = 1,
                        maxAttempts = 1
                    )
                )
                ContextCompat.startForegroundService(
                    context,
                    VyroxOpenVpnService.buildConnectIntent(context)
                )
            } catch (_: Exception) {
                // Android 12+ background FGS restrictions may prevent silent start; handled gracefully.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
