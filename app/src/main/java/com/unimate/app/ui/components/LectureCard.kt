package com.unimate.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.AttendanceStatus
import com.unimate.app.domain.SessionMode

data class LectureDisplay(
    val title: String,
    val time: String,
    val location: String,
    val subtitle: String? = null,
    val mode: SessionMode? = null,
    val status: AttendanceStatus? = null,
)

@Composable
internal fun SessionCard(
    lecture: LectureDisplay,
    onClick: (() -> Unit)? = null,
    featured: Boolean = false,
    date: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val accent = lecture.status?.let { attendanceColor(it) } ?: colors.secondary
    val action = stringResource(R.string.lecture_details)
    val mode = when (lecture.mode) {
        SessionMode.ONLINE -> stringResource(R.string.session_online)
        SessionMode.PHYSICAL -> stringResource(R.string.session_physical)
        null -> null
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (featured) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (featured) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (featured) colors.primary.copy(alpha = .45f) else accent.copy(alpha = .45f)),
    ) {
        Row(
            Modifier.then(if (onClick == null) Modifier else Modifier.clickable(
                role = Role.Button, onClickLabel = action, onClick = onClick,
            )).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = if (featured) 12.dp else 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!featured) {
                Surface(shape = MaterialTheme.shapes.small, color = accent.copy(alpha = .13f), contentColor = accent) {
                    UniIcon(R.drawable.ic_calendar, Modifier.padding(7.dp).size(16.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (featured) SectionHeader(stringResource(R.string.home_next_lecture))
                if (date != null) Text(date, style = MaterialTheme.typography.labelMedium)
                Text(lecture.title, style = if (featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
                Text(lecture.time, style = MaterialTheme.typography.labelLarge)
                val location = listOfNotNull(mode?.takeUnless { it == lecture.location }, lecture.location)
                    .filter(String::isNotBlank).joinToString(" · ")
                if (location.isNotEmpty()) Text(location, style = MaterialTheme.typography.bodySmall)
                if (!lecture.subtitle.isNullOrBlank()) Text(lecture.subtitle, style = MaterialTheme.typography.bodySmall)
                lecture.status?.let { AttendanceBadge(it) }
            }
            if (onClick != null) UniIcon(R.drawable.ic_chevron, Modifier.align(Alignment.CenterVertically).size(18.dp))
        }
    }
}

@Composable
fun LectureCard(lecture: LectureDisplay, onClick: (() -> Unit)? = null) {
    Panel {
        SectionHeader(lecture.title)
        lecture.status?.let { AttendanceBadge(it) }
        lecture.subtitle?.let { SupportingText(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            UniIcon(R.drawable.ic_clock, Modifier.size(16.dp))
            Text(lecture.time, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            UniIcon(R.drawable.ic_pin, Modifier.size(16.dp))
            SupportingText(lecture.location)
        }
        val modeLabel = when (lecture.mode) {
            SessionMode.ONLINE -> R.string.session_online
            SessionMode.PHYSICAL -> R.string.session_physical
            null -> null
        }
        if (modeLabel != null) {
            DetailRow(stringResource(R.string.session_mode), stringResource(modeLabel))
        }
        if (onClick != null) {
            SecondaryButton(
                stringResource(R.string.lecture_details),
                onClick,
                icon = R.drawable.ic_chevron,
            )
        }
    }
}

@Composable
fun LectureDetailsScreen(lecture: LectureDisplay? = null) {
    ScreenContent {
        if (lecture == null) {
            EmptyState(
                stringResource(R.string.lecture_empty),
                stringResource(R.string.lecture_details_empty),
                R.drawable.ic_file,
            )
        } else {
            LectureCard(lecture)
        }
    }
}
