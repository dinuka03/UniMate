package com.unimate.app.feature.timetable

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.unimate.app.R
import com.unimate.app.ui.components.DateField
import com.unimate.app.ui.components.DetailRow
import com.unimate.app.ui.components.EmptyState
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.InfoStrip
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.PrimaryButton
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.friendlyDate
import java.time.LocalDate
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val ImportDraftSaver = listSaver(
    save = { draft: ImportDraft ->
        listOf(draft.academicYear, draft.semesterName, draft.start?.toString().orEmpty(),
            draft.end?.toString().orEmpty(), draft.group, draft.fileName)
    },
    restore = { items ->
        ImportDraft(items[0], items[1], items[2].takeIf(String::isNotEmpty)?.let(LocalDate::parse),
            items[3].takeIf(String::isNotEmpty)?.let(LocalDate::parse), items[4], items[5])
    },
)

@Composable
fun ImportTimetableScreen(draft: ImportDraft, update: ((ImportDraft) -> ImportDraft) -> Unit, onReview: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    var requestedFile by remember { mutableStateOf<Uri?>(null) }
    var fileError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) requestedFile = uri
    }
    LaunchedEffect(requestedFile) {
        val uri = requestedFile ?: return@LaunchedEffect
        val name = withContext(Dispatchers.IO) { timetableFileName(resolver, uri) }
        fileError = name == null
        if (name != null) update { it.copy(fileName = name) }
        requestedFile = null
    }

    ScreenContent {
        SectionHeader(stringResource(R.string.import_heading))
        Panel {
            ImportTextField(draft.academicYear, R.string.academic_year) { value -> update { it.copy(academicYear = value) } }
            ImportTextField(draft.semesterName, R.string.semester_name) { value -> update { it.copy(semesterName = value) } }
            DateField(stringResource(R.string.date_select_start), draft.start, { date -> update { it.copy(start = date) } }, Modifier.fillMaxWidth())
            DateField(stringResource(R.string.date_select_end), draft.end, { date -> update { it.copy(end = date) } }, Modifier.fillMaxWidth())
            if (draft.start != null && draft.end != null && !draft.hasValidDates) {
                ErrorState(stringResource(R.string.date_invalid_range))
            }
            ImportTextField(draft.group, R.string.student_group_optional) { value -> update { it.copy(group = value) } }
        }
        SectionHeader(stringResource(R.string.import_file))
        Panel {
            if (draft.fileName.isNotEmpty()) DetailRow(stringResource(R.string.import_file), draft.fileName)
            SupportingText(stringResource(R.string.import_file_types))
            if (fileError) ErrorState(stringResource(R.string.import_file_error))
            SecondaryButton(
                stringResource(R.string.import_choose_file),
                { picker.launch(arrayOf("application/pdf", "image/*")) },
                Modifier.fillMaxWidth(),
                R.drawable.ic_upload,
                enabled = requestedFile == null,
            )
        }
        if (!draft.canReview) SupportingText(stringResource(R.string.import_required))
        PrimaryButton(stringResource(R.string.action_review), onReview, Modifier.fillMaxWidth(), enabled = draft.canReview)
    }
}

@Composable
private fun ImportTextField(value: String, label: Int, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(stringResource(label)) },
    )
}

private fun timetableFileName(resolver: ContentResolver, uri: Uri): String? {
    return try {
        val type = resolver.getType(uri)
        if (type != null && type != "application/pdf" && !type.startsWith("image/")) return null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
fun ImportPreviewScreen(draft: ImportDraft) {
    ScreenContent {
        InfoStrip(stringResource(R.string.import_preview_notice))
        if (draft.canReview) {
            Panel {
                DetailRow(stringResource(R.string.import_file), draft.fileName)
                DetailRow(stringResource(R.string.academic_year), draft.academicYear.trim())
                DetailRow(stringResource(R.string.semester_name), draft.semesterName.trim())
                draft.start?.let { DetailRow(stringResource(R.string.date_select_start), friendlyDate(it, FormatStyle.MEDIUM)) }
                draft.end?.let { DetailRow(stringResource(R.string.date_select_end), friendlyDate(it, FormatStyle.MEDIUM)) }
                if (draft.group.isNotBlank()) DetailRow(stringResource(R.string.student_group), draft.group.trim())
            }
        }
        EmptyState(
            stringResource(R.string.import_no_extraction),
            stringResource(R.string.import_no_extraction_body),
            R.drawable.ic_file,
        )
    }
}
