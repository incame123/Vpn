package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.components.VyroxAmbientBackground
import com.example.ui.components.VyroxGlassCard
import com.example.ui.components.VyroxPrimaryButton
import com.example.ui.components.VyroxShieldLogo
import com.example.ui.theme.LocalVyroxColors
import kotlinx.coroutines.delay

/**
 * Sleek cinematic Opening Animation entering directly into the Home Dashboard.
 * No multi-page instruction slides or extra setup screens in between.
 */
@Composable
fun SplashScreen(
    onFinished: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "vyrox_opening")

    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_angle"
    )
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_glow"
    )

    val entranceProgress = androidx.compose.runtime.remember {
        androidx.compose.animation.core.Animatable(0f)
    }
    val barProgress = androidx.compose.runtime.remember {
        androidx.compose.animation.core.Animatable(0f)
    }

    LaunchedEffect(Unit) {
        entranceProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 520, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
    }

    LaunchedEffect(Unit) {
        barProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1_250, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
        delay(120L)
        onFinished()
    }

    val scale = 0.84f + (0.16f * entranceProgress.value)
    val alpha = entranceProgress.value

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(26.dp),
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(168.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = size.minDimension / 2f
                        drawCircle(
                            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                colors = listOf(
                                    vyroxColors.cyanAccent.copy(alpha = 0.24f),
                                    vyroxColors.blueAccent.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                radius = radius * pulseGlow
                            ),
                            radius = radius * pulseGlow
                        )
                        drawCircle(
                            color = vyroxColors.cyanAccent.copy(alpha = 0.22f),
                            radius = radius * 0.78f,
                            style = Stroke(width = 2.5f)
                        )
                        drawArc(
                            color = vyroxColors.cyanAccent,
                            startAngle = orbitAngle,
                            sweepAngle = 78f,
                            useCenter = false,
                            topLeft = Offset(
                                (size.width - size.minDimension * 0.78f) / 2f,
                                (size.height - size.minDimension * 0.78f) / 2f
                            ),
                            size = Size(size.minDimension * 0.78f, size.minDimension * 0.78f),
                            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(vyroxColors.glassSurfaceStrong)
                            .border(1.2.dp, vyroxColors.cyanAccent.copy(alpha = 0.45f), RoundedCornerShape(26.dp))
                    ) {
                        VyroxShieldLogo(size = 54.dp)
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = buildAnnotatedString {
                            append("VYROX ")
                            withStyle(SpanStyle(color = vyroxColors.cyanAccent)) {
                                append("VPN")
                            }
                        },
                        style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Private Encrypted Connection",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(156.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.42f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(barProgress.value.coerceIn(0.06f, 1f))
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    listOf(vyroxColors.blueAccent, vyroxColors.cyanAccent)
                                )
                            )
                    )
                }
                Text(
                    text = "Securing network…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 3-Step Onboarding matching Stitch onboarding_1_protection, onboarding_2_smart_server, onboarding_3_one_tap.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val vyroxColors = LocalVyroxColors.current

    val titles = listOf(
        "Your Connection, Protected",
        "Smart Auto Server Selection",
        "One-Tap Private Tunnel"
    )
    val descriptions = listOf(
        "Encrypt your device traffic for free with zero subscriptions and no accounts required.",
        "Automatically finds fast global locations and picks the lowest-latency server for your network.",
        "Connect, switch locations, or disconnect in a single tap with automatic failover if a server gets busy."
    )
    val stepLabels = listOf("1 / 3", "2 / 3", "3 / 3")

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stepLabels[step],
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (step < 2) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onFinish)
                                .padding(horizontal = 12.dp)
                                .testTag("onboarding_skip_button")
                        ) {
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Visual Card + Copy
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(232.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(vyroxColors.glassSurface)
                            .border(1.dp, vyroxColors.glassBorder, RoundedCornerShape(24.dp))
                    ) {
                        when (step) {
                            0 -> OnboardingShieldArtwork(vyroxColors.cyanAccent, vyroxColors.blueAccent)
                            1 -> OnboardingNetworkArtwork(vyroxColors.cyanAccent, vyroxColors.blueAccent)
                            else -> OnboardingPowerArtwork(vyroxColors.cyanAccent, vyroxColors.blueAccent)
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Text(
                            text = titles[step],
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = descriptions[step],
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Indicators + Primary CTA
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(3) { idx ->
                            val isActive = idx == step
                            Box(
                                modifier = Modifier
                                    .width(if (isActive) 24.dp else 8.dp)
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                        }
                    }

                    VyroxPrimaryButton(
                        text = if (step < 2) "Continue" else "Get Started",
                        icon = if (step < 2) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.Check,
                        onClick = {
                            if (step < 2) step++ else onFinish()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTagName = "onboarding_next_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingShieldArtwork(cyan: Color, blue: Color) {
    val fill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    Canvas(modifier = Modifier.size(160.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(
            color = blue.copy(alpha = 0.30f),
            radius = size.minDimension * 0.40f,
            style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f)))
        )
        drawCircle(
            color = cyan.copy(alpha = 0.40f),
            radius = size.minDimension * 0.30f,
            style = Stroke(width = 3f)
        )
        val shield = Path().apply {
            moveTo(cx, cy - 46f)
            lineTo(cx - 36f, cy - 32f)
            lineTo(cx - 36f, cy - 6f)
            cubicTo(cx - 36f, cy + 18f, cx - 20f, cy + 38f, cx, cy + 46f)
            cubicTo(cx + 20f, cy + 38f, cx + 36f, cy + 18f, cx + 36f, cy - 6f)
            lineTo(cx + 36f, cy - 32f)
            close()
        }
        drawPath(shield, color = fill)
        drawPath(shield, color = cyan, style = Stroke(width = 5f, join = StrokeJoin.Round))
        val check = Path().apply {
            moveTo(cx - 12f, cy)
            lineTo(cx - 4f, cy + 10f)
            lineTo(cx + 15f, cy - 10f)
        }
        drawPath(check, color = cyan, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun OnboardingNetworkArtwork(cyan: Color, blue: Color) {
    val nodeFill = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = Modifier.size(160.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val nodes = listOf(
            Offset(size.width * 0.25f, size.height * 0.28f),
            Offset(size.width * 0.76f, size.height * 0.32f),
            Offset(size.width * 0.28f, size.height * 0.72f),
            Offset(size.width * 0.74f, size.height * 0.70f)
        )
        nodes.forEachIndexed { idx, node ->
            drawLine(
                color = if (idx == 1) cyan else blue.copy(alpha = 0.45f),
                start = center,
                end = node,
                strokeWidth = if (idx == 1) 4.5f else 3f
            )
            drawCircle(color = nodeFill, radius = if (idx == 1) 18f else 14f, center = node)
            drawCircle(
                color = if (idx == 1) cyan else blue,
                radius = if (idx == 1) 18f else 14f,
                center = node,
                style = Stroke(width = if (idx == 1) 4.5f else 3.5f)
            )
        }
        drawCircle(color = nodeFill, radius = 26f, center = center)
        drawCircle(color = cyan, radius = 26f, center = center, style = Stroke(width = 5f))
        drawCircle(color = cyan, radius = 8f, center = center)
    }
}

@Composable
private fun OnboardingPowerArtwork(cyan: Color, blue: Color) {
    val fill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    Canvas(modifier = Modifier.size(160.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(
            color = blue.copy(alpha = 0.30f),
            radius = size.minDimension * 0.36f,
            style = Stroke(width = 3f)
        )
        drawCircle(color = fill, radius = size.minDimension * 0.26f)
        drawCircle(
            color = cyan,
            radius = size.minDimension * 0.26f,
            style = Stroke(width = 5f)
        )
        drawLine(
            color = cyan,
            start = Offset(cx, cy - 22f),
            end = Offset(cx, cy - 2f),
            strokeWidth = 7f,
            cap = StrokeCap.Round
        )
        drawArc(
            color = cyan,
            startAngle = -50f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(cx - 22f, cy - 18f),
            size = Size(44f, 44f),
            style = Stroke(width = 7f, cap = StrokeCap.Round)
        )
    }
}

/**
 * Android VPN Permission Screen matching Stitch vpn_permission.html.
 * Explains Android VPN permission clearly in Bengali and triggers system dialog only on user tap.
 */
@Composable
fun VpnPermissionScreen(
    onRequestSystemConsent: () -> Unit,
    onContinueLater: () -> Unit
) {
    val vyroxColors = LocalVyroxColors.current

    VyroxAmbientBackground(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "System Setup",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, vyroxColors.glassBorder, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Permission Required",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(108.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(vyroxColors.glassSurface)
                            .border(1.dp, vyroxColors.glassBorder, RoundedCornerShape(24.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "Android VPN Security Permission",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.widthIn(max = 330.dp)
                    ) {
                        Text(
                            text = "Android VPN Permission Required",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "VYROX VPN needs Android system VPN permission to encrypt and route your device traffic securely.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    VyroxGlassCard(
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "What happens next",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Android will display an official connection request dialog. Tap OK to authorize VYROX VPN.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(
                            color = vyroxColors.subtleDivider,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "No VPN tunnel is created until you explicitly confirm in Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    VyroxPrimaryButton(
                        text = "Allow VPN Permission",
                        onClick = onRequestSystemConsent,
                        modifier = Modifier.fillMaxWidth(),
                        testTagName = "vpn_permission_continue_button"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onContinueLater)
                            .padding(horizontal = 16.dp)
                            .testTag("vpn_permission_later_button")
                    ) {
                        Text(
                            text = "Not Now (Go to Home)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
