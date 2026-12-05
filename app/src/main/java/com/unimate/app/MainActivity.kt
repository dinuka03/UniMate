package com.unimate.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.home.HomeViewModel
import com.unimate.app.feature.settings.SettingsViewModel
import com.unimate.app.ui.navigation.UniMateNavHost
import com.unimate.app.ui.theme.UniMateTheme

class MainActivity : ComponentActivity() {
    private val app: UniMateApplication
        get() = application as UniMateApplication

    private val homeViewModel by viewModels<HomeViewModel> {
        viewModelFactory { initializer { HomeViewModel(app.semesterRepository) } }
    }
    private val settingsViewModel by viewModels<SettingsViewModel> {
        viewModelFactory { initializer { SettingsViewModel(app.settingsRepository) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = settingsViewModel
            val themeMode by settings.themeMode.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(0, 0) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x80303030.toInt()) {
                        darkTheme
                    },
                )
                onDispose {}
            }
            UniMateTheme(darkTheme = darkTheme) {
                UniMateNavHost(homeViewModel, settings, themeMode)
            }
        }
    }
}
