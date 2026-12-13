package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.domain.model.AppSettings
import com.example.domain.model.ThemeMode
import com.example.domain.model.VpnProtocol
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxConfirmDialog
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxToggleRow
import com.example.ui.theme.LocalVyroxColors
import com.example.ui.theme.MonoSmallStyle

@Composable
fun SettingsScreen(
    settings: AppSettings,
    availableCountries: List<Pair<String, String>>,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAutoConnect: (Boolean) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetKillSwitch: (Boolean) -> Unit,
    onSetStartOnBoot: (Boolean) -> Unit,
    onSetConnectionNotifications: (Boolean) -> Unit,
    onSetDailyPushNotifications: (Boolean) -> Unit,
    onSendSampleNotification: () -> Unit,
    onSetSmartAuto: (Boolean) -> Unit,
    onSetAutoRefresh: (Boolean) -> Unit,
    onSetPreferredCountry: (String) -> Unit,
    onSetProtocol: (VpnProtocol) -> Unit,
    onSetHaptic: (Boolean) -> Unit,
    onSetSoundEffects: (Boolean) -> Unit,
    onSetDataWarning: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenHelp: () -> Unit
) {
    val context = LocalContext.current
    val vyroxColors = LocalVyroxColors.current

    var showCountryDialog by remember { mutableStateOf(false) }
    var showProtocolDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    val preferredCountryLabel = remember(settings.preferredCountryCode, availableCountries) {
        if (settings.preferredCountryCode.isBlank()) {
            "Any Country (Smart Auto)"
        } else {
            val match = availableCountries.firstOrNull {
                it.first.equals(settings.preferredCountryCode, ignoreCase = true)
            }
            if (match != null) {
                "${countryFlagEmoji(match.first)} ${match.second}"
            } else {
                settings.preferredCountryCode
            }
        }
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 116.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Customize connection, appearance, and app preferences",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 1. Appearance
                SettingsSectionHeader("APPEARANCE")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeModeChip(
                            label = "Dark",
                            icon = Icons.Filled.DarkMode,
                            selected = settings.themeMode == ThemeMode.DARK,
                            onClick = { onSetThemeMode(ThemeMode.DARK) },
                            testTagName = "theme_dark_button",
                            modifier = Modifier.weight(1f)
                        )
                        ThemeModeChip(
                            label = "Light",
                            icon = Icons.Filled.LightMode,
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = { onSetThemeMode(ThemeMode.LIGHT) },
                            testTagName = "theme_light_button",
                            modifier = Modifier.weight(1f)
                        )
                        ThemeModeChip(
                            label = "System",
                            icon = Icons.Filled.SettingsBrightness,
                            selected = settings.themeMode == ThemeMode.SYSTEM,
                            onClick = { onSetThemeMode(ThemeMode.SYSTEM) },
                            testTagName = "theme_system_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 2. Connection
                SettingsSectionHeader("CONNECTION")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VyroxToggleRow(
                        title = "Auto-Connect",
                        subtitle = "Automatically connect when launching VYROX VPN",
                        icon = Icons.Filled.PowerSettingsNew,
                        checked = settings.autoConnect,
                        onCheckedChange = onSetAutoConnect,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_auto_connect"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Auto-Reconnect & Failover",
                        subtitle = "Automatically switch to another server if a connection drops",
                        icon = Icons.Filled.Sync,
                        checked = settings.autoReconnect,
                        onCheckedChange = onSetAutoReconnect,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_auto_reconnect"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Kill Switch Shortcut",
                        subtitle = "Enforce block-without-VPN inside Android System VPN Settings",
                        icon = Icons.Filled.GppGood,
                        checked = settings.killSwitchEnabled,
                        onCheckedChange = onSetKillSwitch,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_kill_switch"
                    )
                    if (settings.killSwitchEnabled) {
                        SettingsActionRow(
                            title = "Open Android Always-On VPN Settings",
                            subtitle = "Enable 'Block connections without VPN' in Android OS",
                            icon = Icons.Filled.OpenInNew,
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            testTagName = "setting_open_android_vpn_settings"
                        )
                    }
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Start on Boot",
                        subtitle = "Reconnect automatically after device restart when permitted",
                        icon = Icons.Filled.Shield,
                        checked = settings.startOnBoot,
                        onCheckedChange = onSetStartOnBoot,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_start_on_boot"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Connection Notifications",
                        subtitle = "Show status updates and disconnect controls in the notification shade",
                        icon = Icons.Filled.Notifications,
                        checked = settings.connectionNotifications,
                        onCheckedChange = onSetConnectionNotifications,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_notifications"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Daily Tips & Reminders",
                        subtitle = "Morning greetings, inactivity check-ins, and app feature tips (1–2 per day)",
                        icon = Icons.Filled.AutoAwesome,
                        checked = settings.dailyPushNotifications,
                        onCheckedChange = onSetDailyPushNotifications,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_daily_push_notifications"
                    )
                    if (settings.dailyPushNotifications) {
                        HorizontalDivider(color = vyroxColors.subtleDivider)
                        SettingsActionRow(
                            title = "Send Sample Notification",
                            subtitle = "Preview a daily greeting or feature tip notification right now",
                            icon = Icons.Filled.Notifications,
                            onClick = onSendSampleNotification,
                            testTagName = "setting_send_sample_notification"
                        )
                    }
                }

                // 3. Server Discovery & Preferences
                SettingsSectionHeader("SERVER PREFERENCES")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VyroxToggleRow(
                        title = "Smart Auto Selection",
                        subtitle = "Automatically pick the fastest available location",
                        icon = Icons.Filled.AutoAwesome,
                        checked = settings.smartAutoEnabled,
                        onCheckedChange = onSetSmartAuto,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_smart_auto"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Auto-Refresh Server List",
                        subtitle = "Keep available locations updated automatically",
                        icon = Icons.Filled.Refresh,
                        checked = settings.autoRefreshServers,
                        onCheckedChange = onSetAutoRefresh,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_auto_refresh"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Preferred Country",
                        subtitle = preferredCountryLabel,
                        icon = Icons.Filled.Public,
                        onClick = { showCountryDialog = true },
                        testTagName = "setting_preferred_country"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Browse Locations",
                        subtitle = "View all available VPN locations",
                        icon = Icons.Filled.Tune,
                        onClick = onOpenServers,
                        testTagName = "setting_browse_servers"
                    )
                }

                // 4. Connection Security
                SettingsSectionHeader("CONNECTION MODE")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsActionRow(
                        title = "Encryption Mode",
                        subtitle = settings.selectedProtocol.displayName,
                        icon = Icons.Filled.VerifiedUser,
                        onClick = { showProtocolDialog = true },
                        testTagName = "setting_protocol"
                    )
                }

                // 5. Interface & Alerts
                SettingsSectionHeader("INTERFACE & ALERTS")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VyroxToggleRow(
                        title = "Haptic Feedback",
                        subtitle = "Subtle tactile response on connect and toggles",
                        icon = Icons.Filled.Vibration,
                        checked = settings.hapticFeedback,
                        onCheckedChange = onSetHaptic,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_haptic"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "Sound Effects",
                        subtitle = "Optional audio cue on connection state changes",
                        icon = Icons.Filled.VolumeUp,
                        checked = settings.soundEffects,
                        onCheckedChange = onSetSoundEffects,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_sound"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    VyroxToggleRow(
                        title = "High Data Usage Warning",
                        subtitle = "Notify when cellular VPN session usage grows high",
                        icon = Icons.Filled.Warning,
                        checked = settings.dataUsageWarning,
                        onCheckedChange = onSetDataWarning,
                        hapticEnabled = settings.hapticFeedback,
                        testTagName = "setting_data_warning"
                    )
                }

                // 6. Diagnostics & Local Data
                SettingsSectionHeader("DIAGNOSTICS & LOCAL DATA")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsActionRow(
                        title = "Network Diagnostics",
                        subtitle = "Check internet connectivity, VPN readiness, and server response",
                        icon = Icons.Filled.Build,
                        onClick = onOpenDiagnostics,
                        testTagName = "setting_diagnostics"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Clear Local Connection History",
                        subtitle = "Delete stored session records on this device",
                        icon = Icons.Filled.DeleteSweep,
                        onClick = { showClearHistoryDialog = true },
                        testTagName = "setting_clear_history"
                    )
                }

                // 7. Legal & Support
                SettingsSectionHeader("LEGAL & SUPPORT")
                VyroxGlassCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsActionRow(
                        title = "Privacy Policy",
                        subtitle = "No accounts required · Local preferences & Unity Ads",
                        icon = Icons.Filled.Policy,
                        onClick = onOpenPrivacyPolicy,
                        testTagName = "setting_privacy_policy"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Terms of Service",
                        subtitle = "Acceptable use and service guidelines",
                        icon = Icons.Filled.Description,
                        onClick = onOpenTerms,
                        testTagName = "setting_terms"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Help & Troubleshooting",
                        subtitle = "FAQs and connection recovery tips",
                        icon = Icons.Filled.HelpOutline,
                        onClick = onOpenHelp,
                        testTagName = "setting_help"
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider)
                    SettingsActionRow(
                        title = "Open-Source Licenses",
                        subtitle = "Third-party software license notices",
                        icon = Icons.Filled.Info,
                        onClick = { showLicensesDialog = true },
                        testTagName = "setting_licenses"
                    )
                }

                // 8. App Info
                VyroxGlassCard(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "VYROX VPN",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Free VPN · No accounts required · Supported by non-intrusive ads",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Preferred Country Picker Dialog (dynamically populated from live discovered countries)
    if (showCountryDialog) {
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = vyroxColors.glassSurfaceStrong,
            title = { Text("Preferred Country", style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    CountryChoiceRow(
                        label = "Any Country (Smart Auto)",
                        selected = settings.preferredCountryCode.isBlank(),
                        onClick = {
                            onSetPreferredCountry("")
                            showCountryDialog = false
                        }
                    )
                    availableCountries.forEach { (code, name) ->
                        CountryChoiceRow(
                            label = "${countryFlagEmoji(code)} $name",
                            selected = settings.preferredCountryCode.equals(code, ignoreCase = true),
                            onClick = {
                                onSetPreferredCountry(code)
                                showCountryDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCountryDialog = false }) { Text("Close") }
            }
        )
    }

    // Connection Mode Dialog
    if (showProtocolDialog) {
        AlertDialog(
            onDismissRequest = { showProtocolDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = vyroxColors.glassSurfaceStrong,
            title = { Text("Encryption Mode", style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VpnProtocol.entries.forEach { proto ->
                        val selected = settings.selectedProtocol == proto
                        Surface(
                            onClick = {
                                if (proto.isImplemented) {
                                    onSetProtocol(proto)
                                    showProtocolDialog = false
                                }
                            },
                            enabled = proto.isImplemented,
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else vyroxColors.glassSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) vyroxColors.cyanAccent else vyroxColors.glassBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = proto.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (proto.isImplemented) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    }
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = proto.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProtocolDialog = false }) { Text("Close") }
            }
        )
    }

    // Open-Source Licenses Dialog
    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = vyroxColors.glassSurfaceStrong,
            title = { Text("Open-Source Licenses", style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "VYROX VPN incorporates standard open-source Android, networking, and cryptography components licensed under Apache License 2.0 and compatible open-source licenses.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            }
        )
    }

    if (showClearHistoryDialog) {
        VyroxConfirmDialog(
            title = "Clear Connection History?",
            message = "This permanently removes all local session records from this device.",
            confirmText = "Clear All",
            onConfirm = {
                showClearHistoryDialog = false
                onClearHistory()
            },
            onDismiss = { showClearHistoryDialog = false }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MonoSmallStyle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ThemeModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    val vyroxColors = LocalVyroxColors.current
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else vyroxColors.glassSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) vyroxColors.cyanAccent else vyroxColors.glassBorder
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .testTag(testTagName)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTagName: String
) {
    val vyroxColors = LocalVyroxColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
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
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CountryChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Selected",
                tint = LocalVyroxColors.current.cyanAccent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
