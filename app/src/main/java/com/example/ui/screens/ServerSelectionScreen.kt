package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppSettings
import com.example.domain.model.ServerDirectoryState
import com.example.domain.model.VpnServer
import com.example.domain.smart.SmartAutoSelector
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxGlassIconButton
import com.example.ui.components.VyroxPrimaryButton
import com.example.ui.theme.LocalVyroxColors
import com.example.ui.theme.MonoSmallStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Automatic VPN Gate Server Selection Screen.
 * Displays live discovered countries & OpenVPN relays with Smart Auto ranking and manual refresh.
 * Never prompts normal users for manual IP addresses, ports, or .ovpn keys.
 */
@Composable
fun ServerSelectionScreen(
    servers: List<VpnServer>,
    settings: AppSettings,
    directoryState: ServerDirectoryState,
    directoryNotice: String?,
    onRefresh: () -> Unit,
    onSelectSmartAuto: () -> Unit,
    onSelectServer: (VpnServer) -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCountryFilter by rememberSaveable { mutableStateOf("ALL") }

    val rankedServers = remember(servers) {
        SmartAutoSelector.rankCandidates(
            servers = servers,
            preferredCountryCode = ""
        )
    }

    val countryChips = remember(rankedServers) {
        val grouped = rankedServers.groupBy { it.countryCode }
        grouped.entries
            .sortedBy { entry ->
                entry.value.minOfOrNull { it.effectivePingMs ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
            }
            .map { (code, list) ->
                Triple(code, list.first().countryName, list.size)
            }
    }

    val filteredServers = remember(rankedServers, searchQuery, selectedCountryFilter) {
        val q = searchQuery.trim().lowercase()
        rankedServers.filter { srv ->
            val countryMatch = selectedCountryFilter == "ALL" ||
                srv.countryCode.equals(selectedCountryFilter, ignoreCase = true)
            val queryMatch = q.isEmpty() ||
                srv.publicDisplayName.lowercase().contains(q) ||
                srv.countryName.lowercase().contains(q) ||
                srv.countryCode.lowercase().contains(q)
            countryMatch && queryMatch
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
            ) {
                // Header with live refresh button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VPN Servers",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val subtitle = when (directoryState) {
                            ServerDirectoryState.LOADING -> "Loading available locations…"
                            ServerDirectoryState.REFRESHING -> "Measuring response times…"
                            else -> {
                                val updatedStr = if (settings.lastDirectoryRefreshEpochMs > 0L) {
                                    " · Updated ${formatTimestampShort(settings.lastDirectoryRefreshEpochMs)}"
                                } else ""
                                "${rankedServers.size} locations · Sorted by lowest ping$updatedStr"
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (directoryState == ServerDirectoryState.LOADING || directoryState == ServerDirectoryState.REFRESHING) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(48.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                color = vyroxColors.cyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        VyroxGlassIconButton(
                            icon = Icons.Filled.Refresh,
                            contentDescriptionText = "Refresh server list",
                            onClick = onRefresh,
                            tint = vyroxColors.cyanAccent,
                            testTagName = "servers_refresh_button"
                        )
                    }
                }

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Search country or location…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = vyroxColors.glassSurface,
                        unfocusedContainerColor = vyroxColors.glassSurface,
                        focusedBorderColor = vyroxColors.cyanAccent,
                        unfocusedBorderColor = vyroxColors.glassBorder,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .testTag("servers_search_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Country Filter Chips
                if (countryChips.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            CountryFilterChip(
                                label = "All (${rankedServers.size})",
                                selected = selectedCountryFilter == "ALL",
                                onClick = { selectedCountryFilter = "ALL" }
                            )
                        }
                        items(countryChips, key = { it.first }) { (code, name, count) ->
                            CountryFilterChip(
                                label = "${countryFlagEmoji(code)} $name ($count)",
                                selected = selectedCountryFilter == code,
                                onClick = { selectedCountryFilter = code }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Directory Notice Banner (only when needed, e.g., rate limit / offline / refresh confirmation)
                if (!directoryNotice.isNullOrBlank()) {
                    VyroxGlassCard(
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 10.dp)
                    ) {
                        Text(
                            text = directoryNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Main Scrollable Server List
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 2.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Smart Auto Recommended Card
                    item(key = "smart_auto_card") {
                        val isSmartSelected = settings.smartAutoEnabled
                        val bestCandidate = rankedServers.firstOrNull()
                        VyroxGlassCard(
                            cornerRadius = 20.dp,
                            borderColor = if (isSmartSelected) vyroxColors.cyanAccent else vyroxColors.glassBorder,
                            onClick = onSelectSmartAuto,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("server_smart_auto_card")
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
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = vyroxColors.cyanAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Smart Auto (Recommended)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (bestCandidate != null) {
                                                val pingText = bestCandidate.effectivePingMs?.let { "$it ms" } ?: "Fastest"
                                                "Recommended: ${countryFlagEmoji(bestCandidate.countryCode)} ${bestCandidate.countryName} · $pingText"
                                            } else {
                                                "Automatically connects to the fastest available location"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (isSmartSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = vyroxColors.cyanAccent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Loading / Empty / Unavailable State
                    if (filteredServers.isEmpty()) {
                        item(key = "empty_state") {
                            VyroxGlassCard(
                                cornerRadius = 22.dp,
                                contentPadding = PaddingValues(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (directoryState == ServerDirectoryState.LOADING) {
                                        CircularProgressIndicator(color = vyroxColors.cyanAccent)
                                        Text(
                                            text = "Loading Locations…",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Finding fast, responsive VPN locations for your network.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (rankedServers.isEmpty()) Icons.Filled.CloudOff else Icons.Filled.Public,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text(
                                            text = if (rankedServers.isEmpty()) {
                                                "No Locations Loaded"
                                            } else {
                                                "No Matching Locations"
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (rankedServers.isEmpty()) {
                                                "Check your internet connection and tap Refresh to load available locations."
                                            } else {
                                                "Try clearing your search query or switching the country filter."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (rankedServers.isEmpty()) {
                                            VyroxPrimaryButton(
                                                text = "Refresh Server List",
                                                icon = Icons.Filled.Refresh,
                                                onClick = onRefresh,
                                                testTagName = "servers_empty_refresh_button"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "relays_header") {
                            Text(
                                text = "FASTEST LOCATIONS (${filteredServers.size})",
                                style = MonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                            )
                        }

                        items(filteredServers, key = { it.id }) { server ->
                            val isSelected = !settings.smartAutoEnabled && settings.selectedServerId == server.id
                            val isFastest = rankedServers.firstOrNull()?.id == server.id
                            ServerRelayRowCard(
                                server = server,
                                isSelected = isSelected,
                                isFastest = isFastest,
                                onSelect = { onSelectServer(server) }
                            )
                        }

                        item(key = "locations_footer") {
                            Text(
                                text = "Locations are ranked automatically by lowest response time. Slow or unavailable servers are filtered out.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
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
        modifier = Modifier.defaultMinSize(minHeight = 40.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ServerRelayRowCard(
    server: VpnServer,
    isSelected: Boolean,
    isFastest: Boolean,
    onSelect: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    val ping = server.effectivePingMs
    val pingColor = when {
        ping == null -> MaterialTheme.colorScheme.onSurfaceVariant
        ping < 80 -> vyroxColors.connectedGreen
        ping < 180 -> vyroxColors.warningAmber
        else -> MaterialTheme.colorScheme.error
    }

    VyroxGlassCard(
        cornerRadius = 18.dp,
        borderColor = if (isSelected) vyroxColors.cyanAccent else vyroxColors.glassBorder,
        contentPadding = PaddingValues(14.dp),
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("server_row_${server.id}")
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
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, vyroxColors.glassBorder, CircleShape)
                ) {
                    Text(
                        text = countryFlagEmoji(server.countryCode),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = server.publicDisplayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isFastest) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = vyroxColors.connectedGreen.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "FASTEST",
                                    style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                                    color = vyroxColors.connectedGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    val tierLabel = if ((server.reportedSpeedBps ?: 0L) >= 50_000_000L) {
                        "High Speed"
                    } else {
                        "Standard"
                    }
                    Text(
                        text = "$tierLabel · Encrypted",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                        tint = pingColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (ping != null) "$ping ms" else "-- ms",
                        style = MonoSmallStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = pingColor
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected relay",
                        tint = vyroxColors.cyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

fun countryFlagEmoji(countryCode: String): String {
    val clean = countryCode.trim().uppercase()
    if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return "🌐"
    val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

fun formatTimestampShort(epochMs: Long): String {
    if (epochMs <= 0L) return "--"
    val formatter = SimpleDateFormat("HH:mm", Locale.US)
    return formatter.format(Date(epochMs))
}
