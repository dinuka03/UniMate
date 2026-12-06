package com.unimate.app.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.datastore.preferences.core.edit
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unimate.app.BuildConfig
import com.unimate.app.R
import com.unimate.app.domain.ThemeMode
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.InfoStrip
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SectionDivider
import com.unimate.app.ui.components.SettingsGroup
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.SupportingText

@Composable
fun MoreScreen(
    onSettings: () -> Unit,
    onWorkflow: () -> Unit,
    onAbout: () -> Unit,
    onPlanned: (PlannedFeature) -> Unit,
    onPlanner: () -> Unit,
    onAssistant: () -> Unit,
    onWidgets: () -> Unit,
) {
    ScreenContent {
        Panel {
            SettingsRow(stringResource(R.string.nav_settings), icon = R.drawable.ic_settings, onClick = onSettings)
            SettingsRow(stringResource(R.string.settings_about), icon = R.drawable.ic_info, onClick = onAbout)
        }
        SettingsGroup(stringResource(R.string.settings_tools)) {
            SettingsRow(stringResource(R.string.academic_planner), icon = R.drawable.ic_assignment, onClick = onPlanner)
            SettingsRow(stringResource(R.string.unimate_assistant), icon = R.drawable.ic_unimate_brand, onClick = onAssistant)
            SettingsRow(stringResource(R.string.home_widgets), icon = R.drawable.ic_home, onClick = onWidgets)
        }
        SettingsGroup(stringResource(R.string.settings_data)) {
            SettingsRow(stringResource(R.string.backup_title), icon = R.drawable.ic_file) { onPlanned(PlannedFeature.BACKUP) }
            SettingsRow(stringResource(R.string.export_title), icon = R.drawable.ic_reports) { onPlanned(PlannedFeature.EXPORTS) }
        }
        SettingsGroup(stringResource(R.string.settings_preview)) {
            SettingsRow(stringResource(R.string.lecture_preview), icon = R.drawable.ic_bell, onClick = onWorkflow)
        }
    }
}

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    saveFailed: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onLanguage: () -> Unit,
    onSemesters: () -> Unit,
    onTimetables: () -> Unit,
    onPlanned: (PlannedFeature) -> Unit,
    onNotifications: (() -> Unit)? = null,
    onAttendanceTargets: (() -> Unit)? = null,
    onPrivacy: () -> Unit = {},
    onWidgets: () -> Unit = {},
    onAbout: () -> Unit = {},
) {
    ScreenContent {
        Panel {
            SettingsRow(stringResource(R.string.privacy_title), icon = R.drawable.ic_settings, onClick = onPrivacy)
            SettingsRow(stringResource(R.string.backup_title), icon = R.drawable.ic_file) { onPlanned(PlannedFeature.BACKUP) }
            SettingsRow(stringResource(R.string.export_title), icon = R.drawable.ic_reports) { onPlanned(PlannedFeature.EXPORTS) }
            SettingsRow(stringResource(R.string.home_widgets), icon = R.drawable.ic_home, onClick = onWidgets)
            SettingsRow(stringResource(R.string.settings_about), icon = R.drawable.ic_info, onClick = onAbout)
        }
        SettingsGroup(stringResource(R.string.settings_appearance)) {
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    val label = when (mode) {
                        ThemeMode.SYSTEM -> R.string.theme_system
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.DARK -> R.string.theme_dark
                    }
                    RadioOption(stringResource(label), selected = mode == themeMode) { onThemeSelected(mode) }
                }
            }
            if (saveFailed) ErrorState(stringResource(R.string.theme_save_failed))
            SectionDivider()
            SettingsRow(
                stringResource(R.string.settings_language), icon = R.drawable.ic_settings, onClick = onLanguage,
            )
        }
        if (onNotifications == null) NotificationSettingsGroup(onPlanned)
        else Panel {
            SettingsRow(stringResource(R.string.settings_notifications), icon = R.drawable.ic_bell, onClick = onNotifications)
        }
        SettingsGroup(stringResource(R.string.settings_academic)) {
            SettingsRow(stringResource(R.string.settings_active_semester), icon = R.drawable.ic_calendar, onClick = onSemesters)
            SettingsRow(stringResource(R.string.student_group), icon = R.drawable.ic_calendar, onClick = onTimetables)
            if (onAttendanceTargets == null) PlannedRows(listOf(PlannedFeature.TARGET), R.drawable.ic_calendar, onPlanned)
            else SettingsRow(stringResource(R.string.reports_target), icon = R.drawable.ic_reports, onClick = onAttendanceTargets)
            SettingsRow(stringResource(R.string.semester_manage), icon = R.drawable.ic_calendar, onClick = onSemesters)
            SettingsRow(stringResource(R.string.timetable_manage), icon = R.drawable.ic_settings, onClick = onTimetables)
        }
    }
}

@Composable
fun NotificationsScreen(onPlanned: (PlannedFeature) -> Unit) {
    ScreenContent { NotificationSettingsGroup(onPlanned) }
}

@Composable
private fun NotificationSettingsGroup(onPlanned: (PlannedFeature) -> Unit) {
    SettingsGroup(stringResource(R.string.settings_notifications)) {
        PlannedRows(
            listOf(
                PlannedFeature.MORNING_TIME, PlannedFeature.PRE_LECTURE, PlannedFeature.REPEAT,
                PlannedFeature.MAX_REPEATS, PlannedFeature.UNTIL_CONFIRMED, PlannedFeature.SNOOZE,
                PlannedFeature.QUIET_HOURS, PlannedFeature.DAILY_SUMMARY, PlannedFeature.WARNINGS,
            ),
            R.drawable.ic_bell, onPlanned,
        )
    }
}

@Composable
private fun PlannedRows(features: List<PlannedFeature>, icon: Int, onPlanned: (PlannedFeature) -> Unit) {
    features.forEach { feature ->
        SettingsRow(stringResource(feature.label), stringResource(R.string.planned), icon) { onPlanned(feature) }
    }
}

@Composable
private fun RadioOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun LanguageScreen(app: UniMateApplication) {
    val prefs by app.userPreferences.data.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    ScreenContent {
        Panel {
            for ((code, label) in listOf("" to R.string.language_system,
                "en" to R.string.settings_language_english, "si" to R.string.settings_language_sinhala)) {
                RadioOption(stringResource(label), prefs?.get(appLanguage).orEmpty() == code) {
                    scope.launch { app.userPreferences.edit { it[appLanguage] = code } }
                }
            }
        }
        SupportingText(stringResource(R.string.language_coverage))
    }
}

@Composable
fun PlannedFeatureScreen(feature: PlannedFeature) {
    ScreenContent {
        InfoStrip(stringResource(feature.note))
        if (feature == PlannedFeature.REPEAT) {
            Panel {
                SupportingText(stringResource(R.string.settings_repeat_30))
                SupportingText(stringResource(R.string.settings_repeat_60))
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val uri = LocalUriHandler.current
    ScreenContent {
        Panel {
            Image(painterResource(R.drawable.ic_unimate_brand), null, Modifier.size(64.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            SupportingText(stringResource(R.string.app_tagline))
            SupportingText(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
            SupportingText(stringResource(R.string.about_privacy))
            SupportingText(stringResource(R.string.about_phase8))
            SettingsRow(stringResource(R.string.about_source), icon = R.drawable.ic_info) {
                runCatching { uri.openUri("https://github.com/dinuka03/UniMate") }
            }
        }
    }
}
