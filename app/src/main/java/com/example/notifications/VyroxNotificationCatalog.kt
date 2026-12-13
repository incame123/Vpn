package com.example.notifications

import com.example.data.local.PushDeliveryTracking
import java.util.Calendar

enum class PushSlot {
    MORNING,
    EVENING
}

enum class PushCategory {
    MORNING_GREETING,
    INACTIVITY_REMINDER,
    FEATURE_TIP
}

data class EngagementPushPayload(
    val title: String,
    val message: String,
    val category: PushCategory,
    val nextTipIndex: Int
)

/**
 * Pure, testable notification selection engine for VYROX VPN daily greetings,
 * 24-hour inactivity reminders, and app feature discovery tips.
 * Enforces a strict cap of at most 2 notifications per calendar day.
 */
object VyroxEngagementNotificationEngine {

    const val MAX_DAILY_NOTIFICATIONS = 2
    const val INACTIVITY_THRESHOLD_MS = 24L * 60L * 60L * 1000L // 24 hours
    const val MIN_COOLDOWN_BETWEEN_PUSHES_MS = 4L * 60L * 60L * 1000L // 4 hours

    val morningGreetings: List<Pair<String, String>> = listOf(
        "Good Morning from VYROX VPN" to
            "Start your day with one-tap encrypted protection on Wi-Fi and mobile data.",
        "Good Morning! Ready to Browse Safely?" to
            "Smart Auto finds the lowest-ping location for you in seconds.",
        "Rise & Protect Your Connection" to
            "Stay private while checking messages, news, and public Wi-Fi today.",
        "Good Morning! Fast Locations Ready" to
            "Open VYROX VPN and tap Connect for smooth, ad-free protection."
    )

    val inactivityReminders: List<Pair<String, String>> = listOf(
        "Stay Protected Today" to
            "You haven't connected in over a day. Tap to secure your internet in one click.",
        "Your Privacy Matters" to
            "Fast, low-ping locations are ready whenever you go online on Wi-Fi or cellular.",
        "Quick Security Check-In" to
            "Keep trackers and unsecured networks out—connect with Smart Auto anytime.",
        "We're Ready When You Are" to
            "Enjoy private, ad-free browsing with automatic lowest-ping server selection."
    )

    val featureTips: List<Pair<String, String>> = listOf(
        "Tip: Smart Auto Picks the Fastest Server" to
            "Turn on Smart Auto to automatically connect to the lowest-ping location available.",
        "Tip: Lowest-Ping Locations Always on Top" to
            "Open the Servers tab to browse countries sorted strictly from fastest to slowest ping.",
        "Tip: One-Tap Server Switching" to
            "Tap any country in Servers—VYROX automatically switches and reconnects on the Home screen.",
        "Tip: Auto-Reconnect Keeps You Covered" to
            "Enable Auto-Reconnect in Settings so VYROX smoothly switches servers if your network drops.",
        "Tip: Built-In Kill Switch Shortcut" to
            "Use Settings → Kill Switch to turn on Android Always-On VPN and block unprotected traffic.",
        "Tip: Run Live Network Diagnostics" to
            "Noticing slow Wi-Fi? Run Network Diagnostics in Settings to check connectivity and latency.",
        "Tip: Switch Between Dark & Light Modes" to
            "Personalize VYROX VPN with Dark, Light, or System glassmorphism themes in Settings.",
        "Tip: Track Your Session Activity" to
            "Check the Activity tab anytime to review your recent private sessions and durations."
    )

    fun dayKeyForEpoch(epochMs: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    /**
     * Selects the appropriate engagement notification for the given slot, or returns null
     * if push reminders are disabled, daily cap (2/day) is reached, or cooldown hasn't elapsed.
     */
    fun selectNotification(
        slot: PushSlot,
        tracking: PushDeliveryTracking,
        nowEpochMs: Long
    ): EngagementPushPayload? {
        if (!tracking.dailyPushEnabled) return null

        val todayKey = dayKeyForEpoch(nowEpochMs)
        val sentToday = if (tracking.sentDayKey == todayKey) tracking.sentCountForDay else 0
        if (sentToday >= MAX_DAILY_NOTIFICATIONS) return null

        if (tracking.lastPushSentEpochMs > 0L &&
            (nowEpochMs - tracking.lastPushSentEpochMs) < MIN_COOLDOWN_BETWEEN_PUSHES_MS
        ) {
            return null
        }

        val isInactiveOverOneDay = tracking.lastAppOpenEpochMs > 0L &&
            (nowEpochMs - tracking.lastAppOpenEpochMs) >= INACTIVITY_THRESHOLD_MS

        val tipIndex = tracking.nextTipIndex.coerceAtLeast(0)

        return when {
            isInactiveOverOneDay && slot == PushSlot.MORNING -> {
                val (title, body) = inactivityReminders[tipIndex % inactivityReminders.size]
                EngagementPushPayload(
                    title = title,
                    message = body,
                    category = PushCategory.INACTIVITY_REMINDER,
                    nextTipIndex = tipIndex + 1
                )
            }
            slot == PushSlot.MORNING -> {
                val (title, body) = morningGreetings[tipIndex % morningGreetings.size]
                EngagementPushPayload(
                    title = title,
                    message = body,
                    category = PushCategory.MORNING_GREETING,
                    nextTipIndex = tipIndex + 1
                )
            }
            else -> {
                val (title, body) = featureTips[tipIndex % featureTips.size]
                EngagementPushPayload(
                    title = title,
                    message = body,
                    category = PushCategory.FEATURE_TIP,
                    nextTipIndex = tipIndex + 1
                )
            }
        }
    }

    /**
     * Picks the next rotating feature tip / greeting for instant user preview.
     */
    fun pickPreviewNotification(tipIndex: Int): EngagementPushPayload {
        val safeIdx = tipIndex.coerceAtLeast(0)
        val combined = listOf(morningGreetings.first()) + featureTips
        val (title, body) = combined[safeIdx % combined.size]
        return EngagementPushPayload(
            title = title,
            message = body,
            category = if (safeIdx % combined.size == 0) PushCategory.MORNING_GREETING else PushCategory.FEATURE_TIP,
            nextTipIndex = safeIdx + 1
        )
    }
}
