package com.unimate.app.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import com.unimate.app.MainActivity
import com.unimate.app.R
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import com.unimate.app.feature.settings.appLanguage
import com.unimate.app.feature.settings.localized
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class LocalizedDocumentRouteTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun sinhalaExportRouteRegistersTheDocumentPicker() {
        val app = compose.activity.application as UniMateApplication
        val strings = app.localized("si")
        val previousLanguage = runBlocking { app.userPreferences.data.first()[appLanguage] }
        try {
            val onboarded = runBlocking {
                app.userPreferences.edit { it[appLanguage] = "si" }
                app.settingsRepository.settings.first().onboarded
            }
            if (!onboarded) {
                val getStarted = strings.getString(R.string.action_get_started)
                compose.waitUntil(15_000) { compose.onAllNodesWithText(getStarted).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(getStarted).performScrollTo().performClick()
                compose.onNodeWithText(strings.getString(R.string.import_heading)).assertExists()
                compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            }

            compose.onNodeWithTag("primary:MORE").performClick()
            compose.onNodeWithText(strings.getString(R.string.export_title)).performScrollTo().performClick()
            compose.onNodeWithText(strings.getString(R.string.save_report)).performScrollTo().assertExists()
        } finally {
            runBlocking {
                app.userPreferences.edit { preferences ->
                    if (previousLanguage == null) preferences.remove(appLanguage)
                    else preferences[appLanguage] = previousLanguage
                }
            }
        }
    }
}
