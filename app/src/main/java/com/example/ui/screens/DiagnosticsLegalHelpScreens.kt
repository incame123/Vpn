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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.DiagnosticItemResult
import com.example.domain.model.DiagnosticStatus
import com.example.domain.model.NetworkDiagnosticsState
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxPrimaryButton
import com.example.ui.components.VyroxSecondaryButton
import com.example.ui.components.VyroxTopBar
import com.example.ui.theme.LocalVyroxColors

@Composable
fun NetworkDiagnosticsScreen(
    diagnostics: NetworkDiagnosticsState,
    onRunTest: () -> Unit,
    onOpenHelp: () -> Unit,
    onBack: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(title = "Network Diagnostics", onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VyroxGlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Live Connection Checks",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Runs live internet, VPN readiness, DNS, and server reachability checks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    DiagnosticRow(
                        label = "Internet Connectivity",
                        icon = Icons.Filled.Wifi,
                        result = diagnostics.internetConnectivity
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DiagnosticRow(
                        label = "VPN Readiness",
                        icon = Icons.Filled.Shield,
                        result = diagnostics.vpnServiceStatus
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DiagnosticRow(
                        label = "Server Reachability",
                        icon = Icons.Filled.Dns,
                        result = diagnostics.serverReachability
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DiagnosticRow(
                        label = "Server Latency",
                        icon = Icons.Filled.Speed,
                        result = diagnostics.pingTest
                    )
                    HorizontalDivider(color = vyroxColors.subtleDivider, modifier = Modifier.padding(vertical = 10.dp))
                    DiagnosticRow(
                        label = "DNS Check",
                        icon = Icons.Filled.Language,
                        result = diagnostics.dnsStatus
                    )
                }

                VyroxPrimaryButton(
                    text = if (diagnostics.isRunning) "Running Diagnostics…" else "Run Diagnostics",
                    icon = Icons.Filled.PlayArrow,
                    enabled = !diagnostics.isRunning,
                    onClick = onRunTest,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "diagnostics_run_button"
                )

                VyroxSecondaryButton(
                    text = "Help & Troubleshooting",
                    icon = Icons.Filled.HelpOutline,
                    onClick = onOpenHelp,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "diagnostics_help_button"
                )
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    icon: ImageVector,
    result: DiagnosticItemResult
) {
    val vyroxColors = LocalVyroxColors.current
    val statusColor: Color = when (result.status) {
        DiagnosticStatus.PASSED -> vyroxColors.connectedGreen
        DiagnosticStatus.WARNING -> vyroxColors.warningAmber
        DiagnosticStatus.FAILED -> MaterialTheme.colorScheme.error
        DiagnosticStatus.CHECKING -> vyroxColors.cyanAccent
        DiagnosticStatus.NOT_TESTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(statusColor.copy(alpha = 0.14f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = result.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor
                )
            }
        }

        when (result.status) {
            DiagnosticStatus.CHECKING -> CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = vyroxColors.cyanAccent,
                modifier = Modifier.size(18.dp)
            )
            DiagnosticStatus.PASSED -> Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Passed",
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            DiagnosticStatus.WARNING -> Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Warning",
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            DiagnosticStatus.FAILED -> Icon(
                imageVector = Icons.Filled.Error,
                contentDescription = "Failed",
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            DiagnosticStatus.NOT_TESTED -> Unit
        }
    }
}

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    LegalTextScaffold(
        title = "Privacy Policy",
        onBack = onBack,
        sections = listOf(
            "1. No Accounts Required" to
                "VYROX VPN does not require registration, accounts, or paid subscriptions. We do not collect your name, email address, or maintain cloud user profiles.",
            "2. Local-Only App Data" to
                "Your preferences (theme, Smart Auto settings, preferred country) and local session history are stored strictly on your device. You can clear history and notifications at any time from Settings.",
            "3. Advertising (Unity Ads)" to
                "To keep VYROX VPN free, the app integrates Unity Ads to display banner, interstitial, and rewarded video advertisements. Unity Technologies may collect device identifiers, IP-derived region, and ad interaction diagnostics in accordance with the Unity Privacy Policy.",
            "4. Encrypted Connection Routing" to
                "When connected, VYROX VPN encrypts your device traffic through available network servers. Advertising SDKs operate separately from the VPN tunnel and never inspect encrypted VPN payloads."
        )
    )
}

@Composable
fun TermsOfServiceScreen(onBack: () -> Unit) {
    LegalTextScaffold(
        title = "Terms of Service",
        onBack = onBack,
        sections = listOf(
            "1. Free Ad-Supported Service" to
                "VYROX VPN is provided free of charge for everyday privacy and network protection, supported by Unity Ads banner, interstitial, and rewarded video placements.",
            "2. Lawful & Acceptable Use" to
                "You agree to comply with all applicable local and international laws while connected. Unauthorized network scanning, spam, malware distribution, or abusive traffic are strictly prohibited.",
            "3. Service Availability" to
                "Server locations and speeds may change over time depending on network demand. VYROX VPN provides Smart Auto selection and automatic failover on a best-effort basis."
        )
    )
}

@Composable
fun HelpSupportScreen(
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit
) {
    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(title = "Help & Support", onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FaqCard(
                    question = "How does Smart Auto choose a location?",
                    answer = "VYROX VPN measures response times across available locations and automatically selects the fastest responsive server, prioritizing your preferred country if set."
                )
                FaqCard(
                    question = "Why did a connection switch locations?",
                    answer = "If a server becomes busy or unreachable, Auto-Reconnect automatically switches you to another responsive location so your connection stays active."
                )
                FaqCard(
                    question = "How do I enable a system-level Kill Switch?",
                    answer = "Go to Settings → Connection → Kill Switch Shortcut, then tap 'Open Android Always-On VPN Settings' and enable 'Always-on VPN' and 'Block connections without VPN' for VYROX VPN."
                )
                FaqCard(
                    question = "Why do speeds vary between locations?",
                    answer = "Speeds depend on server distance and current network load. Tap Refresh on the Servers tab or pick a lower-ping location for faster performance."
                )

                VyroxPrimaryButton(
                    text = "Run Network Diagnostics",
                    icon = Icons.Filled.Build,
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "help_diagnostics_button"
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun LegalTextScaffold(
    title: String,
    onBack: () -> Unit,
    sections: List<Pair<String, String>>
) {
    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            VyroxTopBar(title = title, onBack = onBack)

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                sections.forEach { (heading, body) ->
                    VyroxGlassCard(
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = heading,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun FaqCard(
    question: String,
    answer: String
) {
    VyroxGlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = question,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = answer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
