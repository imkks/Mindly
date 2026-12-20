package com.evertrail.mindy.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.mindyPrefsDataStore by preferencesDataStore(name = "mindy_user_prefs")

data class UserPreferences(
    val displayName: String = "Explorer",
    val themeModeKey: String = "DARK",
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 9,
    val reminderMinute: Int = 0,
    val audioMuted: Boolean = false,
    val hapticsEnabled: Boolean = true,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val AUDIO_MUTED = booleanPreferencesKey("audio_muted")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    }

    val preferences: Flow<UserPreferences> = context.mindyPrefsDataStore.data.map { prefs ->
        UserPreferences(
            displayName = prefs[Keys.DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: "Explorer",
            themeModeKey = prefs[Keys.THEME_MODE] ?: "DARK",
            reminderEnabled = prefs[Keys.REMINDER_ENABLED] ?: false,
            reminderHour = (prefs[Keys.REMINDER_HOUR] ?: 9).coerceIn(0, 23),
            reminderMinute = (prefs[Keys.REMINDER_MINUTE] ?: 0).coerceIn(0, 59),
            audioMuted = prefs[Keys.AUDIO_MUTED] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
        )
    }

    suspend fun setDisplayName(name: String) {
        val trimmed = name.trim().take(24).ifBlank { "Explorer" }
        context.mindyPrefsDataStore.edit { it[Keys.DISPLAY_NAME] = trimmed }
    }

    suspend fun setThemeMode(modeKey: String) {
        context.mindyPrefsDataStore.edit { it[Keys.THEME_MODE] = modeKey }
    }

    suspend fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.mindyPrefsDataStore.edit {
            it[Keys.REMINDER_ENABLED] = enabled
            it[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
            it[Keys.REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setAudioMuted(muted: Boolean) {
        context.mindyPrefsDataStore.edit { it[Keys.AUDIO_MUTED] = muted }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.mindyPrefsDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }
}
