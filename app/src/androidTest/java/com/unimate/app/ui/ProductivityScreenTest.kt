package com.unimate.app.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.feature.productivity.AssistantScreen
import com.unimate.app.feature.productivity.StudentSnapshot
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test

class ProductivityScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun offlineAssistantShowsLocalEmptyStateAndClearsConversation() {
        compose.setContent {
            UniMateTheme(true) {
                AssistantScreen({ StudentSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), AnalyticsSettings()) }) {}
            }
        }
        compose.onNodeWithText("Offline").assertExists()
        compose.onNodeWithText("What is my next lecture?").performClick()
        compose.onNodeWithText("No active semester.", substring = true).assertExists()
        compose.onNodeWithText("Open Timetable").assertExists()
        compose.onNodeWithText("Clear chat").performClick()
        compose.onNodeWithText("No active semester.", substring = true).assertDoesNotExist()
    }
}
