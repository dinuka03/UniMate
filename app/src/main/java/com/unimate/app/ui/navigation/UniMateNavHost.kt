package com.unimate.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.unimate.app.R
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.attendance.AttendanceRecordDetailsScreen
import com.unimate.app.feature.attendance.RecordsScreen
import com.unimate.app.feature.calendar.AdvancedCalendarScreen
import com.unimate.app.feature.calendar.CalendarEventDetailsScreen
import com.unimate.app.feature.calendar.CalendarEventEditor
import com.unimate.app.feature.calendar.CalendarTab
import com.unimate.app.feature.calendar.CalendarViewModel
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
import java.time.LocalDate

private const val ADD_EVENT = "calendar/add/{day}/{holiday}"
private const val EVENT_DETAILS = "calendar/event/{id}/{day}"
private const val EDIT_EVENT = "calendar/edit/{id}"

@Composable
fun UniMateNavHost(
    home: HomeUiState,
    preferences: AppPreferences,
    calendar: CalendarViewModel,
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
    var calendarDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var calendarTab by rememberSaveable { mutableStateOf(CalendarTab.CALENDAR) }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: start.route
    val destination = Destination.entries.firstOrNull { it.route == route }
    val onboarding = destination == Destination.ONBOARDING
    val primary = destination in primaryDestinations
    val fromTimetable = destination == Destination.CALENDAR &&
        nav.previousBackStackEntry?.destination?.route == Destination.TIMETABLE.route
    val title = when (route) {
        ADD_EVENT -> if (entry?.arguments?.getBoolean("holiday") == true) R.string.cal_add_holiday else R.string.cal_add
        EVENT_DETAILS -> R.string.cal_details
        EDIT_EVENT -> R.string.cal_edit
        else -> when (destination) {
            Destination.HOME -> R.string.app_name
            null -> LectureStep.entries.firstOrNull { it.route == route }?.title
                ?: PlannedFeature.entries.firstOrNull { it.route == route }?.label
                ?: R.string.app_name
            else -> destination.label
        }
    }
    val open: (Destination) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val planned: (PlannedFeature) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val lecture: (LectureStep) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val openImport = { open(Destination.IMPORT) }
    val addCalendarEvent: () -> Unit = {
        val holiday = calendarTab == CalendarTab.HOLIDAYS
        nav.navigate("calendar/add/$calendarDay/$holiday") { launchSingleTop = true }
    }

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
                    onBack = if (primary && !fromTimetable) null else { { nav.popBackStack() } },
                    branded = destination == Destination.HOME,
                    leadingIcon = R.drawable.ic_month_grid.takeIf { destination == Destination.CALENDAR },
                ) {
                    if (destination == Destination.HOME) {
                        HeaderAction(R.drawable.ic_bell, R.string.settings_notifications) { open(Destination.NOTIFICATIONS) }
                        HeaderAction(R.drawable.ic_settings, R.string.nav_settings) { open(Destination.SETTINGS) }
                    } else if (destination == Destination.CALENDAR) {
                        HeaderAction(R.drawable.ic_search, R.string.cal_search) { calendarTab = CalendarTab.EVENTS }
                        HeaderAction(
                            R.drawable.ic_add,
                            if (calendarTab == CalendarTab.HOLIDAYS) R.string.cal_add_holiday else R.string.cal_add,
                            addCalendarEvent,
                        )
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
            screen(Destination.CALENDAR) {
                AdvancedCalendarScreen(
                    calendar,
                    selectedDay = LocalDate.ofEpochDay(calendarDay),
                    onSelectDay = { calendarDay = it.toEpochDay() },
                    tab = calendarTab,
                    onTab = { calendarTab = it },
                    onAdd = addCalendarEvent,
                    onOpen = { occurrence ->
                        nav.navigate("calendar/event/${Uri.encode(occurrence.event.id)}/${occurrence.date.toEpochDay()}") {
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(
                ADD_EVENT,
                arguments = listOf(navArgument("day") { type = NavType.LongType }, navArgument("holiday") { type = NavType.BoolType }),
            ) { addEntry ->
                val args = requireNotNull(addEntry.arguments)
                CalendarEventEditor(
                    calendar, (currentHome as? HomeUiState.Ready)?.semesters.orEmpty(),
                    LocalDate.ofEpochDay(args.getLong("day")), args.getBoolean("holiday"), id = null,
                    onSaved = { nav.popBackStack() },
                )
            }
            composable(
                EVENT_DETAILS,
                arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("day") { type = NavType.LongType }),
            ) { detailEntry ->
                val args = requireNotNull(detailEntry.arguments)
                val id = requireNotNull(args.getString("id"))
                CalendarEventDetailsScreen(
                    calendar, id, LocalDate.ofEpochDay(args.getLong("day")),
                    onEdit = { nav.navigate("calendar/edit/${Uri.encode(id)}") { launchSingleTop = true } },
                    onDelete = { nav.popBackStack() },
                )
            }
            composable(EDIT_EVENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { editEntry ->
                CalendarEventEditor(
                    calendar, (currentHome as? HomeUiState.Ready)?.semesters.orEmpty(),
                    LocalDate.now(), false, requireNotNull(editEntry.arguments?.getString("id")),
                    onSaved = { nav.popBackStack() },
                )
            }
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
