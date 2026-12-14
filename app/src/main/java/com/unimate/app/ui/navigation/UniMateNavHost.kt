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
import androidx.compose.ui.platform.LocalContext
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
import com.unimate.app.UniMateApplication
import com.unimate.app.feature.transfer.BackupScreen
import com.unimate.app.feature.transfer.ExportScreen
import com.unimate.app.feature.security.PrivacyScreen
import kotlinx.coroutines.flow.first
import com.unimate.app.feature.productivity.*
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.attendance.AttendanceRecordDetailsScreen
import com.unimate.app.feature.attendance.RecordsScreen
import com.unimate.app.feature.attendance.AttendanceState
import com.unimate.app.feature.attendance.AttendanceViewModel
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.attendance.totals
import com.unimate.app.ui.components.SecondaryButton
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
import com.unimate.app.feature.reports.AnalyticsScreen
import com.unimate.app.feature.reports.AnalyticsState
import com.unimate.app.feature.reports.AnalyticsViewModel
import com.unimate.app.feature.reports.AttendanceTargets
import com.unimate.app.feature.reports.HomeAnalytics
import com.unimate.app.feature.reports.ReportLink
import com.unimate.app.feature.reports.SmartCalculator
import com.unimate.app.domain.analytics.SubjectKey
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.unimate.app.feature.settings.AboutScreen
import com.unimate.app.feature.settings.LanguageScreen
import com.unimate.app.feature.settings.MoreScreen
import com.unimate.app.feature.settings.NotificationsScreen
import com.unimate.app.feature.settings.PlannedFeature
import com.unimate.app.feature.settings.PlannedFeatureScreen
import com.unimate.app.feature.settings.SettingsScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import com.unimate.app.feature.timetable.ScheduleViewModel
import com.unimate.app.feature.timetable.ScheduledDetails
import com.unimate.app.feature.timetable.display
import com.unimate.app.feature.home.DashboardSchedule
import com.unimate.app.feature.reminder.ReminderUi
import com.unimate.app.feature.reminder.ReminderLink
import com.unimate.app.feature.reminder.ReminderCenter
import com.unimate.app.feature.reminder.ReminderSettings
import com.unimate.app.feature.reminder.HomeReminders
import java.time.LocalDateTime
import com.unimate.app.feature.timetable.ImportPreviewScreen
import com.unimate.app.feature.timetable.ImportTimetableScreen
import com.unimate.app.feature.timetable.SemesterManagementScreen
import com.unimate.app.feature.timetable.TimetableManagementScreen
import com.unimate.app.feature.timetable.TimetableScreen
import com.unimate.app.ui.components.LectureDetailsScreen
import com.unimate.app.ui.components.ScreenHeader
import java.time.LocalDate

private const val ADD_EVENT = "calendar/add/{day}/{holiday}"
private const val EVENT_DETAILS = "calendar/event/{id}/{day}"
private const val TASK = "academic-task/{id}"
private const val EDIT_EVENT = "calendar/edit/{id}"

@Composable
fun UniMateNavHost(
    home: HomeUiState,
    schedule: ScheduleViewModel,
    preferences: AppPreferences,
    calendar: CalendarViewModel,
    saveFailed: Boolean,
    onThemeChange: (ThemeMode) -> Unit,
    onOnboardingComplete: () -> Unit,
    onHeaderChanged: (Boolean) -> Unit = {},
    reminders: ReminderUi? = null,
    reminderLink: ReminderLink? = null,
    onReminderLinkOpened: () -> Unit = {},
    attendance: AttendanceViewModel? = null,
    analytics: AnalyticsViewModel? = null,
    productivity: UniMateApplication? = null,
    onLockChanged: () -> Unit = {},
    signatureRepository: com.unimate.app.data.repository.SignatureRepository? = productivity?.signatureRepository,
) {
    val start = rememberSaveable { if (preferences.onboarded) Destination.HOME else Destination.ONBOARDING }
    val resources by rememberUpdatedState(LocalContext.current.resources)
    val currentHome by rememberUpdatedState(home)
    val currentPreferences by rememberUpdatedState(preferences)
    val currentSaveFailed by rememberUpdatedState(saveFailed)
    val currentReminders by rememberUpdatedState(reminders)
    val attendanceState = attendance?.state?.collectAsStateWithLifecycle()?.value ?: AttendanceState.Ready(emptyList())
    val currentAttendance by rememberUpdatedState(attendanceState)
    val attendanceClock = attendance?.clock?.collectAsStateWithLifecycle()?.value ?: 0L
    val currentClock by rememberUpdatedState(attendanceClock)
    val analyticsValue = analytics?.state?.collectAsStateWithLifecycle()?.value ?: AnalyticsState()
    val reportState by rememberUpdatedState(analyticsValue)
    val reportScope = rememberCoroutineScope()
    var reportSemester by rememberSaveable { mutableStateOf<Long?>(null) }
    var reportModule by rememberSaveable { mutableStateOf<Long?>(null) }
    var reportNonce by rememberSaveable { mutableStateOf<Long?>(null) }
    var toolSemester by rememberSaveable { mutableStateOf<Long?>(null) }
    var toolModule by rememberSaveable { mutableStateOf<Long?>(null) }
    var recordLink by remember { mutableStateOf<ReportLink?>(null) }
    val nav = rememberNavController()
    var plannerView by rememberSaveable { mutableStateOf(TaskView.All) }
    var reminderOccurrence by rememberSaveable { mutableStateOf<String?>(null) }
    var reminderNavigation by rememberSaveable { mutableStateOf<Long?>(null) }
    var todayRequest by rememberSaveable { mutableStateOf<Long?>(null) }
    var lectureId by rememberSaveable { mutableStateOf<String?>(null) }
    var recordId by rememberSaveable { mutableStateOf<String?>(null) }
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
        TASK -> R.string.task_details
        else -> when (destination) {
            Destination.HOME -> R.string.app_name
            null -> LectureStep.entries.firstOrNull { it.route == route }?.title
                ?: PlannedFeature.entries.firstOrNull { it.route == route }?.label
                ?: R.string.app_name
            else -> destination.label
        }
    }
    val open: (Destination) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val openTask: (String) -> Unit = { nav.navigate("academic-task/${Uri.encode(it)}") { launchSingleTop = true } }
    val planned: (PlannedFeature) -> Unit = { feature ->
        when (feature) {
            PlannedFeature.BACKUP -> open(Destination.BACKUPS)
            PlannedFeature.EXPORTS -> open(Destination.EXPORT)
            else -> nav.navigate(feature.route) { launchSingleTop = true }
        }
    }
    val lecture: (LectureStep) -> Unit = { nav.navigate(it.route) { launchSingleTop = true } }
    val openImport = { schedule.fresh(); open(Destination.IMPORT) }
    val openDetails: (String) -> Unit = { lectureId=it; open(Destination.LECTURE_DETAILS) }
    val openRecord: (String) -> Unit = { recordId=it; open(Destination.RECORD_DETAILS) }
    val openReports: () -> Unit = {
        reportSemester=null; reportModule=null; reportNonce=null
        open(Destination.REPORTS)
    }
    val openTool: (Destination, Long?, SubjectKey?) -> Unit = { route, term, subject ->
        toolSemester=subject?.semester ?: term
        toolModule=subject?.module
        open(route)
    }
    fun subject(term: Long?, module: Long?) = if (term != null && module != null) SubjectKey(term,module) else null
    val addCalendarEvent: () -> Unit = {
        val holiday = calendarTab == CalendarTab.HOLIDAYS
        nav.navigate("calendar/add/$calendarDay/$holiday") { launchSingleTop = true }
    }

    LaunchedEffect(onboarding) { onHeaderChanged(!onboarding) }
    LaunchedEffect(reminderLink, preferences.onboarded, entry == null) {
        val link = reminderLink ?: return@LaunchedEffect
        if (!preferences.onboarded || entry == null) return@LaunchedEffect
        if (link.subject != null) {
            reportSemester=link.subject.semester
            reportModule=link.subject.module
            reportNonce=link.nonce
            open(Destination.REPORTS)
        } else if (link.reports) {
            openReports()
        } else if (link.lecture != null) {
            openDetails(link.lecture)
        } else if (link.today) {
            todayRequest = link.nonce
            open(Destination.TIMETABLE)
        } else {
            reminderOccurrence = link.occurrenceId
            reminderNavigation = link.nonce
            open(Destination.NOTIFICATION_CENTER)
        }
        onReminderLinkOpened()
    }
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
                        HeaderAction(R.drawable.ic_bell, R.string.notification_center) {
                            reminderOccurrence = null
                            reminderNavigation = null
                            open(Destination.NOTIFICATION_CENTER)
                        }
                        HeaderAction(R.drawable.ic_settings, R.string.nav_settings) { open(Destination.SETTINGS) }
                    } else if (destination == Destination.REPORTS && analytics == null) {
                        HeaderAction(R.drawable.ic_file, R.string.export_title) { open(Destination.EXPORT) }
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
            screen(Destination.HOME) {
                val active by schedule.active.collectAsStateWithLifecycle()
                val rows by schedule.lectures.collectAsStateWithLifecycle()
                val zone = schedule.zone()
                var now by remember(zone) { mutableStateOf(LocalDateTime.now(zone)) }
                LaunchedEffect(zone) {
                    while (true) {
                        kotlinx.coroutines.delay(30_000)
                        now = LocalDateTime.now(zone)
                    }
                }
                val day = now.toLocalDate()
                val attendanceRows = (currentAttendance as? AttendanceState.Ready)?.records
                    ?.filter { it.slot.semesterId == active?.id }
                val decisions = attendanceRows?.associate { it.id to it.decision(currentClock) }
                val counts = attendanceRows?.let { totals(it.filter { row -> row.day == day }.map { row -> row.decision(currentClock) }) }
                val live = rows.filterNot { it.cancelled ||
                    decisions?.get(it.row.occurrenceId)?.status in setOf(AttendanceStatus.CANCELLED, AttendanceStatus.HOLIDAY) }
                val next = live.firstOrNull { LocalDateTime.of(it.day, java.time.LocalTime.parse(it.start)) >= now }
                val dashboard = active?.let { sem ->
                    DashboardSchedule(sem.name,
                        live.filter { it.day == day }.map { it.display(resources, decisions?.get(it.row.occurrenceId)?.status) },
                        next?.display(resources), counts?.attended, counts?.absent, counts?.pending,
                        counts?.planningAttend, counts?.planningSkip, counts?.cancelled, next?.day)
                }
                val nextTime = next?.let { LocalDateTime.of(it.day, java.time.LocalTime.parse(it.start)) }
                HomeScreen(currentHome, openImport, now, dashboard,
                    onPlanner = productivity?.let { { plannerView = TaskView.All; open(Destination.ACADEMIC_PLANNER) } },
                    onRecords = { open(Destination.RECORDS) },
                    onBackup = productivity?.let { { open(Destination.BACKUPS) } },
                    onNext = next?.let { { openDetails(it.row.occurrenceId) } },
                ) {
                    productivity?.let { app ->
                        ProductivityHome(app.calendarRepository, active?.id, now, { view ->
                            plannerView = view
                            open(Destination.ACADEMIC_PLANNER)
                        }, openTask) { open(Destination.ASSISTANT) }
                    }
                    if (analytics != null) HomeAnalytics(reportState,openReports)
                    currentReminders?.let { ui ->
                        HomeReminders(ui, nextTime?.let { java.time.Duration.between(now,it).toMinutes() }) { id ->
                            reminderOccurrence = id
                            reminderNavigation = android.os.SystemClock.elapsedRealtimeNanos()
                            open(Destination.NOTIFICATION_CENTER)
                        }
                    }
                }
            }
            screen(Destination.TIMETABLE) {
                val rows by schedule.lectures.collectAsStateWithLifecycle()
                val active by schedule.active.collectAsStateWithLifecycle()
                val records = (currentAttendance as? AttendanceState.Ready)?.records.orEmpty()
                val statuses = remember(records, currentClock) {
                    records.associate { it.id to it.decision(currentClock).status }
                }
                TimetableScreen(openImport, { open(Destination.CALENDAR) }, { open(Destination.TIMETABLE_MANAGEMENT) },
                    lecturesOn={ day -> rows.filter { it.day==day }.map { it.display(resources, statuses[it.row.occurrenceId]) } },
                    onLecture={ day,index -> rows.filter { it.day==day }.getOrNull(index)?.let { openDetails(it.row.occurrenceId) } },
                    semesterActive=active!=null,today=LocalDate.now(schedule.zone()), todayRequest=todayRequest,
                    semesterName = active?.name, onSemesters = { open(Destination.SEMESTERS) })
            }
            screen(Destination.CALENDAR) {
                val rows by schedule.lectures.collectAsStateWithLifecycle()
                val lectureEvents=remember(rows) { rows.map { it.calendarEntry() } }
                val records = (currentAttendance as? AttendanceState.Ready)?.records.orEmpty()
                val statuses = remember(records, currentClock) {
                    records.mapNotNull { row -> row.decision(currentClock).status?.let { "schedule/${row.id}" to it } }.toMap()
                }
                AdvancedCalendarScreen(
                    calendar,
                    selectedDay = LocalDate.ofEpochDay(calendarDay),
                    lectures=lectureEvents,
                    attendance=statuses,
                    rescheduled=remember(records) {
                        records.filter { it.disposition == com.unimate.app.domain.attendance.Disposition.Rescheduled }
                            .mapTo(hashSetOf()) { "schedule/${it.id}" }
                    },
                    onSelectDay = { calendarDay = it.toEpochDay() },
                    tab = calendarTab,
                    onTab = { calendarTab = it },
                    onAdd = addCalendarEvent,
                    onOpen = { occurrence ->
                        if(occurrence.event.id.startsWith("schedule/")) {
                            val id = occurrence.event.id.removePrefix("schedule/")
                            if (attendance == null) openDetails(id) else openRecord(id)
                        }
                        else if (occurrence.event.task != null && productivity != null) openTask(occurrence.event.id)
                        else nav.navigate("calendar/event/${Uri.encode(occurrence.event.id)}/${occurrence.date.toEpochDay()}") {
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
                ImportTimetableScreen(schedule) { open(Destination.IMPORT_PREVIEW) }
            }
            screen(Destination.IMPORT_PREVIEW) {
                ImportPreviewScreen(schedule,{
                    if(nav.previousBackStackEntry?.destination?.route==Destination.IMPORT.route) nav.popBackStack()
                    else open(Destination.IMPORT)
                }) {
                    nav.navigate(Destination.TIMETABLE.route) { popUpTo(Destination.HOME.route); launchSingleTop=true }
                }
            }
            screen(Destination.SEMESTERS) { SemesterManagementScreen(schedule,openImport) {open(Destination.IMPORT)} }
            screen(Destination.TIMETABLE_MANAGEMENT) {
                TimetableManagementScreen(
                    openImport, { open(Destination.SEMESTERS) },
                    { open(Destination.EDIT_TIMETABLE) },
                )
            }
            screen(Destination.EDIT_TIMETABLE) { SemesterManagementScreen(schedule,openImport) { open(Destination.IMPORT_PREVIEW) } }
            screen(Destination.LECTURE_DETAILS) {
                ScheduledDetails(schedule, lectureId, close = { nav.popBackStack() }) { id ->
                    if (attendance != null) SecondaryButton(stringResource(R.string.ui_attendance_details), { openRecord(id) })
                    val ui = currentReminders
                    if (ui != null) com.unimate.app.feature.reminder.ChangeIntentionButton(ui, id) {
                        reminderOccurrence = id
                        reminderNavigation = android.os.SystemClock.elapsedRealtimeNanos()
                        open(Destination.NOTIFICATION_CENTER)
                    }
                }
            }
            screen(Destination.RECORDS) {
                androidx.compose.runtime.key(recordLink) {
                    RecordsScreen(openRecord, currentAttendance, currentClock, recordLink, signatureRepository)
                }
            }
            screen(Destination.RECORD_DETAILS) { AttendanceRecordDetailsScreen(attendance, recordId, signatureRepository) }
            screen(Destination.REPORTS) {
                if (analytics == null) ReportsScreen({ open(Destination.CALCULATOR) })
                else androidx.compose.runtime.key(reportNonce) {
                    AnalyticsScreen(reportState,subject(reportSemester,reportModule),
                        { link -> recordLink=link; open(Destination.RECORDS) },
                        { term, key -> openTool(Destination.CALCULATOR,term,key) },
                        { term, key -> openTool(Destination.ATTENDANCE_TARGETS,term,key) },
                        { monthly -> reportScope.launch {
                            try { analytics.preferences.edit { it.copy(preferMonthlyTrend=monthly) } }
                            catch (e: java.io.IOException) { android.util.Log.w("UniMateReports","Could not save trend preference",e) }
                        } }, signatureModel = analytics, onExport = { open(Destination.EXPORT) })
                }
            }
            screen(Destination.CALCULATOR) {
                if (analytics == null) AttendanceCalculatorScreen()
                else SmartCalculator(reportState,toolSemester,subject(toolSemester,toolModule))
            }
            screen(Destination.ATTENDANCE_TARGETS) {
                if (analytics != null) AttendanceTargets(analytics,reportState,toolSemester,subject(toolSemester,toolModule))
            }
            screen(Destination.MORE) {
                MoreScreen({ open(Destination.SETTINGS) }, { open(Destination.WORKFLOW) }, { open(Destination.ABOUT) }, planned,
                    onPlanner = { plannerView = TaskView.All; open(Destination.ACADEMIC_PLANNER) },
                    onAssistant = { open(Destination.ASSISTANT) }, onWidgets = { open(Destination.WIDGETS) },
                    onImport = openImport, onSemesters = { open(Destination.SEMESTERS) },
                    onNotifications = {
                        reminderOccurrence = null
                        reminderNavigation = null
                        open(Destination.NOTIFICATION_CENTER)
                    },
                    onPrivacy = { open(Destination.PRIVACY) })
            }
            screen(Destination.ACADEMIC_PLANNER) {
                productivity?.let { app ->
                    val terms by app.scheduleRepository.semesters.collectAsStateWithLifecycle(emptyList())
                    AcademicPlanner(app.calendarRepository, terms, plannerView, { openTask("new") }, openTask)
                }
            }
            composable(TASK, arguments = listOf(navArgument("id") { type = NavType.StringType })) { taskEntry ->
                productivity?.let { app ->
                    val terms by app.scheduleRepository.semesters.collectAsStateWithLifecycle(emptyList())
                    val id = taskEntry.arguments?.getString("id")?.takeUnless { it == "new" }
                    AcademicTaskScreen(app.calendarRepository, terms, id, LocalDate.now(schedule.zone())) { nav.popBackStack() }
                }
            }
            screen(Destination.ASSISTANT) {
                productivity?.let { app ->
                    AssistantScreen({ app.studentSnapshots().first() }) { link ->
                        when (link) {
                            AssistantLink.Timetable -> {
                                todayRequest = android.os.SystemClock.elapsedRealtimeNanos()
                                open(Destination.TIMETABLE)
                            }
                            AssistantLink.Reports -> openReports()
                            AssistantLink.Calendar -> open(Destination.CALENDAR)
                            AssistantLink.Planner -> { plannerView = TaskView.All; open(Destination.ACADEMIC_PLANNER) }
                        }
                    }
                }
            }
            screen(Destination.WIDGETS) {
                WidgetsScreen()
            }
            screen(Destination.SETTINGS) {
                SettingsScreen(
                    currentPreferences.themeMode, currentSaveFailed, onThemeChange,
                    { open(Destination.LANGUAGE) }, { open(Destination.SEMESTERS) },
                    { open(Destination.TIMETABLE_MANAGEMENT) }, planned,
                    onNotifications = if (currentReminders != null) {{ open(Destination.NOTIFICATIONS) }} else null,
                    onAttendanceTargets = if (analytics != null) {{ openTool(Destination.ATTENDANCE_TARGETS,null,null) }} else null,
                    onPrivacy = { open(Destination.PRIVACY) }, onWidgets = { open(Destination.WIDGETS) },
                    onAbout = { open(Destination.ABOUT) }, onImport = openImport,
                    onPlanner = { plannerView = TaskView.All; open(Destination.ACADEMIC_PLANNER) },
                )
            }
            screen(Destination.NOTIFICATIONS) {
                val ui = currentReminders
                if (ui != null) ReminderSettings(ui) else NotificationsScreen(planned)
            }
            screen(Destination.NOTIFICATION_CENTER) {
                val ui = currentReminders
                if (ui == null) NotificationsScreen(planned)
                else androidx.compose.runtime.key(reminderNavigation) {
                    ReminderCenter(ui, reminderOccurrence, openDetails) { open(Destination.NOTIFICATIONS) }
                }
            }
            screen(Destination.LANGUAGE) { productivity?.let { LanguageScreen(it) } }
            screen(Destination.BACKUPS) { productivity?.let { BackupScreen(it) } }
            screen(Destination.EXPORT) { productivity?.let { ExportScreen(it, reportState) } }
            screen(Destination.PRIVACY) { productivity?.let { PrivacyScreen(it, onLockChanged) } }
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
