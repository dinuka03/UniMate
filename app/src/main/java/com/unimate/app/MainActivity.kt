package com.unimate.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.unimate.app.domain.ThemeMode
import com.unimate.app.domain.calendar.HolidayCatalogParser
import com.unimate.app.feature.calendar.CalendarViewModel
import com.unimate.app.feature.home.HomeViewModel
import com.unimate.app.feature.settings.SettingsViewModel
import com.unimate.app.ui.navigation.UniMateNavHost
import com.unimate.app.ui.theme.UniMateTheme

class MainActivity : ComponentActivity() {
    private val app: UniMateApplication
        get() = application as UniMateApplication

    private val scheduleViewModel by viewModels<com.unimate.app.feature.timetable.ScheduleViewModel> {
        viewModelFactory { initializer { com.unimate.app.feature.timetable.ScheduleViewModel(app.scheduleRepository) } }
    }
    private val homeViewModel by viewModels<HomeViewModel> {
        viewModelFactory { initializer { HomeViewModel(app.semesterRepository) } }
    }
    private val settingsViewModel by viewModels<SettingsViewModel> {
        viewModelFactory { initializer { SettingsViewModel(app.settingsRepository) } }
    }
    private val calendarViewModel by viewModels<CalendarViewModel> {
        viewModelFactory {
            initializer {
                val application = app
                CalendarViewModel(application.calendarRepository) {
                    listOf("holidays/lk-2026.tsv", "holidays/lk-2027.tsv").map { file ->
                        application.assets.open(file).bufferedReader(Charsets.UTF_8).use(HolidayCatalogParser::parse)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { settingsViewModel.preferences.value == null }
        enableEdgeToEdge()
        setContent {
            val preferences by settingsViewModel.preferences.collectAsStateWithLifecycle()
            val settings = preferences ?: return@setContent
            val home by homeViewModel.uiState.collectAsStateWithLifecycle()
            val saveFailed by settingsViewModel.saveFailed.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            var showHeader by remember { mutableStateOf(settings.onboarded) }
            LaunchedEffect(darkTheme, showHeader) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(0, 0) { showHeader || darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x80303030.toInt()) { darkTheme },
                )
            }
            UniMateTheme(darkTheme) {
                UniMateNavHost(
                    home = home,
                    schedule = scheduleViewModel,
                    preferences = settings,
                    calendar = calendarViewModel,
                    saveFailed = saveFailed,
                    onThemeChange = { settingsViewModel.setThemeMode(it) },
                    onOnboardingComplete = { settingsViewModel.completeOnboarding() },
                    onHeaderChanged = { showHeader = it },
                )
            }
        }
    }
}
