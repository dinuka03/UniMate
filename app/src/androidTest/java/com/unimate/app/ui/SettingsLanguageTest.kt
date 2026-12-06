package com.unimate.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.unimate.app.R
import com.unimate.app.feature.settings.localized
import com.unimate.app.ui.theme.UniMateTheme
import org.junit.Rule
import org.junit.Test

class SettingsLanguageTest {
    @get:Rule val compose = createComposeRule()

    @Test fun SinhalaConfigurationSelectsTranslatedSettingsResources() {
        compose.setContent {
            val context = LocalContext.current.localized("si")
            CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides context.resources.configuration) {
                UniMateTheme(false) { Text(stringResource(R.string.backup_title)) }
            }
        }
        compose.onNodeWithText("උපස්ථ සහ ප්‍රතිසාධනය").assertExists()
    }
}
