package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private enum class PlacementLoadState {
    IDLE,
    LOADING,
    LOADED,
    FAILED
}

/**
 * Centralized Unity Ads SDK manager for VYROX VPN (Game ID: 6240399).
 *
 * Manages:
 * - Early main-thread initialization (`UnityAds.initialize`) with retry & network recovery.
 * - Single-flight preloading of `Interstitial_Android` and `Rewarded_Android` (no duplicate loads).
 * - Displaying post-connect Interstitial and disconnect Rewarded ads with accurate
 *   COMPLETED / SKIPPED / UNAVAILABLE classification.
 */
class VyroxUnityAdManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val initInProgress = AtomicBoolean(false)
    private var initRetryCount = 0
    private var interstitialRetryCount = 0
    private var rewardedRetryCount = 0

    private val interstitialState = MutableStateFlow(PlacementLoadState.IDLE)
    private val rewardedState = MutableStateFlow(PlacementLoadState.IDLE)

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _isFullScreenAdShowing = MutableStateFlow(false)
    val isFullScreenAdShowing: StateFlow<Boolean> = _isFullScreenAdShowing.asStateFlow()

    fun initialize(resetRetries: Boolean = false) {
        scope.launch {
            if (resetRetries) {
                initRetryCount = 0
            }
            if (UnityAds.isInitialized) {
                _isInitialized.value = true
                preloadInterstitial()
                preloadRewarded()
                return@launch
            }
            if (!UnityAds.isSupported) {
                Log.w(TAG, "UnityAds is not supported on this device")
                return@launch
            }
            if (!initInProgress.compareAndSet(false, true)) return@launch

            runCatching {
                UnityAds.initialize(
                    appContext,
                    UnityAdsConfig.GAME_ID,
                    UnityAdsConfig.TEST_MODE,
                    object : IUnityAdsInitializationListener {
                        override fun onInitializationComplete() {
                            initInProgress.set(false)
                            initRetryCount = 0
                            scope.launch {
                                Log.i(
                                    TAG,
                                    "UnityAds initialized (gameId=${UnityAdsConfig.GAME_ID}, testMode=${UnityAdsConfig.TEST_MODE})"
                                )
                                _isInitialized.value = true
                                preloadInterstitial(forceReload = true)
                                preloadRewarded(forceReload = true)
                            }
                        }

                        override fun onInitializationFailed(
                            error: UnityAds.UnityAdsInitializationError?,
                            message: String?
                        ) {
                            initInProgress.set(false)
                            Log.w(TAG, "UnityAds init failed ($error): $message")
                            scheduleInitRetry()
                        }
                    }
                )
            }.onFailure { err ->
                initInProgress.set(false)
                Log.w(TAG, "UnityAds initialize threw safely", err)
                scheduleInitRetry()
            }
        }
    }

    /**
     * Called when device internet connectivity recovers so Unity Ads SDK and placements
     * resume loading automatically after offline periods or network switches.
     */
    fun onNetworkAvailable() {
        scope.launch {
            initRetryCount = 0
            interstitialRetryCount = 0
            rewardedRetryCount = 0
            if (!_isInitialized.value) {
                initialize(resetRetries = true)
            } else {
                if (interstitialState.value == PlacementLoadState.FAILED ||
                    interstitialState.value == PlacementLoadState.IDLE
                ) {
                    interstitialState.value = PlacementLoadState.IDLE
                    preloadInterstitial(forceReload = true)
                }
                if (rewardedState.value == PlacementLoadState.FAILED ||
                    rewardedState.value == PlacementLoadState.IDLE
                ) {
                    rewardedState.value = PlacementLoadState.IDLE
                    preloadRewarded(forceReload = true)
                }
            }
        }
    }

    private fun scheduleInitRetry() {
        if (initRetryCount >= MAX_RETRIES) return
        val attempt = ++initRetryCount
        scope.launch {
            delay(attempt * 3_500L)
            initialize()
        }
    }

    fun preloadInterstitial(forceReload: Boolean = false) {
        scope.launch {
            if (!_isInitialized.value) return@launch
            val current = interstitialState.value
            if (current == PlacementLoadState.LOADED || current == PlacementLoadState.LOADING) return@launch
            if (!forceReload && current == PlacementLoadState.FAILED && interstitialRetryCount >= MAX_RETRIES) {
                return@launch
            }

            interstitialState.value = PlacementLoadState.LOADING
            runCatching {
                UnityAds.load(
                    UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String) {
                            scope.launch {
                                interstitialRetryCount = 0
                                interstitialState.value = PlacementLoadState.LOADED
                                Log.i(TAG, "Unity Interstitial preloaded: $placementId")
                            }
                        }

                        override fun onUnityAdsFailedToLoad(
                            placementId: String,
                            error: UnityAds.UnityAdsLoadError,
                            message: String
                        ) {
                            scope.launch {
                                interstitialState.value = PlacementLoadState.FAILED
                                Log.w(TAG, "Unity Interstitial load failed ($error): $message")
                                scheduleInterstitialRetry()
                            }
                        }
                    }
                )
            }.onFailure {
                interstitialState.value = PlacementLoadState.FAILED
            }
        }
    }

    private fun scheduleInterstitialRetry() {
        if (interstitialRetryCount >= MAX_RETRIES) return
        val attempt = ++interstitialRetryCount
        scope.launch {
            delay(attempt * 5_000L)
            if (interstitialState.value == PlacementLoadState.FAILED) {
                interstitialState.value = PlacementLoadState.IDLE
                preloadInterstitial()
            }
        }
    }

    fun preloadRewarded(forceReload: Boolean = false) {
        scope.launch {
            if (!_isInitialized.value) return@launch
            val current = rewardedState.value
            if (current == PlacementLoadState.LOADED || current == PlacementLoadState.LOADING) return@launch
            if (!forceReload && current == PlacementLoadState.FAILED && rewardedRetryCount >= MAX_RETRIES) {
                return@launch
            }

            rewardedState.value = PlacementLoadState.LOADING
            runCatching {
                UnityAds.load(
                    UnityAdsConfig.REWARDED_AD_UNIT_ID,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String) {
                            scope.launch {
                                rewardedRetryCount = 0
                                rewardedState.value = PlacementLoadState.LOADED
                                Log.i(TAG, "Unity Rewarded preloaded: $placementId")
                            }
                        }

                        override fun onUnityAdsFailedToLoad(
                            placementId: String,
                            error: UnityAds.UnityAdsLoadError,
                            message: String
                        ) {
                            scope.launch {
                                rewardedState.value = PlacementLoadState.FAILED
                                Log.w(TAG, "Unity Rewarded load failed ($error): $message")
                                scheduleRewardedRetry()
                            }
                        }
                    }
                )
            }.onFailure {
                rewardedState.value = PlacementLoadState.FAILED
            }
        }
    }

    private fun scheduleRewardedRetry() {
        if (rewardedRetryCount >= MAX_RETRIES) return
        val attempt = ++rewardedRetryCount
        scope.launch {
            delay(attempt * 5_000L)
            if (rewardedState.value == PlacementLoadState.FAILED) {
                rewardedState.value = PlacementLoadState.IDLE
                preloadRewarded()
            }
        }
    }

    /**
     * Shows `Interstitial_Android` right after VPN connects.
     */
    fun showPostConnectInterstitial(
        activity: Activity?,
        onResult: (UnityAdShowOutcome) -> Unit
    ) {
        showPlacement(
            activity = activity,
            placementId = UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID,
            onResult = onResult
        )
    }

    /**
     * Shows `Rewarded_Android` right after in-app VPN disconnect.
     */
    fun showDisconnectRewardedAd(
        activity: Activity?,
        onResult: (UnityAdShowOutcome) -> Unit
    ) {
        showPlacement(
            activity = activity,
            placementId = UnityAdsConfig.REWARDED_AD_UNIT_ID,
            onResult = onResult
        )
    }

    private fun showPlacement(
        activity: Activity?,
        placementId: String,
        onResult: (UnityAdShowOutcome) -> Unit
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onResult(UnityAdShowOutcome.UNAVAILABLE)
            return
        }
        if (_isFullScreenAdShowing.value) {
            onResult(UnityAdShowOutcome.UNAVAILABLE)
            return
        }

        scope.launch {
            if (!_isInitialized.value) {
                initialize(resetRetries = true)
                val ready = withTimeoutOrNull(INIT_WAIT_TIMEOUT_MS) {
                    _isInitialized.first { it }
                } ?: false
                if (!ready) {
                    onResult(UnityAdShowOutcome.UNAVAILABLE)
                    return@launch
                }
            }

            if (activity.isFinishing || activity.isDestroyed || _isFullScreenAdShowing.value) {
                onResult(UnityAdShowOutcome.UNAVAILABLE)
                return@launch
            }

            val flow = stateFlowFor(placementId)
            if (flow.value == PlacementLoadState.LOADED) {
                showLoadedPlacement(activity, placementId, onResult)
                return@launch
            }

            // Trigger or reuse existing single-flight load and wait briefly
            triggerPreload(placementId, forceReload = true)
            val result = withTimeoutOrNull(ON_DEMAND_WAIT_TIMEOUT_MS) {
                flow.first { it == PlacementLoadState.LOADED || it == PlacementLoadState.FAILED }
            }
            if (result == PlacementLoadState.LOADED &&
                !activity.isFinishing &&
                !activity.isDestroyed &&
                !_isFullScreenAdShowing.value
            ) {
                showLoadedPlacement(activity, placementId, onResult)
            } else {
                onResult(UnityAdShowOutcome.UNAVAILABLE)
            }
        }
    }

    private fun stateFlowFor(placementId: String): MutableStateFlow<PlacementLoadState> {
        return when (placementId) {
            UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID -> interstitialState
            else -> rewardedState
        }
    }

    private fun triggerPreload(placementId: String, forceReload: Boolean) {
        when (placementId) {
            UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID -> {
                if (forceReload && interstitialState.value == PlacementLoadState.FAILED) {
                    interstitialState.value = PlacementLoadState.IDLE
                }
                preloadInterstitial(forceReload = forceReload)
            }
            UnityAdsConfig.REWARDED_AD_UNIT_ID -> {
                if (forceReload && rewardedState.value == PlacementLoadState.FAILED) {
                    rewardedState.value = PlacementLoadState.IDLE
                }
                preloadRewarded(forceReload = forceReload)
            }
        }
    }

    private fun markConsumedAndPreload(placementId: String) {
        when (placementId) {
            UnityAdsConfig.INTERSTITIAL_AD_UNIT_ID -> {
                interstitialRetryCount = 0
                interstitialState.value = PlacementLoadState.IDLE
                preloadInterstitial(forceReload = true)
            }
            UnityAdsConfig.REWARDED_AD_UNIT_ID -> {
                rewardedRetryCount = 0
                rewardedState.value = PlacementLoadState.IDLE
                preloadRewarded(forceReload = true)
            }
        }
    }

    private fun showLoadedPlacement(
        activity: Activity,
        placementId: String,
        onResult: (UnityAdShowOutcome) -> Unit
    ) {
        _isFullScreenAdShowing.value = true
        val resolved = AtomicBoolean(false)
        val showStartedAtMs = AtomicLong(SystemClock.elapsedRealtime())
        val isRewarded = placementId == UnityAdsConfig.REWARDED_AD_UNIT_ID

        fun finish(outcome: UnityAdShowOutcome) {
            if (resolved.compareAndSet(false, true)) {
                scope.launch {
                    _isFullScreenAdShowing.value = false
                    markConsumedAndPreload(placementId)
                    onResult(outcome)
                }
            }
        }

        val listener = object : IUnityAdsShowListener {
            override fun onUnityAdsShowFailure(
                id: String,
                error: UnityAds.UnityAdsShowError,
                message: String
            ) {
                Log.w(TAG, "UnityAds show failure ($id / $error): $message")
                finish(UnityAdShowOutcome.UNAVAILABLE)
            }

            override fun onUnityAdsShowStart(id: String) {
                showStartedAtMs.set(SystemClock.elapsedRealtime())
                Log.i(TAG, "UnityAds show start: $id")
            }

            override fun onUnityAdsShowClick(id: String) {
                Log.d(TAG, "UnityAds click: $id")
            }

            override fun onUnityAdsShowComplete(
                id: String,
                state: UnityAds.UnityAdsShowCompletionState
            ) {
                val watchedMs = (SystemClock.elapsedRealtime() - showStartedAtMs.get()).coerceAtLeast(0L)
                Log.i(TAG, "UnityAds show complete ($id): $state (watchedMs=$watchedMs)")
                val outcome = UnityAdFlowPolicy.classifyShowCompletion(
                    isRewarded = isRewarded,
                    sdkCompleted = state == UnityAds.UnityAdsShowCompletionState.COMPLETED,
                    watchedMs = watchedMs
                )
                finish(outcome)
            }
        }

        runCatching {
            UnityAds.show(activity, placementId, UnityAdsShowOptions(), listener)
        }.onFailure { err ->
            Log.w(TAG, "UnityAds.show threw safely", err)
            finish(UnityAdShowOutcome.UNAVAILABLE)
        }
    }

    fun release() {
        _isFullScreenAdShowing.value = false
        interstitialState.value = PlacementLoadState.IDLE
        rewardedState.value = PlacementLoadState.IDLE
    }

    companion object {
        private const val TAG = "VyroxUnityAdManager"
        private const val MAX_RETRIES = 5
        private const val INIT_WAIT_TIMEOUT_MS = 4_000L
        private const val ON_DEMAND_WAIT_TIMEOUT_MS = 6_000L
    }
}
