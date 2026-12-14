package com.unimate.app.feature.attendance

import com.unimate.app.ui.components.ActionRow

import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.data.local.SignatureStatus
import com.unimate.app.data.repository.AttendanceRecord
import com.unimate.app.data.repository.SignatureRecord
import com.unimate.app.data.repository.SignatureRepository
import com.unimate.app.domain.attendance.Availability
import com.unimate.app.feature.reminder.displayReminderTime
import com.unimate.app.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SignatureRecordPanel(repository: SignatureRepository, attendance: AttendanceRecord, now: Long) {
    val revisions by remember(repository, attendance.id) { repository.history(attendance.id) }
        .collectAsStateWithLifecycle(emptyList())
    var current by remember(attendance.id) { mutableStateOf<SignatureRecord?>(null) }
    var failed by remember(attendance.id) { mutableStateOf(false) }
    var busy by remember(attendance.id) { mutableStateOf(false) }
    var editing by rememberSaveable(attendance.id) { mutableStateOf(false) }
    var note by rememberSaveable(attendance.id) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(repository, attendance, revisions, now) {
        try { current = repository.record(attendance.slot.semesterId, attendance.id, now) }
        catch (error: Exception) {
            if (error is CancellationException) throw error
            failed = true
        }
    }
    val signature = current
    val attendedSlot = signature != null && signature.timing == attendance.slot.timing &&
        attendance.decision(now).availability == Availability.Held
    Panel {
        DetailRow(stringResource(R.string.signature_status),
            stringResource(signature?.status?.label ?: R.string.signature_unavailable))
        if (attendedSlot && signature != null) {
            if (editing) {
                OutlinedTextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.qa_optional_note)) })
                SignatureChoices(enabled = !busy, current = signature.status) { status ->
                    busy = true
                    scope.launch {
                        try {
                            failed = !repository.save(signature, status, System.currentTimeMillis(), note)
                            if (!failed) { editing = false; note = "" }
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            failed = true
                        } finally { busy = false }
                    }
                }
                SecondaryButton(stringResource(R.string.qa_close_editor), { editing = false; note = "" }, enabled = !busy)
            } else {
                SecondaryButton(stringResource(R.string.signature_edit), { editing = true })
            }
        }
        if (failed) ErrorState(stringResource(R.string.signature_confirmation_failed))
        if (revisions.isNotEmpty()) SectionHeader(stringResource(R.string.signature_history))
        revisions.forEach { revision ->
            DetailRow(stringResource(if (revision.correction) R.string.signature_corrected else R.string.signature_recorded),
                stringResource(revision.status.label))
            SupportingText(displayReminderTime(revision.recordedAt))
            if (revision.note.isNotBlank()) SupportingText(revision.note)
        }
    }
}

@Composable
internal fun SignatureChoices(enabled: Boolean, current: SignatureStatus? = null, onSelect: (SignatureStatus) -> Unit) {
    val choices = listOf(
        SignatureStatus.SIGNED to R.string.signature_yes,
        SignatureStatus.NOT_SIGNED to R.string.signature_no,
        SignatureStatus.NOT_APPLICABLE to R.string.signature_not_applicable,
    )
    ActionRow {
        choices.forEach { (status, label) ->
            val icon = when (status) {
                SignatureStatus.SIGNED -> R.drawable.ic_check
                SignatureStatus.NOT_SIGNED -> R.drawable.ic_close
                else -> null
            }
            SecondaryButton(stringResource(label), { onSelect(status) }, icon = icon, enabled = enabled && current != status)
        }
        if (current != null && current != SignatureStatus.PENDING) {
            SecondaryButton(stringResource(R.string.signature_reopen), { onSelect(SignatureStatus.PENDING) }, enabled = enabled)
        }
    }
}

internal val SignatureStatus.label: Int get() = when (this) {
    SignatureStatus.SIGNED -> R.string.signature_signed
    SignatureStatus.NOT_SIGNED -> R.string.signature_not_signed
    SignatureStatus.PENDING -> R.string.signature_pending
    SignatureStatus.NOT_APPLICABLE -> R.string.signature_not_applicable
}
