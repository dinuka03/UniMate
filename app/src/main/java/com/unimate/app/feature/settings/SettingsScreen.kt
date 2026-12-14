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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SettingsGroup
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.UniIcon

private data class MenuEntry(val label: Int, val icon: Int, val action: () -> Unit)

@Composable
private fun MenuSearch(query: String, onQuery: (String) -> Unit) {
    OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.menu_search)) },
        leadingIcon = { UniIcon(R.drawable.ic_search) })
}

private val menuWordSeparator = Regex("\\s+")

private fun matchesMenu(query: String, text: String): Boolean =
    query.trim().split(menuWordSeparator).all { text.contains(it, ignoreCase = true) }

@Composable
private fun MenuGroups(groups: List<Pair<Int, List<MenuEntry>>>, query: String, showEmpty: Boolean = true) {
    var found = false
    groups.forEach { (group, entries) ->
        val title = stringResource(group)
        val visible = entries.filter { entry ->
            val related = when (entry.label) {
                R.string.privacy_title -> listOf(R.string.lock_pin, R.string.lock_device,
                    R.string.hide_notification_details, R.string.hide_widget_details)
                R.string.notification_center, R.string.settings_notifications -> listOf(
                    PlannedFeature.REPEAT.label, PlannedFeature.SNOOZE.label, PlannedFeature.QUIET_HOURS.label,
                )
                else -> emptyList()
            }
            val keywords = related.map { stringResource(it) }.joinToString(" ")
            matchesMenu(query, "$title ${stringResource(entry.label)} $keywords")
        }
        if (visible.isNotEmpty()) {
            found = true
            if (entries.none { it.label == group }) SectionHeader(title)
            Panel(compact = true) {
                visible.forEach { entry ->
                    SettingsRow(stringResource(entry.label), icon = entry.icon, onClick = entry.action)
                }
            }
        }
    }
    if (!found && showEmpty) SupportingText(stringResource(R.string.cal_no_matches))
}

@Composable
fun MoreScreen(
    onSettings: () -> Unit,
    onWorkflow: () -> Unit,
    onAbout: () -> Unit,
    onPlanned: (PlannedFeature) -> Unit,
    onPlanner: () -> Unit,
    onAssistant: () -> Unit,
    onWidgets: () -> Unit,
    onImport: () -> Unit,
    onSemesters: () -> Unit,
    onNotifications: () -> Unit,
    onPrivacy: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    ScreenContent(compact = true) {
        MenuSearch(query) { query = it }
        MenuGroups(listOf(
            R.string.settings_academic to listOf(
                MenuEntry(R.string.action_import, R.drawable.ic_upload, onImport),
                MenuEntry(R.string.semester_manage, R.drawable.ic_calendar, onSemesters),
                MenuEntry(R.string.notification_center, R.drawable.ic_bell, onNotifications),
            ),
            R.string.settings_tools to listOf(
                MenuEntry(R.string.academic_planner, R.drawable.ic_assignment, onPlanner),
                MenuEntry(R.string.unimate_assistant, R.drawable.ic_quiz, onAssistant),
                MenuEntry(R.string.home_widgets, R.drawable.ic_month_grid, onWidgets),
            ),
            R.string.settings_data to listOf(
                MenuEntry(R.string.backup_title, R.drawable.ic_file) { onPlanned(PlannedFeature.BACKUP) },
                MenuEntry(R.string.export_title, R.drawable.ic_reports) { onPlanned(PlannedFeature.EXPORTS) },
                MenuEntry(R.string.privacy_title, R.drawable.ic_lock, onPrivacy),
            ),
            R.string.nav_settings to listOf(
                MenuEntry(R.string.nav_settings, R.drawable.ic_settings, onSettings),
                MenuEntry(R.string.settings_about, R.drawable.ic_info, onAbout),
            ),
            R.string.settings_preview to listOf(MenuEntry(R.string.lecture_preview, R.drawable.ic_lecture, onWorkflow)),
        ), query)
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
    onImport: () -> Unit = onTimetables,
    onPlanner: (() -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val appearance = stringResource(R.string.settings_appearance)
    val language = stringResource(R.string.settings_language)
    val modes = ThemeMode.entries.map { mode -> mode to stringResource(when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }) }.filter { matchesMenu(query, "$appearance ${it.second}") }
    val showLanguage = matchesMenu(query, "$appearance $language")
    ScreenContent(compact = true) {
        MenuSearch(query) { query = it }
        if (modes.isNotEmpty() || showLanguage) SettingsGroup(appearance) {
            if (modes.isNotEmpty()) Column(Modifier.selectableGroup()) {
                modes.forEach { (mode, label) ->
                    RadioOption(label, selected = mode == themeMode) { onThemeSelected(mode) }
                }
            }
            if (saveFailed) ErrorState(stringResource(R.string.theme_save_failed))
            if (showLanguage) SettingsRow(language, icon = R.drawable.ic_language, onClick = onLanguage)
        }
        if (onNotifications == null && matchesMenu(query, stringResource(R.string.settings_notifications))) {
            NotificationSettingsGroup(onPlanned)
        }
        MenuGroups(listOf(
            R.string.settings_academic to listOfNotNull(
                MenuEntry(R.string.action_import, R.drawable.ic_upload, onImport),
                MenuEntry(R.string.settings_active_semester, R.drawable.ic_calendar, onSemesters),
                MenuEntry(R.string.semester_manage, R.drawable.ic_calendar, onSemesters),
                MenuEntry(R.string.student_group, R.drawable.ic_lecture, onTimetables),
                MenuEntry(R.string.timetable_manage, R.drawable.ic_month_grid, onTimetables),
                MenuEntry(R.string.reports_target, R.drawable.ic_reports, onAttendanceTargets ?: { onPlanned(PlannedFeature.TARGET) }),
                onPlanner?.let { MenuEntry(R.string.academic_planner, R.drawable.ic_assignment, it) },
            ),
            R.string.settings_notifications to listOfNotNull(
                onNotifications?.let { MenuEntry(R.string.settings_notifications, R.drawable.ic_bell, it) },
            ),
            R.string.settings_data to listOf(
                MenuEntry(R.string.privacy_title, R.drawable.ic_lock, onPrivacy),
                MenuEntry(R.string.backup_title, R.drawable.ic_file) { onPlanned(PlannedFeature.BACKUP) },
                MenuEntry(R.string.export_title, R.drawable.ic_reports) { onPlanned(PlannedFeature.EXPORTS) },
            ),
            R.string.settings_tools to listOf(
                MenuEntry(R.string.home_widgets, R.drawable.ic_month_grid, onWidgets),
                MenuEntry(R.string.settings_about, R.drawable.ic_info, onAbout),
            ),
        ), query, showEmpty = modes.isEmpty() && !showLanguage &&
            (onNotifications != null || !matchesMenu(query, stringResource(R.string.settings_notifications))))
    }
}
@Composable
fun NotificationsScreen(onPlanned: (PlannedFeature) -> Unit) {
    ScreenContent(compact = true) { NotificationSettingsGroup(onPlanned) }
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
    ScreenContent(compact = true) {
        Panel(compact = true) {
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
    ScreenContent(compact = true) {
        InfoStrip(stringResource(feature.note))
        if (feature == PlannedFeature.REPEAT) {
            Panel(compact = true) {
                SupportingText(stringResource(R.string.settings_repeat_30))
                SupportingText(stringResource(R.string.settings_repeat_60))
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val uri = LocalUriHandler.current
    ScreenContent(compact = true) {
        Panel(compact = true) {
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
