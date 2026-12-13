package com.example.ads

/**
 * Centralized Unity Ads configuration for VYROX VPN.
 *
 * Uses the project's real Unity Ads Android Game ID (6240399) and standard Android placements:
 * - Banner_Android
 * - Interstitial_Android
 * - Rewarded_Android
 *
 * Live mode (`TEST_MODE = false`) is active by default so real Unity Ads serve directly.
 */
object UnityAdsConfig {
    const val GAME_ID = "6240399"
    const val BANNER_AD_UNIT_ID = "Banner_Android"
    const val INTERSTITIAL_AD_UNIT_ID = "Interstitial_Android"
    const val REWARDED_AD_UNIT_ID = "Rewarded_Android"
    const val TEST_MODE = false
}

enum class UnityAdShowOutcome {
    COMPLETED,
    SKIPPED,
    UNAVAILABLE
}

/**
 * Pure, unit-testable flow decision helper for the post-connect Interstitial
 * and disconnect Rewarded ad rules:
 *
 * 1. Post-Connect Interstitial:
 *    - When completed or unavailable (no fill), VPN stays connected.
 *    - When the user skips/exits early (`SKIPPED`), VPN automatically turns off.
 *
 * 2. Disconnect Rewarded Ad:
 *    - When completed or unavailable (no fill), VPN stays disconnected.
 *    - When the user skips/exits early (`SKIPPED`), VPN automatically reconnects.
 */
object UnityAdFlowPolicy {

    const val INTERSTITIAL_MIN_WATCH_MS = 4_500L

    /**
     * Classifies a Unity Ads completion callback into our domain outcome:
     * - Rewarded ads strictly require SDK `COMPLETED`.
     * - Interstitial ads allow Unity's standard close (`X`) button after 4.5s without falsely
     *   disconnecting the VPN, while immediate early dismissal still counts as `SKIPPED`.
     */
    fun classifyShowCompletion(
        isRewarded: Boolean,
        sdkCompleted: Boolean,
        watchedMs: Long
    ): UnityAdShowOutcome {
        return if (isRewarded) {
            if (sdkCompleted) UnityAdShowOutcome.COMPLETED else UnityAdShowOutcome.SKIPPED
        } else {
            if (sdkCompleted || watchedMs >= INTERSTITIAL_MIN_WATCH_MS) {
                UnityAdShowOutcome.COMPLETED
            } else {
                UnityAdShowOutcome.SKIPPED
            }
        }
    }

    fun shouldDisconnectAfterConnectInterstitial(outcome: UnityAdShowOutcome): Boolean {
        return outcome == UnityAdShowOutcome.SKIPPED
    }

    fun shouldReconnectAfterDisconnectRewarded(outcome: UnityAdShowOutcome): Boolean {
        return outcome == UnityAdShowOutcome.SKIPPED
    }
}
