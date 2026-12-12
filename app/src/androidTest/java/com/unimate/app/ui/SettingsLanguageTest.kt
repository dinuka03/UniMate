package com.unimate.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.R
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.feature.productivity.AssistantLink
import com.unimate.app.feature.productivity.StudentSnapshot
import com.unimate.app.feature.productivity.answerQuestion
import com.unimate.app.feature.settings.localized
import com.unimate.app.ui.components.friendlyDate
import com.unimate.app.ui.navigation.PrimaryNavigation
import com.unimate.app.ui.navigation.primaryDestinations
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class SettingsLanguageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun plannerCountUsesLocaleAndQuantity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val english = context.localized("en").resources
        val sinhala = context.localized("si").resources
        assertEquals("1 open academic task", english.getQuantityString(R.plurals.planner_open_tasks, 1, 1))
        assertEquals("2 open academic tasks", english.getQuantityString(R.plurals.planner_open_tasks, 2, 2))
        assertTrue(sinhala.getQuantityString(R.plurals.planner_open_tasks, 0, 0).any { it in '\u0d80'..'\u0dff' })
        assertSame(context, context.localized(null))
    }

    @Test fun sinhalaAssistantSuggestionsResolveToTheirDestinations() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.localized("si").resources
        val snapshot = StudentSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), AnalyticsSettings())
        val suggestions = mapOf(
            R.string.assistant_next_lecture to AssistantLink.Timetable,
            R.string.assistant_overall_attendance to AssistantLink.Reports,
            R.string.assistant_next_exam to AssistantLink.Planner,
            R.string.assistant_overdue_tasks to AssistantLink.Planner,
            R.string.assistant_tomorrow_events to AssistantLink.Calendar,
        )
        suggestions.forEach { (resource, destination) ->
            val question = resources.getString(resource)
            val answer = answerQuestion(question, snapshot, 1_800_000_000_000L, sinhala = true)
            assertEquals(question, destination, answer.link)
            assertTrue(question, answer.text.any { it in '\u0d80'..'\u0dff' })
        }
    }

    @Test fun SinhalaConfigurationSelectsTranslatedSettingsResources() {
        compose.setContent {
            val context = LocalContext.current.localized("si")
            CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides context.resources.configuration) {
                UniMateTheme(false) { Text(stringResource(R.string.backup_title)) }
            }
        }
        compose.onNodeWithText("උපස්ථ සහ ප්‍රතිසාධනය").assertExists()
    }

    @Test fun compactSinhalaNavigationFitsAtDefaultScale() {
        val sinhala = InstrumentationRegistry.getInstrumentation().targetContext.localized("si")
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalContext provides sinhala,
                LocalConfiguration provides sinhala.resources.configuration,
                LocalDensity provides Density(density.density, 1f),
            ) {
                UniMateTheme(false) {
                    Box(Modifier.width(320.dp)) { PrimaryNavigation(selected = null) {} }
                }
            }
        }
        val destinations = primaryDestinations.map { destination ->
            compose.onNodeWithText(sinhala.getString(destination.label)).assertIsDisplayed()
            compose.onNodeWithTag("primary:${destination.name}").assertHasClickAction()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        assertTrue(destinations.last().getUnclippedBoundsInRoot().top > destinations.first().getUnclippedBoundsInRoot().top)
    }

    @Test fun appLanguageOverridesOrFollowsConfiguredSystemLocaleForDates() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val systemSinhala = base.createConfigurationContext(Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("si-LK"))
        })
        val date = LocalDate.of(2026, 12, 12)
        compose.setContent {
            val contexts = listOf(systemSinhala.localized("en"), systemSinhala.localized("si"), systemSinhala.localized(null))
            androidx.compose.foundation.layout.Column {
                contexts.forEachIndexed { index, context ->
                    CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides context.resources.configuration) {
                        Text("$index · ${friendlyDate(date)}")
                    }
                }
            }
        }
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
        listOf("en", "si", "si-LK").forEachIndexed { index, tag ->
            val label = formatter.withLocale(Locale.forLanguageTag(tag)).format(date)
            compose.onNodeWithText("$index · $label").assertIsDisplayed()
        }
    }
}
