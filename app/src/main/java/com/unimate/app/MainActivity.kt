package com.unimate.app

import android.os.Bundle
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.unimate.app.feature.security.LockScreen
import com.unimate.app.feature.settings.appLanguage
import com.unimate.app.feature.settings.localized
import com.unimate.app.data.local.userPreferences
import android.content.Intent
import androidx.compose.runtime.mutableIntStateOf
import com.unimate.app.feature.reminder.OpenReminders
import com.unimate.app.feature.reminder.OpenToday
import com.unimate.app.feature.reminder.OpenReport
import com.unimate.app.feature.reminder.ReportModule
import com.unimate.app.feature.reminder.ReportSemester
import com.unimate.app.domain.analytics.SubjectKey
import com.unimate.app.feature.reports.AnalyticsViewModel
import com.unimate.app.feature.reminder.ReminderKey
import com.unimate.app.feature.reminder.ReminderLink
import com.unimate.app.feature.reminder.ReminderUi
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.attendance.AttendanceViewModel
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
    private val analyticsViewModel by viewModels<AnalyticsViewModel> {
        viewModelFactory { initializer {
            AnalyticsViewModel(app.attendanceRepository, app.scheduleRepository, app.calendarRepository,
                app.analyticsPreferences, app.signatureRepository)
        } }
    }
    private val attendanceViewModel by viewModels<AttendanceViewModel> {
        viewModelFactory { initializer { AttendanceViewModel(app.attendanceRepository) } }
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

    private var permissionRevision by mutableIntStateOf(0)
    private var reminderLink by mutableStateOf<ReminderLink?>(null)

    private fun readReminderLink(intent: Intent) {
        if (intent.action !in setOf(OpenToday, OpenReminders, OpenReport)) return
        val term = intent.getLongExtra(ReportSemester, 0)
        val module = intent.getLongExtra(ReportModule, 0)
        val report = if (intent.action == OpenReport && term > 0 && module > 0) SubjectKey(term,module) else null
        val widget = intent.data?.scheme == "unimate" && intent.data?.host == "widget"
        reminderLink = ReminderLink(intent.action == OpenToday, intent.getStringExtra(ReminderKey)?.take(256),
            android.os.SystemClock.elapsedRealtimeNanos(), report, reports = intent.action == OpenReport && widget,
            lecture = intent.getStringExtra("widgetLecture")?.take(256)?.takeIf { widget && intent.action == OpenToday })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readReminderLink(intent)
    }

    private var locked by mutableStateOf(true)

    override fun onStart() {
        super.onStart()
        locked = !app.appLock.onStart()
        updateScreenProtection()
    }

    override fun onStop() {
        app.appLock.onStop()
        super.onStop()
    }

    private fun updateScreenProtection() {
        if (app.appLock.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onResume() {
        super.onResume()
        permissionRevision++
        app.reminderScope.launch {
            try { app.awaitRecovery(); app.reminderEngine.refresh() }
            catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                android.util.Log.w("UniMateReminders", "Could not refresh reminders", error)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readReminderLink(intent)
        splashScreen.setKeepOnScreenCondition { settingsViewModel.preferences.value == null }
        enableEdgeToEdge()
        setContent {
            val recovery by app.recoveryReady.collectAsStateWithLifecycle()
            if (recovery != true) {
                if (recovery == false) UniMateTheme(false) {
                    val localePrefs by app.userPreferences.data.collectAsStateWithLifecycle(null)
                    val context = this@MainActivity.localized(localePrefs?.get(appLanguage))
                    androidx.compose.material3.Text(context.getString(R.string.restore_recovery_failed))
                }
                return@setContent
            }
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
            val localePrefs by app.userPreferences.data.collectAsStateWithLifecycle(null)
            val configuration = LocalConfiguration.current
            val localized = remember(configuration, localePrefs?.get(appLanguage)) {
                this@MainActivity.localized(localePrefs?.get(appLanguage))
            }
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides localized.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
            ) {
            UniMateTheme(darkTheme) {
                var entered by remember { mutableStateOf(false) }
                if (!locked) SideEffect { entered = true }
                Box(Modifier.fillMaxSize()) {
                    if (entered || !locked) Box(
                        if (locked) Modifier.clearAndSetSemantics {}.layout { measurable, constraints ->
                            measurable.measure(constraints)
                            layout(0, 0) {}
                        } else Modifier.fillMaxSize(),
                    ) { UniMateNavHost(
                    home = home,
                    productivity = app,
                    onLockChanged = {
                        app.appLock.acceptAuthentication()
                        updateScreenProtection()
                        app.androidReminders.clearAfterRestore()
                        app.reminderScope.launch { app.reminderEngine.refresh() }
                    },
                    attendance = attendanceViewModel,
                    analytics = analyticsViewModel,
                    reminders = ReminderUi(app.reminderEngine, app.androidReminders, permissionRevision),
                    reminderLink = reminderLink.takeUnless { locked },
                    onReminderLinkOpened = { reminderLink = null },
                    schedule = scheduleViewModel,
                    preferences = settings,
                    calendar = calendarViewModel,
                    saveFailed = saveFailed,
                    onThemeChange = { settingsViewModel.setThemeMode(it) },
                    onOnboardingComplete = { settingsViewModel.completeOnboarding() },
                    onHeaderChanged = { showHeader = it },
                ) }
                    if (locked) LockScreen(app.appLock) {
                        app.appLock.acceptAuthentication()
                        locked = false
                    }
                }
            }
            }
        }
    }
}
