package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.NotificationLogEntity
import com.example.data.local.SettingsDataStore
import com.example.data.local.VyroxDatabase
import com.example.domain.model.NotificationEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives scheduled daily reminder alarms, evaluates activity & daily cap,
 * posts a system push notification, logs it to the in-app Notification Center,
 * and schedules the next day's alarm automatically.
 */
class VyroxPushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val slot = when (intent.action) {
            VyroxPushScheduler.ACTION_MORNING_PUSH -> PushSlot.MORNING
            VyroxPushScheduler.ACTION_EVENING_PUSH -> PushSlot.EVENING
            else -> return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val settingsStore = SettingsDataStore(appContext)
                val tracking = settingsStore.getPushDeliveryTracking()
                val now = System.currentTimeMillis()

                if (!tracking.dailyPushEnabled) {
                    VyroxPushScheduler.cancelAll(appContext)
                    return@launch
                }

                val payload = VyroxEngagementNotificationEngine.selectNotification(
                    slot = slot,
                    tracking = tracking,
                    nowEpochMs = now
                )

                if (payload != null) {
                    val posted = VyroxPushScheduler.postNotification(
                        context = appContext,
                        title = payload.title,
                        message = payload.message,
                        slot = slot
                    )
                    if (posted) {
                        val todayKey = VyroxEngagementNotificationEngine.dayKeyForEpoch(now)
                        val previousCount = if (tracking.sentDayKey == todayKey) tracking.sentCountForDay else 0
                        settingsStore.recordPushDelivered(
                            nowEpochMs = now,
                            dayKey = todayKey,
                            newCountForDay = previousCount + 1,
                            nextTipIndex = payload.nextTipIndex
                        )
                        runCatching {
                            VyroxDatabase.getInstance(appContext).notificationLogDao().insert(
                                NotificationLogEntity(
                                    eventType = NotificationEventType.APP_NOTICE.name,
                                    title = payload.title,
                                    message = payload.message,
                                    timestampEpochMs = now
                                )
                            )
                        }
                    }
                }

                // Always keep the next day's reminder scheduled while enabled
                VyroxPushScheduler.rescheduleSlotForTomorrow(appContext, slot, now)
            } catch (_: Exception) {
                // Fail safely without crashing background broadcast
            } finally {
                pendingResult.finish()
            }
        }
    }
}
