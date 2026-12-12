package com.unimate.app.feature.timetable

import com.unimate.app.R
import com.unimate.app.domain.timetable.Cycle
import com.unimate.app.domain.timetable.Delivery
import com.unimate.app.domain.timetable.Kind

internal val Kind.label: Int get() = when (this) {
    Kind.Lecture -> R.string.cal_lecture
    Kind.Lab -> R.string.cal_lab
    Kind.Tutorial -> R.string.cal_tutorial
    Kind.Unknown -> R.string.ui_unknown
}

internal val Delivery.label: Int get() = when (this) {
    Delivery.Online -> R.string.ui_mode_online
    Delivery.Physical -> R.string.ui_mode_physical
    Delivery.Unknown -> R.string.ui_unknown
}

internal val Cycle.label: Int get() = when (this) {
    Cycle.Weekly -> R.string.cal_repeat_weekly
    Cycle.Fortnightly -> R.string.ui_cycle_fortnightly
    Cycle.Once -> R.string.ui_cycle_once
}
