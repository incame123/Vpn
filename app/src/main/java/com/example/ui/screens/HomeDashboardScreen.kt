package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionState
import com.example.domain.model.ServerDirectoryState
import com.example.domain.model.VpnServer
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxGlassIconButton
import com.example.ui.components.VyroxShieldLogo
import com.example.ui.components.VyroxUnityBannerAd
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalVyroxColors
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    activity: Activity?,
    connectionState: ConnectionState,
    settings: AppSettings,
    activeServer: VpnServer?,
    approvedServerCount: Int,
    directoryState: ServerDirectoryState,
    isUnityAdsReady: Boolean,
    onPowerClick: () -> Unit,
    onRefreshServers: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenErrorDetails: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    val haptic = LocalHapticFeedback.current

    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(connectionState) {
        if (connectionState is ConnectionState.Connected) {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - connectionState.connectedSinceEpochMs) / 1000L)
                    .coerceAtLeast(0L)
                delay(1_000L)
            }
        } else {
            elapsedSeconds = 0L
        }
    }

    val accentColor by animateColorAsState(
        targetValue = when (connectionState) {
            is ConnectionState.Connected -> vyroxColors.connectedGreen
            is ConnectionState.Connecting,
            is ConnectionState.Preparing,
            is ConnectionState.Reconnecting -> vyroxColors.warningAmber
            is ConnectionState.Failed -> MaterialTheme.colorScheme.error
            else -> vyroxColors.cyanAccent
        },
        animationSpec = tween(220),
        label = "home_accent"
    )

    val ambientGlow = when (connectionState) {
        is ConnectionState.Connected -> vyroxColors.connectedGreen.copy(alpha = if (vyroxColors.isDark) 0.14f else 0.10f)
        is ConnectionState.Failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
        else -> vyroxColors.ambientGlow
    }

    VyroxAmbientBackground(
        glowColor = ambientGlow,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VyroxShieldLogo(size = 36.dp)
                        Column {
                            Text(
                                text = "VYROX VPN",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = if (settings.smartAutoEnabled) "Smart Auto · Encrypted" else "Selected Location · Encrypted",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VyroxGlassIconButton(
                            icon = Icons.Filled.Notifications,
                            contentDescriptionText = "Notifications",
                            onClick = onOpenNotifications,
                            testTagName = "home_notifications_button"
                        )
                    }
                }

                // Status Pill Badge
                StatusPillBadge(connectionState = connectionState, accentColor = accentColor)

                // Hero Power Button Orb
                PowerOrbHero(
                    connectionState = connectionState,
                    accentColor = accentColor,
                    onClick = {
                        if (settings.hapticFeedback) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        onPowerClick()
                    }
                )

                // Status Headline & Subtitle
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val headline = when (connectionState) {
                        is ConnectionState.Connected -> "Protected"
                        is ConnectionState.Connecting -> "Connecting…"
                        is ConnectionState.Preparing -> "Preparing…"
                        is ConnectionState.Reconnecting -> "Switching Server…"
                        is ConnectionState.Disconnecting -> "Disconnecting…"
                        is ConnectionState.RequestingPermission -> "Permission Required"
                        is ConnectionState.Failed -> connectionState.category.title
                        is ConnectionState.Disconnected -> "Not Protected"
                    }
                    val subtitle = when (connectionState) {
                        is ConnectionState.Connected ->
                            "${connectionState.server.publicDisplayName} · ${formatDurationHms(elapsedSeconds)}"
                        is ConnectionState.Connecting -> {
                            val stage = connectionState.stageLabel
                            if (!stage.isNullOrBlank()) {
                                "${connectionState.server.publicDisplayName} · $stage"
                            } else {
                                "Connecting to ${connectionState.server.publicDisplayName}…"
                            }
                        }
                        is ConnectionState.Preparing -> connectionState.message
                        is ConnectionState.Reconnecting -> connectionState.reason
                        is ConnectionState.Failed -> connectionState.detailMessage
                        is ConnectionState.RequestingPermission ->
                            "Approve the system VPN permission prompt to turn on protection."
                        else -> when {
                            directoryState == ServerDirectoryState.LOADING ->
                                "Loading available locations…"
                            approvedServerCount > 0 ->
                                "Tap to connect ($approvedServerCount locations ready)"
                            else ->
                                "Tap Connect or Refresh to load locations"
                        }
                    }
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Error Banner CTA when in Failed state
                if (connectionState is ConnectionState.Failed) {
                    VyroxGlassCard(
                        cornerRadius = 18.dp,
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(14.dp),
                        onClick = onOpenErrorDetails,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_error_details_card")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = connectionState.category.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "Tap for troubleshooting options & failover controls",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "View error details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Active / Smart Auto Server Card
                VyroxGlassCard(
                    cornerRadius = 22.dp,
                    borderColor = if (connectionState is ConnectionState.Connected) {
                        vyroxColors.connectedGreen.copy(alpha = 0.45f)
                    } else {
                        vyroxColors.glassBorder
                    },
                    onClick = onOpenServers,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_server_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .border(1.dp, vyroxColors.glassBorder, RoundedCornerShape(14.dp))
                            ) {
                                if (directoryState == ServerDirectoryState.LOADING && activeServer == null) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = vyroxColors.cyanAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else if (activeServer != null) {
                                    Text(
                                        text = countryFlagEmoji(activeServer.countryCode),
                                        fontSize = 24.sp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (settings.smartAutoEnabled) Icons.Filled.AutoAwesome else Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = vyroxColors.cyanAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeServer?.countryName ?: if (settings.smartAutoEnabled) {
                                        "Smart Auto"
                                    } else {
                                        "Select Location"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val serverMeta = when {
                                    activeServer != null -> {
                                        val modePrefix = if (settings.smartAutoEnabled) "Smart Auto · " else ""
                                        val pingText = activeServer.effectivePingMs?.let { "${it} ms" } ?: "Ready"
                                        "$modePrefix${activeServer.publicDisplayName} · $pingText"
                                    }
                                    directoryState == ServerDirectoryState.LOADING ->
                                        "Loading available locations…"
                                    else ->
                                        "Tap to choose or refresh locations"
                                }
                                Text(
                                    text = serverMeta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Change",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Real Traffic Stats Grid (Strict honesty: real TrafficStats when connected, "--" when idle)
                val connected = connectionState as? ConnectionState.Connected
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricGlassTile(
                        label = "Download",
                        value = if (connected != null) formatSpeedMbps(connected.downloadBytesPerSec) else "--",
                        icon = Icons.Filled.ArrowDownward,
                        tint = vyroxColors.cyanAccent,
                        modifier = Modifier.weight(1f)
                    )
                    MetricGlassTile(
                        label = "Upload",
                        value = if (connected != null) formatSpeedMbps(connected.uploadBytesPerSec) else "--",
                        icon = Icons.Filled.ArrowUpward,
                        tint = vyroxColors.blueAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricGlassTile(
                        label = "Session Data",
                        value = if (connected != null) formatDataSize(connected.sessionTotalBytes) else "--",
                        icon = Icons.Filled.Shield,
                        tint = vyroxColors.connectedGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricGlassTile(
                        label = "Locations",
                        value = if (approvedServerCount > 0) "$approvedServerCount Online" else "0 Loaded",
                        icon = Icons.Filled.Dns,
                        tint = vyroxColors.cyanAccent,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quick Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickActionTile(
                        title = "Connection Details",
                        subtitle = "Status & session stats",
                        icon = Icons.Filled.Info,
                        onClick = onOpenDetails,
                        testTagName = "home_details_button",
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        title = "Refresh Servers",
                        subtitle = if (directoryState == ServerDirectoryState.REFRESHING) "Updating…" else "Update locations",
                        icon = Icons.Filled.Refresh,
                        onClick = onRefreshServers,
                        testTagName = "home_refresh_servers_button",
                        modifier = Modifier.weight(1f)
                    )
                }
                }

                // Dedicated Unity Banner Ad Dock pinned cleanly right above the Floating Bottom Nav
                val bannerRefreshKey = when (connectionState) {
                    is ConnectionState.Connected -> 1
                    is ConnectionState.Disconnected -> 2
                    else -> 0
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 88.dp)
                ) {
                    VyroxUnityBannerAd(
                        activity = activity,
                        isUnitySdkReady = isUnityAdsReady,
                        refreshKey = bannerRefreshKey,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPillBadge(
    connectionState: ConnectionState,
    accentColor: Color
) {
    val vyroxColors = LocalVyroxColors.current
    val label = when (connectionState) {
        is ConnectionState.Connected -> "PROTECTED"
        is ConnectionState.Connecting -> "CONNECTING"
        is ConnectionState.Preparing -> "PREPARING"
        is ConnectionState.Reconnecting -> "SWITCHING"
        is ConnectionState.Disconnecting -> "DISCONNECTING"
        is ConnectionState.RequestingPermission -> "PERMISSION REQUIRED"
        is ConnectionState.Failed -> "CONNECTION ISSUE"
        is ConnectionState.Disconnected -> "READY"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(vyroxColors.glassSurface)
            .border(1.dp, accentColor.copy(alpha = 0.4f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = label,
            style = MonoSmallStyle.copy(fontSize = 11.sp, letterSpacing = 1.sp),
            color = accentColor
        )
    }
}

@Composable
private fun PowerOrbHero(
    connectionState: ConnectionState,
    accentColor: Color,
    onClick: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    val isBusy = connectionState is ConnectionState.Connecting ||
        connectionState is ConnectionState.Preparing ||
        connectionState is ConnectionState.Reconnecting

    val pulseTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val actionDesc = if (connectionState is ConnectionState.Connected || isBusy) {
        "Disconnect VPN"
    } else {
        "Connect VPN"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(216.dp)
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = size.minDimension / 2f
            val outerRadius = baseRadius * (if (isBusy || connectionState is ConnectionState.Connected) pulseScale else 0.96f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                    radius = outerRadius
                ),
                radius = outerRadius
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.28f),
                radius = baseRadius * 0.88f,
                style = Stroke(width = 2.5f)
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.14f),
                radius = baseRadius * 0.78f,
                style = Stroke(width = 1.5f)
            )
        }

        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = vyroxColors.glassSurfaceStrong,
            border = BorderStroke(2.dp, accentColor.copy(alpha = 0.75f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .size(144.dp)
                .testTag("home_power_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(124.dp)
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PowerSettingsNew,
                        contentDescription = actionDesc,
                        tint = accentColor,
                        modifier = Modifier.size(46.dp)
                    )
                    Text(
                        text = when {
                            connectionState is ConnectionState.Connected -> "STOP"
                            isBusy -> "CANCEL"
                            else -> "CONNECT"
                        },
                        style = MonoSmallStyle.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricGlassTile(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    VyroxGlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    val vyroxColors = LocalVyroxColors.current
    VyroxGlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 68.dp)
            .testTag(testTagName)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = vyroxColors.cyanAccent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

fun formatDurationHms(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val h = safe / 3600L
    val m = (safe % 3600L) / 60L
    val s = safe % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

fun formatSpeedMbps(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0.0 Mbps"
    val mbps = (bytesPerSecond * 8.0) / 1_000_000.0
    return String.format(Locale.US, "%.1f Mbps", mbps)
}

fun formatDataSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(Locale.US, "%.0f KB", kb)
    }
}
