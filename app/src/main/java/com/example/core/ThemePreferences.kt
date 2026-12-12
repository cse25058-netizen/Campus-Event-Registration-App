package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "campus_connect_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val eventRemindersEnabled: Boolean = true,
    val aiDigestEnabled: Boolean = true
)

class ThemePreferencesRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val remindersKey = booleanPreferencesKey("event_reminders")
    private val aiDigestKey = booleanPreferencesKey("ai_digest")

    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val rawMode = prefs[themeKey] ?: ThemeMode.SYSTEM.name
        val mode = ThemeMode.entries.firstOrNull { it.name == rawMode } ?: ThemeMode.SYSTEM
        AppPreferences(
            themeMode = mode,
            eventRemindersEnabled = prefs[remindersKey] ?: true,
            aiDigestEnabled = prefs[aiDigestKey] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[themeKey] = mode.name }
    }

    suspend fun setEventReminders(enabled: Boolean) {
        context.dataStore.edit { it[remindersKey] = enabled }
    }

    suspend fun setAiDigest(enabled: Boolean) {
        context.dataStore.edit { it[aiDigestKey] = enabled }
    }
}
