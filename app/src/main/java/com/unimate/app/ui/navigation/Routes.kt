package com.unimate.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.unimate.app.R
import com.unimate.app.feature.lecture.LectureStep
import com.unimate.app.feature.settings.PlannedFeature

enum class Destination(@StringRes val label: Int, @DrawableRes val icon: Int? = null) {
    ONBOARDING(R.string.app_name),
    HOME(R.string.nav_home, R.drawable.ic_home),
    TIMETABLE(R.string.nav_timetable, R.drawable.ic_calendar),
    CALENDAR(R.string.calendar_title, R.drawable.ic_month_grid),
    RECORDS(R.string.nav_records, R.drawable.ic_records),
    REPORTS(R.string.nav_reports, R.drawable.ic_reports),
    MORE(R.string.nav_more, R.drawable.ic_more),
    IMPORT(R.string.action_import),
    IMPORT_PREVIEW(R.string.import_preview),
    SEMESTERS(R.string.semester_manage),
    TIMETABLE_MANAGEMENT(R.string.timetable_manage),
    EDIT_TIMETABLE(R.string.timetable_edit),
    LECTURE_DETAILS(R.string.lecture_details),
    WORKFLOW(R.string.lecture_workflow),
    RECORD_DETAILS(R.string.records_detail),
    CALCULATOR(R.string.reports_calculator),
    ATTENDANCE_TARGETS(R.string.reports_target),
    SETTINGS(R.string.nav_settings),
    NOTIFICATIONS(R.string.settings_notifications),
    NOTIFICATION_CENTER(R.string.notification_center),
    LANGUAGE(R.string.settings_language),
    ABOUT(R.string.settings_about),
    ACADEMIC_PLANNER(R.string.academic_planner),
    ASSISTANT(R.string.unimate_assistant),
    WIDGETS(R.string.home_widgets),
    BACKUPS(R.string.backup_title),
    EXPORT(R.string.export_title),
    PRIVACY(R.string.privacy_title);

    val route: String get() = name.lowercase()
}

val primaryDestinations = Destination.entries.filter { it.icon != null }

val LectureStep.route: String get() = "lecture/${name.lowercase()}"
val PlannedFeature.route: String get() = "planned/${name.lowercase()}"

val LectureStep.title: Int
    get() = when (this) {
        LectureStep.AVAILABILITY -> R.string.lecture_reminder
        LectureStep.INTENTION -> R.string.lecture_attendance
        LectureStep.CANCELLATION -> R.string.lecture_cancellation
        LectureStep.INTENDED_ABSENCE, LectureStep.ACTUAL_ABSENCE -> R.string.lecture_absence
        LectureStep.ACTUAL -> R.string.lecture_actual
        LectureStep.PENDING -> R.string.stat_pending
        LectureStep.REMIND_LATER -> R.string.lecture_remind_later
        LectureStep.COMPLETE -> R.string.lecture_preview_complete
    }
