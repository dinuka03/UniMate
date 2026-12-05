package com.unimate.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.domain.SessionMode

data class LectureDisplay(
    val title: String,
    val time: String,
    val location: String,
    val subtitle: String? = null,
    val mode: SessionMode? = null,
)

@Composable
fun LectureCard(lecture: LectureDisplay, onClick: (() -> Unit)? = null) {
    Panel {
        SectionHeader(lecture.title)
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
