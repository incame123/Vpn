package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.model.ConnectionState
import com.example.domain.model.VpnServer
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxDestructiveButton
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxPrimaryButton
import com.example.ui.components.VyroxSecondaryButton
import com.example.ui.components.VyroxTopBar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalVyroxColors
import kotlinx.coroutines.delay

@Composable
fun ConnectionDetailsScreen(
    connectionState: ConnectionState,
    isSmartAuto: Boolean,
    activeServer: VpnServer?,
    onSwitchServer: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    val connected = connectionState as? ConnectionState.Connected

    var durationSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(connected) {
        if (connected != null) {
            while (true) {
                durationSec = ((System.currentTimeMillis() - connected.connectedSinceEpochMs) / 1000L)
                    .coerceAtLeast(0L)
                delay(1_000L)
            }
        } else {
            durationSec = 0L
        }
    }

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(title = "Connection Details", onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Status Summary Card
                VyroxGlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (connectionState) {
                                    is ConnectionState.Connected -> "Protected Connection"
                                    is ConnectionState.Connecting -> "Connecting…"
                                    is ConnectionState.Reconnecting -> "Switching Location…"
                                    is ConnectionState.Failed -> connectionState.category.title
                                    else -> "Not Connected"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (connected != null) vyroxColors.connectedGreen else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = activeServer?.let { "${countryFlagEmoji(it.countryCode)} ${it.publicDisplayName}" }
                                    ?: "Smart Auto ready",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (connected != null) formatDurationHms(durationSec) else "00:00:00",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = vyroxColors.cyanAccent
                        )
                    }
                }

                // Clean Consumer Connection Overview (No raw IPs, ports, hostnames, or provider details)
                VyroxGlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Connection Overview",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    DetailKeyValueRow(
                        label = "Location",
                        value = activeServer?.let { "${countryFlagEmoji(it.countryCode)} ${it.countryName}" } ?: "--"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))

                    DetailKeyValueRow(
                        label = "Server",
                        value = activeServer?.publicDisplayName ?: "--"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))

                    DetailKeyValueRow(
                        label = "Security",
                        value = if (connected != null) "256-bit Encrypted" else "Encrypted"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))

                    DetailKeyValueRow(
                        label = "Selection Mode",
                        value = if (isSmartAuto) "Smart Auto" else "Manual"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))

                    DetailKeyValueRow(
                        label = "Latency",
                        value = activeServer?.effectivePingMs?.let { "$it ms" } ?: "-- ms"
                    )
                }

                // Live Session Traffic
                VyroxGlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Session Traffic",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DetailKeyValueRow(
                        label = "Download Rate",
                        value = if (connected != null) formatSpeedMbps(connected.downloadBytesPerSec) else "--"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DetailKeyValueRow(
                        label = "Upload Rate",
                        value = if (connected != null) formatSpeedMbps(connected.uploadBytesPerSec) else "--"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DetailKeyValueRow(
                        label = "Total Session Data",
                        value = if (connected != null) formatDataSize(connected.sessionTotalBytes) else "--"
                    )
                }

                // Actions
                if (connected != null) {
                    VyroxSecondaryButton(
                        text = "Switch to Another Location",
                        icon = Icons.Filled.SwapHoriz,
                        onClick = onSwitchServer,
                        modifier = Modifier.fillMaxWidth(),
                        testTagName = "details_switch_server_button"
                    )
                    VyroxDestructiveButton(
                        text = "Disconnect VPN",
                        icon = Icons.Filled.PowerSettingsNew,
                        onClick = onDisconnect,
                        modifier = Modifier.fillMaxWidth(),
                        testTagName = "details_disconnect_button"
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ConnectionErrorScreen(
    connectionState: ConnectionState,
    onRetry: () -> Unit,
    onSwitchSmartServer: () -> Unit,
    onChangeServer: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit
) {
    val failed = connectionState as? ConnectionState.Failed
    val title = failed?.category?.title ?: "Connection Interrupted"
    val description = failed?.detailMessage
        ?: "Could not establish a secure connection right now. Try switching to another location."

    VyroxAmbientBackground(
        glowColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(title = "Connection Issue", onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier.size(88.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Connection error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (failed?.server != null) {
                    VyroxGlassCard(
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DetailKeyValueRow(
                            label = "Selected Location",
                            value = "${countryFlagEmoji(failed.server.countryCode)} ${failed.server.publicDisplayName}"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                VyroxPrimaryButton(
                    text = "Try Another Location",
                    icon = Icons.Filled.SwapHoriz,
                    onClick = onSwitchSmartServer,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "error_switch_smart_button"
                )
                VyroxSecondaryButton(
                    text = "Retry Connection",
                    icon = Icons.Filled.Refresh,
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "error_retry_button"
                )
                VyroxSecondaryButton(
                    text = "Browse All Locations",
                    icon = Icons.Filled.Dns,
                    onClick = onChangeServer,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "error_choose_server_button"
                )
                VyroxSecondaryButton(
                    text = "Run Network Diagnostics",
                    icon = Icons.Filled.Build,
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "error_diagnostics_button"
                )
            }
        }
    }
}
