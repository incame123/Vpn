package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppSettings
import com.example.domain.model.ThemeMode
import com.example.domain.model.VpnProtocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.vyroxDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vyrox_vpn_settings"
)

data class PushDeliveryTracking(
    val dailyPushEnabled: Boolean = true,
    val lastAppOpenEpochMs: Long = 0L,
    val lastPushSentEpochMs: Long = 0L,
    val sentCountForDay: Int = 0,
    val sentDayKey: Int = -1,
    val nextTipIndex: Int = 0
)

class SettingsDataStore(context: Context) {

    private val dataStore = context.applicationContext.vyroxDataStore

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        val theme = runCatching {
            ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK)

        val rawProtocol = runCatching {
            VpnProtocol.valueOf(prefs[KEY_PROTOCOL] ?: VpnProtocol.AUTOMATIC.name)
        }.getOrDefault(VpnProtocol.AUTOMATIC)
        val safeProtocol = if (rawProtocol.isImplemented) rawProtocol else VpnProtocol.AUTOMATIC

        AppSettings(
            themeMode = theme,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            autoConnect = prefs[KEY_AUTO_CONNECT] ?: false,
            autoReconnect = prefs[KEY_AUTO_RECONNECT] ?: true,
            killSwitchEnabled = prefs[KEY_KILL_SWITCH] ?: false,
            startOnBoot = prefs[KEY_START_ON_BOOT] ?: false,
            connectionNotifications = prefs[KEY_CONNECTION_NOTIFICATIONS] ?: true,
            dailyPushNotifications = prefs[KEY_DAILY_PUSH_NOTIFICATIONS] ?: true,
            notificationPromptShown = prefs[KEY_NOTIFICATION_PROMPT_SHOWN] ?: false,
            smartAutoEnabled = prefs[KEY_SMART_AUTO] ?: true,
            autoRefreshServers = prefs[KEY_AUTO_REFRESH] ?: true,
            preferredCountryCode = prefs[KEY_PREFERRED_COUNTRY] ?: "",
            selectedServerId = prefs[KEY_SELECTED_SERVER_ID]?.takeIf { it.isNotBlank() },
            selectedProtocol = safeProtocol,
            hapticFeedback = prefs[KEY_HAPTIC_FEEDBACK] ?: true,
            soundEffects = prefs[KEY_SOUND_EFFECTS] ?: false,
            dataUsageWarning = prefs[KEY_DATA_USAGE_WARNING] ?: false,
            lastDirectoryRefreshEpochMs = prefs[KEY_LAST_REFRESH_MS] ?: 0L
        )
    }

    suspend fun getPushDeliveryTracking(): PushDeliveryTracking {
        val prefs = dataStore.data.first()
        return PushDeliveryTracking(
            dailyPushEnabled = prefs[KEY_DAILY_PUSH_NOTIFICATIONS] ?: true,
            lastAppOpenEpochMs = prefs[KEY_LAST_APP_OPEN_MS] ?: 0L,
            lastPushSentEpochMs = prefs[KEY_LAST_PUSH_SENT_MS] ?: 0L,
            sentCountForDay = prefs[KEY_PUSH_SENT_COUNT_DAY] ?: 0,
            sentDayKey = prefs[KEY_PUSH_SENT_DAY_KEY] ?: -1,
            nextTipIndex = prefs[KEY_PUSH_NEXT_TIP_INDEX] ?: 0
        )
    }

    suspend fun recordAppOpened(nowEpochMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_APP_OPEN_MS] = nowEpochMs
        }
    }

    suspend fun recordPushDelivered(
        nowEpochMs: Long,
        dayKey: Int,
        newCountForDay: Int,
        nextTipIndex: Int
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_PUSH_SENT_MS] = nowEpochMs
            prefs[KEY_PUSH_SENT_DAY_KEY] = dayKey
            prefs[KEY_PUSH_SENT_COUNT_DAY] = newCountForDay
            prefs[KEY_PUSH_NEXT_TIP_INDEX] = nextTipIndex
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) = editKey(KEY_THEME_MODE, mode.name)
    suspend fun setOnboardingCompleted(done: Boolean) = editKey(KEY_ONBOARDING_COMPLETED, done)
    suspend fun setAutoConnect(enabled: Boolean) = editKey(KEY_AUTO_CONNECT, enabled)
    suspend fun setAutoReconnect(enabled: Boolean) = editKey(KEY_AUTO_RECONNECT, enabled)
    suspend fun setKillSwitchEnabled(enabled: Boolean) = editKey(KEY_KILL_SWITCH, enabled)
    suspend fun setStartOnBoot(enabled: Boolean) = editKey(KEY_START_ON_BOOT, enabled)
    suspend fun setConnectionNotifications(enabled: Boolean) = editKey(KEY_CONNECTION_NOTIFICATIONS, enabled)
    suspend fun setDailyPushNotifications(enabled: Boolean) = editKey(KEY_DAILY_PUSH_NOTIFICATIONS, enabled)
    suspend fun setNotificationPromptShown(shown: Boolean) = editKey(KEY_NOTIFICATION_PROMPT_SHOWN, shown)
    suspend fun setSmartAutoEnabled(enabled: Boolean) = editKey(KEY_SMART_AUTO, enabled)
    suspend fun setAutoRefreshServers(enabled: Boolean) = editKey(KEY_AUTO_REFRESH, enabled)
    suspend fun setPreferredCountryCode(code: String) = editKey(KEY_PREFERRED_COUNTRY, code.uppercase())
    suspend fun setSelectedServerId(serverId: String?) {
        dataStore.edit { prefs ->
            if (serverId.isNullOrBlank()) {
                prefs.remove(KEY_SELECTED_SERVER_ID)
                prefs[KEY_SMART_AUTO] = true
            } else {
                prefs[KEY_SELECTED_SERVER_ID] = serverId
                prefs[KEY_SMART_AUTO] = false
            }
        }
    }

    suspend fun setSelectedProtocol(protocol: VpnProtocol) {
        if (!protocol.isImplemented) return
        editKey(KEY_PROTOCOL, protocol.name)
    }

    suspend fun setHapticFeedback(enabled: Boolean) = editKey(KEY_HAPTIC_FEEDBACK, enabled)
    suspend fun setSoundEffects(enabled: Boolean) = editKey(KEY_SOUND_EFFECTS, enabled)
    suspend fun setDataUsageWarning(enabled: Boolean) = editKey(KEY_DATA_USAGE_WARNING, enabled)
    suspend fun setLastDirectoryRefresh(epochMs: Long) = editKey(KEY_LAST_REFRESH_MS, epochMs)

    private suspend fun <T> editKey(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        private val KEY_AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        private val KEY_KILL_SWITCH = booleanPreferencesKey("kill_switch")
        private val KEY_START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        private val KEY_CONNECTION_NOTIFICATIONS = booleanPreferencesKey("connection_notifications")
        private val KEY_DAILY_PUSH_NOTIFICATIONS = booleanPreferencesKey("daily_push_notifications")
        private val KEY_NOTIFICATION_PROMPT_SHOWN = booleanPreferencesKey("notification_prompt_shown")
        private val KEY_SMART_AUTO = booleanPreferencesKey("smart_auto")
        private val KEY_AUTO_REFRESH = booleanPreferencesKey("auto_refresh")
        private val KEY_PREFERRED_COUNTRY = stringPreferencesKey("preferred_country")
        private val KEY_SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val KEY_PROTOCOL = stringPreferencesKey("protocol")
        private val KEY_HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        private val KEY_SOUND_EFFECTS = booleanPreferencesKey("sound_effects")
        private val KEY_DATA_USAGE_WARNING = booleanPreferencesKey("data_usage_warning")
        private val KEY_LAST_REFRESH_MS = longPreferencesKey("last_directory_refresh_ms")
        private val KEY_LAST_APP_OPEN_MS = longPreferencesKey("last_app_open_ms")
        private val KEY_LAST_PUSH_SENT_MS = longPreferencesKey("last_push_sent_ms")
        private val KEY_PUSH_SENT_COUNT_DAY = intPreferencesKey("push_sent_count_day")
        private val KEY_PUSH_SENT_DAY_KEY = intPreferencesKey("push_sent_day_key")
        private val KEY_PUSH_NEXT_TIP_INDEX = intPreferencesKey("push_next_tip_index")
    }
}
