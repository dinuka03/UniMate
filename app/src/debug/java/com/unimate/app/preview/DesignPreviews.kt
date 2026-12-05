package com.unimate.app.preview

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.feature.home.HomeScreen
import com.unimate.app.feature.home.HomeUiState
import com.unimate.app.feature.lecture.LectureConfirmationScreen
import com.unimate.app.feature.lecture.LectureStep
import com.unimate.app.feature.onboarding.OnboardingScreen
import com.unimate.app.feature.reports.AttendanceReport
import com.unimate.app.feature.reports.ChartValue
import com.unimate.app.feature.reports.ReportsScreen
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.attendanceColor
import com.unimate.app.ui.theme.UniMateTheme

@Preview(widthDp = 320, heightDp = 640, fontScale = 1.3f)
@Composable
fun CompactOnboardingPreview() {
    UniMateTheme(false) { OnboardingScreen(false, {}) }
}

@Preview(widthDp = 430, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun LargeDarkHomePreview() {
    UniMateTheme(true) { Surface { HomeScreen(HomeUiState.Ready(emptyList()), {}) } }
}

@Preview(widthDp = 360, heightDp = 760)
@Composable
fun LectureReminderPreview() {
    LectureStepPreview(LectureStep.AVAILABILITY)
}

@Preview(widthDp = 360, heightDp = 760)
@Composable
fun LectureCancellationPreview() {
    LectureStepPreview(LectureStep.CANCELLATION)
}

@Preview(widthDp = 360, heightDp = 760)
@Composable
fun ActualAttendancePreview() {
    LectureStepPreview(LectureStep.ACTUAL)
}

@Composable
private fun LectureStepPreview(step: LectureStep) {
    UniMateTheme(false) {
        Surface {
            LectureConfirmationScreen(
                step, {}, {},
                LectureDisplay("Sample lecture", "10:00–11:00", "Example room", "Development preview"),
            )
        }
    }
}

@Preview(widthDp = 420, heightDp = 900)
@Composable
fun SampleReportsPreview() {
    UniMateTheme(false) {
        val green = attendanceColor(AttendanceStatus.ATTENDED)
        val red = attendanceColor(AttendanceStatus.ABSENT)
        val gray = attendanceColor(AttendanceStatus.CANCELLED)
        Surface {
            Column {
                Text("Sample data · Development preview", style = MaterialTheme.typography.titleSmall)
                ReportsScreen(
                    onCalculator = {},
                    report = AttendanceReport(
                        percentage = 86, attended = 12, absent = 2, cancelled = 1, pending = 1, target = 80,
                        breakdown = listOf(ChartValue("Attended", 12, green), ChartValue("Absent", 2, red), ChartValue("Cancelled", 1, gray)),
                        subjects = listOf(ChartValue("Subject A", 89, green, "89%"), ChartValue("Subject B", 83, green, "83%")),
                        weeks = listOf(ChartValue("Week 1", 81, green, "81%"), ChartValue("Week 2", 90, green, "90%")),
                    ),
                )
            }
        }
    }
}
