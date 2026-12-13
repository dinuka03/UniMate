package com.unimate.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.R
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.calendar.CalendarViewModel
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.ui.navigation.UniMateNavHost
import com.unimate.app.ui.navigation.PrimaryNavigation
import com.unimate.app.ui.navigation.primaryDestinations
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test
import org.junit.After
import org.junit.Assert.assertTrue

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

    private fun showApp(onboarded: Boolean = true, width: Dp? = null) {
        val model = CalendarViewModel(CalendarRepository(database)) { emptyList() }
        val schedule = com.unimate.app.feature.timetable.ScheduleViewModel(com.unimate.app.data.repository.ScheduleRepository(database,CalendarRepository(database)))
        compose.setContent {
            var preferences by remember { mutableStateOf(AppPreferences(onboarded = onboarded)) }
            UniMateTheme(darkTheme = preferences.themeMode == ThemeMode.DARK) {
                Box(if (width == null) Modifier else Modifier.width(width)) {
                    UniMateNavHost(
                    home = HomeUiState.Ready(emptyList()),
                    preferences = preferences,
                    calendar = model,
                    schedule = schedule,
                    saveFailed = false,
                    onThemeChange = { preferences = preferences.copy(themeMode = it) },
                    onOnboardingComplete = { preferences = preferences.copy(onboarded = true) },
                    )
                }
            }
        }
    }

    private fun node(id: Int) = compose.onNodeWithText(text(id))
    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun back() = compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
}
