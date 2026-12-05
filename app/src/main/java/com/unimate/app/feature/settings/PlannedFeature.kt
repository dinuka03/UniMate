package com.unimate.app.feature.settings

import com.unimate.app.R

enum class PlannedFeature(val label: Int, val note: Int) {
    MORNING_TIME(R.string.settings_daily_time, R.string.settings_notification_planned),
    PRE_LECTURE(R.string.settings_pre_lecture, R.string.settings_notification_planned),
    REPEAT(R.string.settings_repeat, R.string.settings_notification_planned),
    MAX_REPEATS(R.string.settings_repeat_max, R.string.settings_notification_planned),
    UNTIL_CONFIRMED(R.string.settings_until_confirmed, R.string.settings_notification_planned),
    SNOOZE(R.string.settings_snooze, R.string.settings_notification_planned),
    QUIET_HOURS(R.string.settings_quiet_hours, R.string.settings_notification_planned),
    DAILY_SUMMARY(R.string.settings_daily_summary, R.string.settings_notification_planned),
    WARNINGS(R.string.settings_warnings, R.string.settings_notification_planned),
    ACTIVE_SEMESTER(R.string.settings_active_semester, R.string.settings_academic_planned),
    GROUP(R.string.student_group, R.string.settings_academic_planned),
    TARGET(R.string.reports_target, R.string.settings_academic_planned),
    SINHALA(R.string.settings_language_sinhala, R.string.settings_language_note),
    ASSIGNMENTS(R.string.settings_assignments, R.string.settings_tools_planned),
    EXAMS(R.string.settings_exams, R.string.settings_tools_planned),
    WIDGET(R.string.settings_widget, R.string.settings_tools_planned),
    SUMMARIES(R.string.settings_summaries, R.string.settings_tools_planned),
    BACKUP(R.string.settings_backup, R.string.settings_tools_planned),
    EXPORTS(R.string.settings_exports, R.string.settings_tools_planned),
}
