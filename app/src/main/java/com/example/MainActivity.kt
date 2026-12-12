package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppPreferences
import com.example.core.ThemeMode
import com.example.core.ThemePreferencesRepository
import com.example.core.configureAppCheck
import com.example.ui.CampusConnectRoot
import com.example.ui.theme.CampusConnectTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge and render Campus Connect AI
        enableEdgeToEdge()
        setContent {
            val prefsRepo = remember { ThemePreferencesRepository(applicationContext) }
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
            val scope = rememberCoroutineScope()

            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            CampusConnectTheme(darkTheme = darkTheme) {
                CampusConnectRoot(
                    preferences = prefs,
                    onSetThemeMode = { mode -> scope.launch { prefsRepo.setThemeMode(mode) } },
                    onSetReminders = { enabled -> scope.launch { prefsRepo.setEventReminders(enabled) } },
                    onSetAiDigest = { enabled -> scope.launch { prefsRepo.setAiDigest(enabled) } }
                )
            }
        }
    }
}
