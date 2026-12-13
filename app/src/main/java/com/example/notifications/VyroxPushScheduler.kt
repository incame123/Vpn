package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar

/**
 * Battery-friendly scheduler and dispatcher for VYROX VPN daily push notifications.
 * Uses inexact AlarmManager scheduling (no exact-alarm special permission required).
 */
object VyroxPushScheduler {

    const val CHANNEL_ID = "vyrox_daily_tips_channel"
    private const val CHANNEL_NAME = "Daily Tips & Reminders"
    private const val CHANNEL_DESCRIPTION = "Morning check-ins, security reminders, and VYROX VPN feature tips"

    const val ACTION_MORNING_PUSH = "com.example.action.VYROX_MORNING_PUSH"
    const val ACTION_EVENING_PUSH = "com.example.action.VYROX_EVENING_PUSH"

    private const val REQ_CODE_MORNING = 6101
    private const val REQ_CODE_EVENING = 6102
    private const val NOTIF_ID_MORNING = 7101
    private const val NOTIF_ID_EVENING = 7102
    private const val NOTIF_ID_PREVIEW = 7103

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESCRIPTION
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Schedules both daily inexact slots:
     * - Morning (~08:30 local time): Good Morning greeting or 24h inactivity reminder
     * - Evening (~18:30 local time): Rotating VYROX VPN feature tip
     */
    fun scheduleAll(context: Context, nowEpochMs: Long = System.currentTimeMillis()) {
        ensureChannel(context)
        scheduleSlot(
            context = context,
            action = ACTION_MORNING_PUSH,
            requestCode = REQ_CODE_MORNING,
            triggerAtMillis = nextTriggerMillis(hourOfDay = 8, minute = 30, nowEpochMs = nowEpochMs)
        )
        scheduleSlot(
            context = context,
            action = ACTION_EVENING_PUSH,
            requestCode = REQ_CODE_EVENING,
            triggerAtMillis = nextTriggerMillis(hourOfDay = 18, minute = 30, nowEpochMs = nowEpochMs)
        )
    }

    fun rescheduleSlotForTomorrow(context: Context, slot: PushSlot, nowEpochMs: Long = System.currentTimeMillis()) {
        val tomorrow = Calendar.getInstance().apply {
            timeInMillis = nowEpochMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, if (slot == PushSlot.MORNING) 8 else 18)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        scheduleSlot(
            context = context,
            action = if (slot == PushSlot.MORNING) ACTION_MORNING_PUSH else ACTION_EVENING_PUSH,
            requestCode = if (slot == PushSlot.MORNING) REQ_CODE_MORNING else REQ_CODE_EVENING,
            triggerAtMillis = tomorrow
        )
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildReceiverPendingIntent(context, ACTION_MORNING_PUSH, REQ_CODE_MORNING))
        alarmManager.cancel(buildReceiverPendingIntent(context, ACTION_EVENING_PUSH, REQ_CODE_EVENING))
    }

    private fun scheduleSlot(
        context: Context,
        action: String,
        requestCode: Int,
        triggerAtMillis: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildReceiverPendingIntent(context, action, requestCode)
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun buildReceiverPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context.applicationContext, VyroxPushReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal fun nextTriggerMillis(hourOfDay: Int, minute: Int, nowEpochMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowEpochMs
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowEpochMs + 60_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun postNotification(
        context: Context,
        title: String,
        message: String,
        slot: PushSlot? = null
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)

        val openAppIntent = Intent(context.applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context.applicationContext,
            7200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context.applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val notificationId = when (slot) {
            PushSlot.MORNING -> NOTIF_ID_MORNING
            PushSlot.EVENING -> NOTIF_ID_EVENING
            null -> NOTIF_ID_PREVIEW
        }

        return runCatching {
            NotificationManagerCompat.from(context.applicationContext)
                .notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }
}
