package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.ConnectionHistoryRecord
import com.example.domain.model.HistoryOutcome
import com.example.domain.model.NotificationEventType
import com.example.domain.model.NotificationRecord
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxConfirmDialog
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxGlassIconButton
import com.example.ui.components.VyroxTopBar
import com.example.ui.theme.LocalVyroxColors
import com.example.ui.theme.MonoSmallStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ActivityHistoryScreen(
    history: List<ConnectionHistoryRecord>,
    onClearHistory: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    var showClearConfirm by remember { mutableStateOf(false) }

    val grouped = remember(history) {
        history.groupBy { formatDateGroupHeader(it.startedAtEpochMs) }
    }

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Connection Activity",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Stored locally on this device only",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (history.isNotEmpty()) {
                        VyroxGlassIconButton(
                            icon = Icons.Filled.DeleteSweep,
                            contentDescriptionText = "Clear history",
                            onClick = { showClearConfirm = true },
                            tint = MaterialTheme.colorScheme.error,
                            testTagName = "activity_clear_button"
                        )
                    }
                }

                if (history.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        VyroxGlassCard(
                            cornerRadius = 22.dp,
                            contentPadding = PaddingValues(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = null,
                                    tint = vyroxColors.cyanAccent,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "No Connection History Yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Your real VPN sessions, durations, and failover events will appear here after you connect.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 4.dp,
                            bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        grouped.forEach { (dateLabel, itemsInGroup) ->
                            item(key = "header_$dateLabel") {
                                Text(
                                    text = dateLabel.uppercase(Locale.US),
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                )
                            }
                            items(itemsInGroup, key = { it.id }) { record ->
                                ActivityHistoryCard(record)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        VyroxConfirmDialog(
            title = "Clear Connection History?",
            message = "This permanently removes all local session records from this device.",
            confirmText = "Clear All",
            onConfirm = {
                showClearConfirm = false
                onClearHistory()
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}

@Composable
private fun ActivityHistoryCard(record: ConnectionHistoryRecord) {
    val vyroxColors = LocalVyroxColors.current
    val (statusIcon, statusColor) = when (record.outcome) {
        HistoryOutcome.COMPLETED -> Icons.Filled.CheckCircle to vyroxColors.connectedGreen
        HistoryOutcome.TIMEOUT -> Icons.Filled.TimerOff to vyroxColors.warningAmber
        HistoryOutcome.CANCELLED -> Icons.Filled.PowerOff to MaterialTheme.colorScheme.onSurfaceVariant
        HistoryOutcome.FAILED -> Icons.Filled.Error to MaterialTheme.colorScheme.error
    }

    VyroxGlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.fillMaxWidth()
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
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = record.outcome.label,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sanitizeHistoryLabel(record.serverName, record.countryName),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${record.countryName} · Encrypted · ${formatTimestampShort(record.startedAtEpochMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (record.note.isNotBlank()) {
                        Text(
                            text = record.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = record.outcome.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (record.durationSeconds > 0L) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatDurationHms(record.durationSeconds),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationCenterScreen(
    notifications: List<NotificationRecord>,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    var showClearConfirm by remember { mutableStateOf(false) }

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(
                title = "Notifications",
                onBack = onBack,
                trailingContent = if (notifications.isNotEmpty()) {
                    {
                        VyroxGlassIconButton(
                            icon = Icons.Filled.DeleteSweep,
                            contentDescriptionText = "Clear notifications",
                            onClick = { showClearConfirm = true },
                            tint = MaterialTheme.colorScheme.error,
                            testTagName = "notifications_clear_button"
                        )
                    }
                } else null
            )

            if (notifications.isEmpty()) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 540.dp)
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VyroxGlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsNone,
                                contentDescription = null,
                                tint = vyroxColors.cyanAccent,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No Notifications Yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Server updates, connection activity, and automatic switch alerts appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .widthIn(max = 580.dp)
                        .fillMaxSize()
                ) {
                    items(notifications, key = { it.id }) { item ->
                        NotificationEventCard(item)
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        VyroxConfirmDialog(
            title = "Clear All Notifications?",
            message = "This deletes all local VPN event logs from the notification center.",
            confirmText = "Clear All",
            onConfirm = {
                showClearConfirm = false
                onClearAll()
            },
            onDismiss = { showClearConfirm = false }
        )
    }
}

@Composable
private fun NotificationEventCard(record: NotificationRecord) {
    val vyroxColors = LocalVyroxColors.current
    val pair: Pair<ImageVector, Color> = when (record.type) {
        NotificationEventType.CONNECTED -> Icons.Filled.CheckCircle to vyroxColors.connectedGreen
        NotificationEventType.DISCONNECTED -> Icons.Filled.PowerOff to MaterialTheme.colorScheme.onSurfaceVariant
        NotificationEventType.SERVER_SWITCH -> Icons.Filled.SwapHoriz to vyroxColors.warningAmber
        NotificationEventType.FAILED -> Icons.Filled.Error to MaterialTheme.colorScheme.error
        NotificationEventType.SERVER_LIST_UPDATED -> Icons.Filled.Refresh to vyroxColors.cyanAccent
        NotificationEventType.APP_NOTICE -> Icons.Filled.Info to vyroxColors.blueAccent
    }

    VyroxGlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(pair.second.copy(alpha = 0.14f))
            ) {
                Icon(
                    imageVector = pair.first,
                    contentDescription = null,
                    tint = pair.second,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatTimestampShort(record.timestampEpochMs),
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = sanitizeNotificationMessage(record.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun sanitizeHistoryLabel(rawName: String, countryName: String): String {
    val trimmed = rawName.trim()
    val looksInternal = trimmed.isBlank() ||
        trimmed.contains("vpn", ignoreCase = true) ||
        trimmed.contains("public-", ignoreCase = true) ||
        trimmed.contains("opengw", ignoreCase = true) ||
        trimmed.contains("riseup", ignoreCase = true) ||
        trimmed.contains("leap", ignoreCase = true) ||
        trimmed.matches(Regex(".*\\d+\\.\\d+\\.\\d+\\.\\d+.*"))
    return if (looksInternal) countryName.ifBlank { "Smart Auto" } else trimmed
}

private fun sanitizeNotificationMessage(message: String): String {
    return message
        .replace(Regex("\\bOpenVPN\\s*3?\\b", RegexOption.IGNORE_CASE), "Encrypted")
        .replace(Regex("\\bRiseup\\s*LEAP\\b", RegexOption.IGNORE_CASE), "VYROX")
        .replace(Regex("\\bVPN\\s*Gate\\b", RegexOption.IGNORE_CASE), "VYROX")
        .replace(Regex("\\b\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d+)?\\b"), "")
        .replace(Regex("\\s{2,}"), " ")
        .trim()
}

private fun formatDateGroupHeader(epochMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Today"
        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
        else -> SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(epochMs))
    }
}
