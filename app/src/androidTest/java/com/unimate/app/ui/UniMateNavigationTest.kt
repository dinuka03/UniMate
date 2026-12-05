package com.unimate.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.R
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.domain.ThemeMode
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.ui.navigation.UniMateNavHost
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test

class UniMateNavigationTest {
    @get:Rule val compose = createComposeRule()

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
        node(R.string.calendar_title).performScrollTo().performClick()
        node(R.string.calendar_no_lectures).performScrollTo().assertExists()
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

    private fun showApp(onboarded: Boolean = true) {
        compose.setContent {
            var preferences by remember { mutableStateOf(AppPreferences(onboarded = onboarded)) }
            UniMateTheme(darkTheme = preferences.themeMode == ThemeMode.DARK) {
                UniMateNavHost(
                    home = HomeUiState.Ready(emptyList()),
                    preferences = preferences,
                    saveFailed = false,
                    onThemeChange = { preferences = preferences.copy(themeMode = it) },
                    onOnboardingComplete = { preferences = preferences.copy(onboarded = true) },
                )
            }
        }
    }

    private fun node(id: Int) = compose.onNodeWithText(text(id))
    private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    private fun back() = compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
}
