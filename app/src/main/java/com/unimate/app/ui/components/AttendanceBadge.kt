package com.unimate.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus

val AttendanceStatus.label: Int
    get() = when (this) {
        AttendanceStatus.ATTENDED -> R.string.stat_attended
        AttendanceStatus.ABSENT -> R.string.stat_absent
        AttendanceStatus.PENDING -> R.string.stat_pending
        AttendanceStatus.CANCELLED -> R.string.stat_cancelled
        AttendanceStatus.HOLIDAY -> R.string.status_holiday
        AttendanceStatus.RESCHEDULED -> R.string.status_rescheduled
    }

@Composable
fun attendanceColor(status: AttendanceStatus): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .35f
    return when (status) {
        AttendanceStatus.ATTENDED -> if (dark) Color(0xFF93D7AB) else Color(0xFF087040)
        AttendanceStatus.ABSENT -> if (dark) Color(0xFFFFB4AB) else Color(0xFFAD262A)
        AttendanceStatus.PENDING -> if (dark) Color(0xFFF5CC73) else Color(0xFF785000)
        AttendanceStatus.CANCELLED -> if (dark) Color(0xFFC2CAC4) else Color(0xFF505B54)
        AttendanceStatus.HOLIDAY -> if (dark) Color(0xFFDEC0FF) else Color(0xFF6C3995)
        AttendanceStatus.RESCHEDULED -> if (dark) Color(0xFFA5D0FF) else Color(0xFF245F96)
    }
}

@Composable
fun AttendanceBadge(status: AttendanceStatus) {
    val color = attendanceColor(status)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = color.copy(alpha = .13f),
        contentColor = color,
    ) {
        Text(
            stringResource(status.label),
            modifier = androidx.compose.ui.Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
