package com.unimate.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.R
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.data.repository.AnalyticsPreferences
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.domain.calendar.EventDetails
import com.unimate.app.domain.calendar.EventCategory
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Candidate
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.feature.attendance.AttendanceViewModel
import com.unimate.app.feature.reports.AnalyticsViewModel
import com.unimate.app.feature.reminder.AndroidReminders
import com.unimate.app.feature.reminder.ReminderEngine
import com.unimate.app.feature.reminder.ReminderPlatform
import com.unimate.app.feature.reminder.ReminderUi
import com.unimate.app.feature.reminder.ReminderCenter
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.flowOf
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import com.unimate.app.domain.timetable.Delivery
import com.unimate.app.domain.timetable.Kind
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.calendar.CalendarViewModel
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.feature.settings.localized
import com.unimate.app.ui.navigation.UniMateNavHost
import com.unimate.app.ui.navigation.PrimaryNavigation
import com.unimate.app.ui.navigation.primaryDestinations
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test
import org.junit.After
import org.junit.Assert.assertTrue
import android.graphics.Bitmap

class UniMateNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()

    @After
    fun closeDatabase() = database.close()

    @Test fun homeAndCalendarReflectMovedAndCancelledSession() {
        val repository = ScheduleRepository(database, CalendarRepository(database))
        val day = LocalDate.now().plusDays(1)
        val rule = SessionRule(code = "QA1234", weekday = day.dayOfWeek.value, start = "09:00", end = "10:00")
        val item = runBlocking {
            val id = repository.activate(ScheduleDraft(name = "QA schedule", start = day.toString(),
                end = day.plusDays(1).toString(), rules = listOf(rule)))
            repository.schedule(id).first().single()
        }
        showApp()
        compose.waitUntil(10000) { compose.onAllNodesWithText(rule.code).fetchSemanticsNodes().isNotEmpty() }
        runBlocking { repository.override(item, day.plusDays(1), "13:00", "14:00", item.mode, false, "QA moved") }
        compose.waitUntil(10000) { compose.onAllNodesWithText("13:00–14:00").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("primary:CALENDAR").performClick()
        node(R.string.cal_tab_events).performClick()
        compose.onNodeWithTag("calendar:content").performScrollToNode(hasText("QA moved"))
        runBlocking { repository.override(item, day.plusDays(1), "13:00", "14:00", item.mode, true, "QA cancelled") }
        compose.waitUntil(10000) { compose.onAllNodesWithText("QA cancelled").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("primary:HOME").performClick()
        node(R.string.home_today_lectures).assertExists()
        compose.onNodeWithText(rule.code).assertDoesNotExist()
    }

    @Test
    fun getStartedOpensImportAndBackOpensHome() {
        showApp(onboarded = false)
        node(R.string.app_tagline).assertExists()
        node(R.string.action_get_started).performScrollTo().performClick()
        node(R.string.import_heading).assertExists()
        back()
        node(R.string.home_today_lectures).assertExists()
    }

    @Test
    fun bottomTabsKeepTimetableSelectionAndOfferBackFromCalendar() {
        showApp()
        node(R.string.nav_timetable).performClick()
        node(R.string.timetable_day).performClick()
        node(R.string.cal_open_calendar).performScrollTo().performClick()
        compose.onNodeWithTag("primary:CALENDAR").assertIsSelected()
        compose.onNodeWithTag("calendar:content").performScrollToNode(hasText(text(R.string.cal_no_day_events)))
        back()
        node(R.string.nav_records).performClick()
        node(R.string.records_by_subject).assertExists()
        node(R.string.nav_reports).performClick()
        node(R.string.reports_overview).assertExists()
        node(R.string.nav_more).performClick()
        node(R.string.settings_tools).assertExists()
        node(R.string.nav_timetable).performClick()
        node(R.string.timetable_day).assertIsSelected()
    }

    @Test
    fun compactNavigationFitsSixTouchTargetsAndShowsUnavailableHolidayData() {
        showApp(width = 280.dp)
        primaryDestinations.forEach { destination ->
            compose.onNodeWithTag("primary:${destination.name}")
                .assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("primary:CALENDAR").performClick().assertIsSelected()
        node(R.string.cal_tab_holidays).performClick()
        val unavailable = context.getString(R.string.cal_year_unavailable, java.time.LocalDate.now().year)
        compose.onNodeWithTag("calendar:content").performScrollToNode(hasText(unavailable))
    }

    @Test
    fun navigationUsesTwoRowsAt130PercentFontScale() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.30f)) {
                UniMateTheme(false) {
                    Box(Modifier.width(320.dp)) { PrimaryNavigation(selected = null) {} }
                }
            }
        }
        val first = compose.onNodeWithTag("primary:${primaryDestinations.first().name}")
        val last = compose.onNodeWithTag("primary:${primaryDestinations.last().name}")
        first.assertWidthIsAtLeast(48.dp)
        last.assertWidthIsAtLeast(48.dp)
        assertTrue(last.getUnclippedBoundsInRoot().top > first.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun cancellationAndAbsenceQuestionsUseDifferentReasons() {
        showApp()
        node(R.string.nav_more).performClick()
        node(R.string.lecture_preview).performScrollTo().performClick()
        node(R.string.lecture_reminder).performClick()
        node(R.string.lecture_no_off).performClick()
        node(R.string.reason_public_holiday).assertExists()
        node(R.string.reason_sick).assertDoesNotExist()
        back()
        node(R.string.lecture_yes_on).performClick()
        node(R.string.lecture_no_intent).performClick()
        node(R.string.reason_sick).assertExists()
        node(R.string.reason_public_holiday).assertDoesNotExist()
    }

    @Test
    fun appearanceSelectionKeepsSettingsUsableInDarkTheme() {
        showApp()
        compose.onNodeWithContentDescription(text(R.string.nav_settings)).performClick()
        node(R.string.theme_dark).performClick()
        node(R.string.theme_dark).assertIsSelected()
        node(R.string.theme_light).assertHasClickAction()
        back()
        node(R.string.home_today_lectures).assertExists()
    }

    @Test fun dashboardAndTimetableLight() = verifyRedesignedScreens(ThemeMode.LIGHT)

    @Test fun dashboardAndTimetableDark() = verifyRedesignedScreens(ThemeMode.DARK)

    @Test fun remainingFeatureRoutesLight() = verifyRemainingFeatureRoutes(ThemeMode.LIGHT)

    @Test fun remainingFeatureRoutesDark() = verifyRemainingFeatureRoutes(ThemeMode.DARK)

    private fun verifyRemainingFeatureRoutes(theme: ThemeMode) {
        showApp(theme = theme, showTools = true)
        compose.onNodeWithTag("primary:MORE").performClick()
        capture("more", theme)
        fun openFromMore(query: String, route: Int, heading: Int) {
            node(R.string.menu_search).performScrollTo().performTextReplacement(query)
            compose.onNode(hasText(text(route)) and !hasSetTextAction()).performScrollTo().performClick()
            node(heading).assertExists()
        }
        openFromMore("Backup", R.string.backup_title, R.string.create_backup)
        capture("backup", theme)
        back()
        openFromMore("Privacy", R.string.privacy_title, R.string.lock_title)
        node(R.string.security_device_fallback).assertExists()
        capture("security", theme)
        back()
        openFromMore("Planner", R.string.academic_planner, R.string.planner_add_task)
        capture("planner", theme)
        back()
        openFromMore("Assistant", R.string.unimate_assistant, R.string.assistant_offline)
        capture("assistant", theme)
        back()
        openFromMore("Widgets", R.string.home_widgets, R.string.widget_next)
        back()
        openFromMore("Settings", R.string.nav_settings, R.string.settings_appearance)
        capture("settings", theme)
        node(R.string.menu_search).performTextReplacement("Language")
        node(R.string.settings_language).assertHasClickAction()
        node(R.string.theme_light).assertDoesNotExist()
    }

    @Test fun sinhalaSettingsSearchAt130Percent() {
        val sinhala = context.localized("si")
        showApp(width = 320.dp, sinhala = true, showTools = true)
        compose.onNodeWithTag("primary:MORE").performClick()
        fun localized(id: Int) = compose.onNodeWithText(sinhala.getString(id))
        val term = sinhala.getString(R.string.semester_manage)
        localized(R.string.menu_search).performTextReplacement(term)
        compose.onNode(hasText(term) and !hasSetTextAction()).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        localized(R.string.backup_title).assertDoesNotExist()
    }

    @Test fun independentConfirmationLight() = verifyIndependentConfirmation(ThemeMode.LIGHT)

    @Test fun independentConfirmationDark() = verifyIndependentConfirmation(ThemeMode.DARK)

    private fun verifyIndependentConfirmation(theme: ThemeMode) {
        val clock = Clock.fixed(Instant.parse("2030-01-07T10:00:00Z"), ZoneOffset.UTC)
        val date = LocalDate.now(clock)
        val calendar = CalendarRepository(database)
        val schedule = ScheduleRepository(database, calendar, clock)
        val platform = object : ReminderPlatform {
            override fun allowed() = true
            override fun schedule(at: Long?) = Unit
            override fun post(candidate: Candidate, attempt: Long, repeating: Boolean, silent: Boolean) = true
            override fun dismiss(key: String) = Unit
        }
        val engine = ReminderEngine(database, schedule, calendar, NoticePreferences(context), platform, clock,
            flowOf(NoticeSettings(before = false, morning = false, quiet = false)))
        val term = runBlocking {
            schedule.activate(ScheduleDraft(name = "Confirmation fixture", start = date.toString(), end = date.toString(),
                zone = "UTC", rules = listOf(SessionRule(code = "CS204", title = "Data Structures",
                    weekday = date.dayOfWeek.value, start = "09:00", end = "10:00"))))
        }
        runBlocking { engine.refresh(deliver = true) }
        val occurrence = checkNotNull(engine.overview.value.queue.single { it.combined }.lecture).id
        val ui = ReminderUi(engine, AndroidReminders(context), 0)
        compose.setContent {
            UniMateTheme(theme == ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize()) { ReminderCenter(ui, occurrence, {}, {}) }
            }
        }
        node(R.string.qa_yes).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.stat_attended)).fetchSemanticsNodes().isNotEmpty() }
        node(R.string.signature_yes).assertHasClickAction()
        node(R.string.signature_no).assertHasClickAction()
        capture("confirmation", theme)
        node(R.string.stat_attended).performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(text(R.string.signature_no)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(text(R.string.stat_attended)).fetchSemanticsNodes().isEmpty()
        }
        node(R.string.signature_no).performSemanticsAction(SemanticsActions.OnClick) { check(it()) }
        val signatures = SignatureRepository(database, schedule)
        compose.waitUntil(10_000) {
            runBlocking { signatures.record(term, occurrence, clock.millis())?.status == SignatureStatus.NOT_SIGNED } ||
                compose.onAllNodesWithText(text(R.string.signature_confirmation_failed)).fetchSemanticsNodes().isNotEmpty()
        }
        node(R.string.signature_confirmation_failed).assertDoesNotExist()
        runBlocking {
            assertTrue(database.reminderDao().response(occurrence)?.answers?.actual == "yes")
            assertTrue(signatures.record(term, occurrence, clock.millis())?.status == SignatureStatus.NOT_SIGNED)
        }
    }

    @Test fun calendarRecordsAndReportsLight() = verifyCalendarRecordsAndReports(ThemeMode.LIGHT)

    @Test fun calendarRecordsAndReportsDark() = verifyCalendarRecordsAndReports(ThemeMode.DARK)

    @Test fun compactSinhalaCalendarRecordsAndReportsAt130Percent() {
        val sinhala = context.localized("si")
        showApp(width = 320.dp, sinhala = true, showReports = true)
        fun localized(id: Int) = compose.onNodeWithText(sinhala.getString(id))
        compose.onNodeWithTag("primary:CALENDAR").performClick()
        localized(R.string.cal_today).assertHasClickAction()
        compose.onNodeWithTag("primary:RECORDS").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText(sinhala.getString(R.string.qa_search_attendance)).fetchSemanticsNodes().isNotEmpty()
        }
        localized(R.string.records_filters).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("primary:REPORTS").performClick()
        localized(R.string.signature_analytics_tab).performClick().assertIsSelected()
        localized(R.string.export_title).assertHasClickAction()
    }

    private fun verifyCalendarRecordsAndReports(theme: ThemeMode) {
        val today = LocalDate.now()
        val previous = today.minusDays(1)
        val calendar = CalendarRepository(database)
        val schedule = ScheduleRepository(database, calendar)
        val attendance = AttendanceRepository(database, schedule)
        val signatures = SignatureRepository(database, schedule)
        runBlocking {
            val id = schedule.activate(ScheduleDraft(name = "Semester 2", start = previous.toString(),
                end = today.plusDays(7).toString(), rules = listOf(
                    SessionRule(code = "CS 204", title = "Data Structures", weekday = previous.dayOfWeek.value,
                        start = "09:00", end = "10:00", kind = Kind.Lecture),
                    SessionRule(code = "CS 215", title = "Networks", weekday = previous.dayOfWeek.value,
                        start = "11:00", end = "12:00", kind = Kind.Lab),
                    SessionRule(code = "MA 210", title = "Mathematics", weekday = today.dayOfWeek.value,
                        start = "15:00", end = "16:00", kind = Kind.Tutorial),
                )))
            val past = attendance.records.first().filter { it.day == previous }
            val now = System.currentTimeMillis()
            past.forEach { record ->
                val attended = record.slot.code == "CS 204"
                database.reminderDao().saveResponse(LectureResponse(record.id, record.slot.timing,
                    Answers(availability = "on", actual = if (attended) "yes" else "no"), now))
                val signature = checkNotNull(signatures.record(id, record.id, now))
                check(signatures.save(signature, if (attended) SignatureStatus.NOT_SIGNED else SignatureStatus.SIGNED, now))
            }
            attendance.reconcileLegacy()
            calendar.save(EventDetails("Project meeting", today))
            calendar.save(EventDetails("University holiday", today.plusDays(2), category = EventCategory.UNIVERSITY_HOLIDAY))
        }
        showApp(theme = theme, showReports = true)
        compose.onNodeWithTag("primary:CALENDAR").performClick()
        node(R.string.cal_today).performClick()
        compose.onNodeWithTag("calendar:content").performScrollToNode(hasText("Project meeting"))
        capture("calendar", theme)
        compose.onNodeWithContentDescription(text(R.string.cal_search)).performClick()
        node(R.string.cal_search).assertExists()

        compose.onNodeWithTag("primary:RECORDS").performClick()
        val signature = context.getString(R.string.record_signature_value, text(R.string.signature_not_signed))
        val search = node(R.string.qa_search_attendance)
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text(R.string.qa_search_attendance)).fetchSemanticsNodes().isNotEmpty() }
        search.performTextReplacement("Data Structures")
        val records = compose.onNode(hasScrollToIndexAction())
        val signatureRow = hasText(signature) and hasText(text(R.string.stat_attended)) and hasClickAction()
        compose.waitUntil(15_000) {
            runCatching { records.performScrollToNode(signatureRow) }.isSuccess
        }
        capture("records", theme)
        // The search layout can shift before the screenshot finishes. Reacquire the lazy row before tapping.
        compose.waitUntil(15_000) {
            runCatching { records.performScrollToNode(signatureRow) }.isSuccess
        }
        compose.onNode(signatureRow).assertIsDisplayed().performClick()
        node(R.string.qa_response_and_correction_history).performScrollTo().assertExists()
        back()

        compose.onNodeWithTag("primary:REPORTS").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("50%").fetchSemanticsNodes().isNotEmpty() }
        node(R.string.export_title).assertExists()
        capture("reports", theme)
        node(R.string.signature_analytics_tab).performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText(text(R.string.signature_confirmed_count)).fetchSemanticsNodes().isNotEmpty()
        }
        capture("signatures", theme)
    }

    @Test fun compactSinhalaDashboardAndTimetableAt130Percent() {
        val sinhala = context.localized("si")
        showApp(width = 320.dp, showTools = true, sinhala = true)
        fun localized(id: Int) = compose.onNodeWithText(sinhala.getString(id))
        localized(R.string.action_import).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        localized(R.string.backup_title).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("primary:TIMETABLE").performClick()
        localized(R.string.semester_manage).assertHasClickAction().assertHeightIsAtLeast(48.dp)
        localized(R.string.timetable_day).performClick().assertIsSelected()
        localized(R.string.calendar_no_lectures).assertExists()
    }

    private fun verifyRedesignedScreens(theme: ThemeMode) {
        val repository = ScheduleRepository(database, CalendarRepository(database))
        val today = LocalDate.now()
        val rules = listOf(
            SessionRule(code = "CS 204", title = "Data Structures", weekday = today.dayOfWeek.value,
                start = "09:00", end = "10:30", room = "Lab B2", mode = Delivery.Physical, kind = Kind.Lab),
            SessionRule(code = "MA 210", title = "Discrete Mathematics", weekday = today.dayOfWeek.value,
                start = "19:00", end = "20:00", mode = Delivery.Online, kind = Kind.Lecture),
            SessionRule(code = "CS 215", title = "Computer Networks", weekday = today.plusDays(1).dayOfWeek.value,
                start = "09:00", end = "10:00", room = "Room 204", mode = Delivery.Physical, kind = Kind.Lecture),
        )
        runBlocking {
            repository.activate(ScheduleDraft(name = "Semester 1", start = today.minusWeeks(8).toString(),
                end = today.minusWeeks(1).toString(), rules = rules))
            val semester = repository.activate(ScheduleDraft(name = "Semester 2", start = today.toString(),
                end = today.plusDays(1).toString(), rules = rules))
            val cancelled = repository.schedule(semester).first().single { it.rule.code == "CS 204" }
            repository.override(cancelled, today, "09:00", "10:30", Delivery.Physical, true, "")
        }
        showApp(theme = theme, showTools = true)
        compose.waitUntil(10000) { compose.onAllNodesWithText("Semester 2").fetchSemanticsNodes().isNotEmpty() }
        node(R.string.home_next_lecture).assertIsDisplayed()
        node(R.string.home_attendance_today).assertExists()
        node(R.string.academic_planner).assertHasClickAction()
        node(R.string.backup_title).assertExists()
        capture("home", theme)
        node(R.string.academic_planner).performScrollTo().performClick()
        node(R.string.academic_planner).assertExists()
        back()
        node(R.string.backup_title).performScrollTo().performClick()
        node(R.string.create_backup).assertExists()
        back()
        node(R.string.action_import).performScrollTo().performClick()
        node(R.string.import_heading).assertExists()
        back()
        compose.onNodeWithTag("primary:TIMETABLE").performClick()
        node(R.string.semester_manage).assertIsDisplayed()
        node(R.string.action_import).assertIsDisplayed()
        capture("timetable-week", theme)
        node(R.string.timetable_day).performClick()
        compose.onNodeWithText("CS 204 · Data Structures").performScrollTo().assertIsDisplayed()
        node(R.string.stat_cancelled).assertExists()
        capture("timetable-day", theme)
        node(R.string.semester_manage).performScrollTo().performClick()
        node(R.string.qa_select_active_semester).performScrollTo().performClick()
        back()
        compose.waitUntil(10000) { compose.onAllNodesWithText("Semester 1").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(screen: String, theme: ThemeMode) {
        compose.waitForIdle()
        val screenshot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        try {
            context.cacheDir.resolve("$screen-${theme.name.lowercase()}.png").outputStream().use {
                check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            screenshot.recycle()
        }
    }

    private fun showApp(
        onboarded: Boolean = true,
        width: Dp? = null,
        theme: ThemeMode = ThemeMode.SYSTEM,
        showTools: Boolean = false,
        sinhala: Boolean = false,
        showReports: Boolean = false,
    ) {
        val calendar = CalendarRepository(database)
        val repository = ScheduleRepository(database, calendar)
        val model = CalendarViewModel(calendar) { emptyList() }
        val schedule = com.unimate.app.feature.timetable.ScheduleViewModel(repository)
        val attendance = AttendanceRepository(database, repository)
        val signatures = SignatureRepository(database, repository).takeIf { showReports }
        val attendanceModel = if (showReports) AttendanceViewModel(attendance) else null
        val analytics = if (showReports) AnalyticsViewModel(attendance, repository, calendar, AnalyticsPreferences(context), signatures) else null
        compose.setContent {
            var preferences by remember { mutableStateOf(AppPreferences(onboarded = onboarded, themeMode = theme)) }
            val localContext = if (sinhala) remember { context.localized("si") } else LocalContext.current
            val configuration = if (sinhala) localContext.resources.configuration else LocalConfiguration.current
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalContext provides localContext,
                LocalConfiguration provides configuration,
                LocalDensity provides if (sinhala) Density(density.density, 1.30f) else density,
            ) { UniMateTheme(darkTheme = preferences.themeMode == ThemeMode.DARK) {
                Box(if (width == null) Modifier else Modifier.width(width)) {
                    UniMateNavHost(
                    home = HomeUiState.Ready(emptyList()),
                    preferences = preferences,
                    calendar = model,
                    schedule = schedule,
                    attendance = attendanceModel,
                    analytics = analytics,
                    signatureRepository = signatures,
                    productivity = if (showTools) context.applicationContext as UniMateApplication else null,
                    saveFailed = false,
                    onThemeChange = { preferences = preferences.copy(themeMode = it) },
                    onOnboardingComplete = { preferences = preferences.copy(onboarded = true) },
                    )
                }
            } }
        }
    }

    private fun node(id: Int) = compose.onNodeWithText(text(id))
    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun back() = compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
}
