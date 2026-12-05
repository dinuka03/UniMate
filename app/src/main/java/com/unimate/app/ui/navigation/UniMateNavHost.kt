package com.unimate.app.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.unimate.app.R
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.attendance.AttendanceRecordDetailsScreen
import com.unimate.app.feature.attendance.RecordsScreen
import com.unimate.app.feature.home.HomeScreen
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.feature.lecture.LectureConfirmationScreen
import com.unimate.app.feature.lecture.LectureStep
import com.unimate.app.feature.lecture.LectureWorkflowScreen
import com.unimate.app.feature.onboarding.OnboardingScreen
import com.unimate.app.feature.reports.AttendanceCalculatorScreen
import com.unimate.app.feature.reports.ReportsScreen
import com.unimate.app.feature.settings.AboutScreen
import com.unimate.app.feature.settings.LanguageScreen
import com.unimate.app.feature.settings.MoreScreen
import com.unimate.app.feature.settings.NotificationsScreen
import com.unimate.app.feature.settings.PlannedFeature
import com.unimate.app.feature.settings.PlannedFeatureScreen
import com.unimate.app.feature.settings.SettingsScreen
import com.unimate.app.feature.timetable.CalendarScreen
import com.unimate.app.feature.timetable.ImportDraft
import com.unimate.app.feature.timetable.ImportDraftSaver
import com.unimate.app.feature.timetable.ImportPreviewScreen
import com.unimate.app.feature.timetable.ImportTimetableScreen
import com.unimate.app.feature.timetable.SemesterManagementScreen
import com.unimate.app.feature.timetable.TimetableEditorScreen
import com.unimate.app.feature.timetable.TimetableManagementScreen
import com.unimate.app.feature.timetable.TimetableScreen
import com.unimate.app.ui.components.LectureDetailsScreen
import com.unimate.app.ui.components.ScreenHeader

@Composable
fun UniMateNavHost(
    home: HomeUiState,
    preferences: AppPreferences,
    saveFailed: Boolean,
    onThemeChange: (ThemeMode) -> Unit,
    onOnboardingComplete: () -> Unit,
    onHeaderChanged: (Boolean) -> Unit = {},
) {
    val start = rememberSaveable { if (preferences.onboarded) Destination.HOME else Destination.ONBOARDING }
    val currentHome by rememberUpdatedState(home)
    val currentPreferences by rememberUpdatedState(preferences)
    val currentSaveFailed by rememberUpdatedState(saveFailed)
    val nav = rememberNavController()
    var draft by rememberSaveable(stateSaver = ImportDraftSaver) { mutableStateOf(ImportDraft()) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: start.route
    val destination = Destination.entries.firstOrNull { it.route == route }
    val onboarding = destination == Destination.ONBOARDING
    val primary = destination in primaryDestinations
    val title = when (destination) {
        Destination.HOME -> R.string.app_name
        null -> LectureStep.entries.firstOrNull { it.route == route }?.title
            ?: PlannedFeature.entries.firstOrNull { it.route == route }?.label
            ?: R.string.app_name
        else -> destination.label
    }
    val open: (Destination) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val planned: (PlannedFeature) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val lecture: (LectureStep) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val openImport = { open(Destination.IMPORT) }

    LaunchedEffect(onboarding) { onHeaderChanged(!onboarding) }
    LaunchedEffect(preferences.onboarded, entry?.destination?.route) {
        if (preferences.onboarded && entry?.destination?.route == Destination.ONBOARDING.route) {
            nav.navigate(Destination.HOME.route) { popUpTo(Destination.ONBOARDING.route) { inclusive = true } }
            openImport()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = if (onboarding) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
        topBar = {
            if (!onboarding) {
                ScreenHeader(
                    title = stringResource(title),
                    onBack = if (primary) null else { { nav.popBackStack() } },
                    branded = destination == Destination.HOME,
                ) {
                    if (destination == Destination.HOME) {
                        HeaderAction(R.drawable.ic_bell, R.string.settings_notifications) { open(Destination.NOTIFICATIONS) }
                        HeaderAction(R.drawable.ic_settings, R.string.nav_settings) { open(Destination.SETTINGS) }
                    }
                }
            }
        },
        bottomBar = {
            if (primary) {
                PrimaryNavigation(destination) { tab ->
                    if (tab != destination) {
                        nav.navigate(tab.route) {
                            popUpTo(Destination.HOME.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, start.route, Modifier.padding(padding).consumeWindowInsets(padding)) {
            screen(Destination.ONBOARDING) { OnboardingScreen(currentSaveFailed, onOnboardingComplete) }
            screen(Destination.HOME) { HomeScreen(currentHome, openImport) }
            screen(Destination.TIMETABLE) {
                TimetableScreen(openImport, { open(Destination.CALENDAR) }, { open(Destination.TIMETABLE_MANAGEMENT) })
            }
            screen(Destination.CALENDAR) { CalendarScreen() }
            screen(Destination.IMPORT) {
                ImportTimetableScreen(draft, { transform -> draft = transform(draft) }) { open(Destination.IMPORT_PREVIEW) }
            }
            screen(Destination.IMPORT_PREVIEW) { ImportPreviewScreen(draft) }
            screen(Destination.SEMESTERS) { SemesterManagementScreen(currentHome, openImport) }
            screen(Destination.TIMETABLE_MANAGEMENT) {
                TimetableManagementScreen(
                    openImport, { open(Destination.SEMESTERS) },
                    { open(Destination.EDIT_TIMETABLE) }, { open(Destination.LECTURE_DETAILS) },
                )
            }
            screen(Destination.EDIT_TIMETABLE) { TimetableEditorScreen(openImport) }
            screen(Destination.LECTURE_DETAILS) { LectureDetailsScreen() }
            screen(Destination.RECORDS) { RecordsScreen(onDetails = { open(Destination.RECORD_DETAILS) }) }
            screen(Destination.RECORD_DETAILS) { AttendanceRecordDetailsScreen() }
            screen(Destination.REPORTS) { ReportsScreen({ open(Destination.CALCULATOR) }) }
            screen(Destination.CALCULATOR) { AttendanceCalculatorScreen() }
            screen(Destination.MORE) {
                MoreScreen({ open(Destination.SETTINGS) }, { open(Destination.WORKFLOW) }, { open(Destination.ABOUT) }, planned)
            }
            screen(Destination.SETTINGS) {
                SettingsScreen(
                    currentPreferences.themeMode, currentSaveFailed, onThemeChange,
                    { open(Destination.LANGUAGE) }, { open(Destination.SEMESTERS) },
                    { open(Destination.TIMETABLE_MANAGEMENT) }, planned,
                )
            }
            screen(Destination.NOTIFICATIONS) { NotificationsScreen(planned) }
            screen(Destination.LANGUAGE) { LanguageScreen { planned(PlannedFeature.SINHALA) } }
            screen(Destination.ABOUT) { AboutScreen() }
            screen(Destination.WORKFLOW) {
                LectureWorkflowScreen({ lecture(LectureStep.AVAILABILITY) }, { lecture(LectureStep.ACTUAL) })
            }
            LectureStep.entries.forEach { step ->
                composable(step.route) {
                    LectureConfirmationScreen(
                        step, lecture,
                        finish = { nav.popBackStack(Destination.WORKFLOW.route, inclusive = false) },
                    )
                }
            }
            PlannedFeature.entries.forEach { feature ->
                composable(feature.route) { PlannedFeatureScreen(feature) }
            }
        }
    }
}

private fun NavGraphBuilder.screen(destination: Destination, content: @Composable () -> Unit) {
    composable(destination.route) { content() }
}

@Composable
private fun HeaderAction(icon: Int, label: Int, click: () -> Unit) {
    IconButton(click) { Icon(painterResource(icon), stringResource(label), tint = Color.White) }
}

@Composable
private fun PrimaryNavigation(selected: Destination?, onSelect: (Destination) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        primaryDestinations.forEach { tab ->
            NavigationBarItem(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(requireNotNull(tab.icon)), contentDescription = null) },
                label = {
                    Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                },
            )
        }
    }
}
