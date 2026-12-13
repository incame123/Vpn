package com.example.ui.components

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ads.UnityAdsConfig
import com.example.ui.theme.LocalVyroxColors
import com.example.ui.theme.MonoSmallStyle
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize
import kotlinx.coroutines.delay

private enum class UnityBannerLoadState {
    LOADING,
    LOADED,
    FAILED
}

/**
 * Unity Ads Banner container docked cleanly at the bottom of the Home Screen
 * right above the floating navigation bar.
 *
 * - Uses placement `Banner_Android` with explicit 320x50dp pixel layout params so Compose
 *   never measures the WebView-backed BannerView at 0x0.
 * - Dispatches listener updates on the Main looper and retries automatically on transient
 *   Unity fill failures or network/VPN state recovery.
 */
@Composable
fun VyroxUnityBannerAd(
    activity: Activity?,
    isUnitySdkReady: Boolean,
    refreshKey: Int = 0,
    modifier: Modifier = Modifier
) {
    if (activity == null || !isUnitySdkReady) return

    val vyroxColors = LocalVyroxColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var loadState by remember { mutableStateOf(UnityBannerLoadState.LOADING) }
    var retryCount by remember { mutableIntStateOf(0) }
    var currentBanner by remember { mutableStateOf<BannerView?>(null) }

    // If VPN connection state settled and banner had previously failed, trigger a fresh load
    LaunchedEffect(refreshKey) {
        if (loadState == UnityBannerLoadState.FAILED && currentBanner != null) {
            delay(1_200L)
            retryCount = 0
            loadState = UnityBannerLoadState.LOADING
            runCatching { currentBanner?.load() }
        }
    }

    LaunchedEffect(loadState, retryCount) {
        if (loadState == UnityBannerLoadState.FAILED && retryCount < MAX_BANNER_RETRIES) {
            val backoffMs = ((retryCount + 1) * 4_000L).coerceAtMost(20_000L)
            delay(backoffMs)
            retryCount += 1
            loadState = UnityBannerLoadState.LOADING
            runCatching { currentBanner?.load() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                currentBanner?.destroy()
                currentBanner = null
            }
        }
    }

    val shouldCollapse = loadState == UnityBannerLoadState.FAILED && retryCount >= MAX_BANNER_RETRIES
    if (shouldCollapse) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = vyroxColors.glassSurface,
        border = BorderStroke(1.dp, vyroxColors.glassBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_unity_banner_container")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(vertical = 4.dp, horizontal = 4.dp)
        ) {
            if (loadState != UnityBannerLoadState.LOADED) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f))
                ) {
                    Text(
                        text = "Advertisement",
                        style = MonoSmallStyle.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                factory = { ctx ->
                    val density = ctx.resources.displayMetrics.density
                    val widthPx = (320f * density).toInt()
                    val heightPx = (50f * density).toInt()

                    val container = FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            heightPx
                        )
                    }
                    val banner = BannerView(
                        activity,
                        UnityAdsConfig.BANNER_AD_UNIT_ID,
                        UnityBannerSize(320, 50)
                    ).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            widthPx,
                            heightPx,
                            Gravity.CENTER
                        )
                        listener = object : BannerView.IListener {
                            override fun onBannerLoaded(bannerAdView: BannerView?) {
                                Log.i("VyroxUnityBanner", "Unity Banner loaded")
                                mainHandler.post {
                                    retryCount = 0
                                    loadState = UnityBannerLoadState.LOADED
                                }
                            }

                            override fun onBannerShown(bannerAdView: BannerView?) {
                                mainHandler.post {
                                    loadState = UnityBannerLoadState.LOADED
                                }
                            }

                            override fun onBannerClick(bannerAdView: BannerView?) = Unit

                            override fun onBannerFailedToLoad(
                                bannerAdView: BannerView?,
                                errorInfo: BannerErrorInfo?
                            ) {
                                Log.w(
                                    "VyroxUnityBanner",
                                    "Unity Banner failed: ${errorInfo?.errorCode} ${errorInfo?.errorMessage}"
                                )
                                mainHandler.post {
                                    loadState = UnityBannerLoadState.FAILED
                                }
                            }

                            override fun onBannerLeftApplication(bannerAdView: BannerView?) = Unit
                        }
                    }
                    container.addView(banner)
                    currentBanner = banner
                    runCatching { banner.load() }
                    container
                }
            )
        }
    }
}

private const val MAX_BANNER_RETRIES = 6
