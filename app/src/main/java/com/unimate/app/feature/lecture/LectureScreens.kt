package com.unimate.app.feature.lecture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.ui.components.ConfirmationDialog
import com.unimate.app.ui.components.InfoStrip
import com.unimate.app.ui.components.LectureCard
import com.unimate.app.ui.components.LectureDisplay
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.PrimaryButton
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.SecondaryButton
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SettingsRow
import com.unimate.app.ui.components.SupportingText

@Composable
fun LectureWorkflowScreen(onAvailability: () -> Unit, onActual: () -> Unit) {
    ScreenContent(compact = true) {
        InfoStrip(stringResource(R.string.lecture_preview_notice))
        Panel(compact = true) {
            SettingsRow(stringResource(R.string.lecture_reminder), icon = R.drawable.ic_bell, onClick = onAvailability)
            SettingsRow(stringResource(R.string.lecture_actual), icon = R.drawable.ic_check, onClick = onActual)
        }
    }
}

@Composable
fun LectureConfirmationScreen(
    step: LectureStep,
    advance: (LectureStep) -> Unit,
    finish: () -> Unit,
    lecture: LectureDisplay? = null,
) {
    ScreenContent(compact = true) {
        if (lecture != null) LectureCard(lecture)
        InfoStrip(stringResource(R.string.lecture_preview_notice))
        when (step) {
            LectureStep.AVAILABILITY -> {
                QuestionPanel(R.string.lecture_happening, R.string.lecture_yes_on, R.string.lecture_no_off) {
                    advance(step.answer(it))
                }
                SupportingText(stringResource(R.string.lecture_availability_hint))
            }
            LectureStep.INTENTION -> {
                QuestionPanel(R.string.lecture_will_attend, R.string.lecture_yes_intent, R.string.lecture_no_intent) {
                    advance(step.answer(it))
                }
                PendingActions(advance)
            }
            LectureStep.ACTUAL -> {
                QuestionPanel(R.string.lecture_did_attend, R.string.lecture_yes_attended, R.string.lecture_no_attended) {
                    advance(step.answer(it))
                }
                PendingActions(advance)
            }
            LectureStep.CANCELLATION -> ReasonPanel(R.string.lecture_cancel_question, cancellationReasons) {
                advance(LectureStep.COMPLETE)
            }
            LectureStep.INTENDED_ABSENCE -> ReasonPanel(R.string.lecture_absence_question, absenceReasons) {
                advance(LectureStep.COMPLETE)
            }
            LectureStep.ACTUAL_ABSENCE -> ReasonPanel(R.string.lecture_absence_after_question, absenceReasons) {
                advance(LectureStep.COMPLETE)
            }
            LectureStep.PENDING -> Panel(compact = true) {
                SectionHeader(stringResource(R.string.stat_pending))
                SupportingText(stringResource(R.string.lecture_pending_body))
                PrimaryButton(stringResource(R.string.action_done), finish, Modifier.fillMaxWidth())
            }
            LectureStep.REMIND_LATER -> RemindLaterPanel { advance(LectureStep.PENDING) }
            LectureStep.COMPLETE -> Panel(compact = true) {
                SectionHeader(stringResource(R.string.lecture_preview_complete))
                SupportingText(stringResource(R.string.lecture_preview_saved_body))
                PrimaryButton(stringResource(R.string.action_done), finish, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun QuestionPanel(question: Int, yes: Int, no: Int, onAnswer: (Boolean) -> Unit) {
    Panel(compact = true) {
        SectionHeader(stringResource(question))
        PrimaryButton(stringResource(yes), { onAnswer(true) }, Modifier.fillMaxWidth(), R.drawable.ic_check)
        SecondaryButton(stringResource(no), { onAnswer(false) }, Modifier.fillMaxWidth(), R.drawable.ic_close)
    }
}

@Composable
private fun PendingActions(advance: (LectureStep) -> Unit) {
    SecondaryButton(stringResource(R.string.lecture_keep_pending), { advance(LectureStep.PENDING) }, Modifier.fillMaxWidth())
    SecondaryButton(stringResource(R.string.lecture_remind_later), { advance(LectureStep.REMIND_LATER) }, Modifier.fillMaxWidth(), R.drawable.ic_clock)
}

@Composable
private fun RemindLaterPanel(onContinue: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Panel(compact = true) {
        SectionHeader(stringResource(R.string.lecture_remind_later))
        SupportingText(stringResource(R.string.lecture_reminder_body))
        PrimaryButton(stringResource(R.string.action_continue), { confirming = true }, Modifier.fillMaxWidth())
    }
    if (confirming) {
        ConfirmationDialog(
            stringResource(R.string.lecture_keep_pending),
            stringResource(R.string.lecture_pending_body),
            stringResource(R.string.action_continue),
            onDismiss = { confirming = false },
            onConfirm = { confirming = false; onContinue() },
        )
    }
}

@Composable
private fun ReasonPanel(question: Int, reasons: List<ConfirmationReason>, onSave: () -> Unit) {
    var selection by rememberSaveable { mutableStateOf<ConfirmationReason?>(null) }
    var detail by rememberSaveable { mutableStateOf("") }
    Panel(compact = true) {
        SectionHeader(stringResource(question))
        Column(Modifier.selectableGroup()) {
            reasons.forEach { reason ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                        selected = selection == reason, onClick = { selection = reason }, role = Role.RadioButton,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selection == reason, onClick = null)
                    Text(stringResource(reason.label), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (selection == ConfirmationReason.OTHER) {
            OutlinedTextField(
                detail, { detail = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.reason_detail)) },
            )
        }
        PrimaryButton(
            stringResource(R.string.action_save), onSave, Modifier.fillMaxWidth(),
            enabled = selection?.canSubmit(detail) == true,
        )
    }
}

private val ConfirmationReason.label: Int
    get() = when (this) {
        ConfirmationReason.PUBLIC_HOLIDAY -> R.string.reason_public_holiday
        ConfirmationReason.UNIVERSITY_HOLIDAY -> R.string.reason_uni_holiday
        ConfirmationReason.CANCELLED_BY_LECTURER -> R.string.reason_cancelled_lecturer
        ConfirmationReason.RESCHEDULED -> R.string.reason_rescheduled
        ConfirmationReason.UNIVERSITY_CLOSED -> R.string.reason_uni_closed
        ConfirmationReason.ACADEMIC_ACTIVITIES_SUSPENDED -> R.string.reason_suspended
        ConfirmationReason.SICK -> R.string.reason_sick
        ConfirmationReason.PERSONAL -> R.string.reason_personal
        ConfirmationReason.TRANSPORT -> R.string.reason_transport
        ConfirmationReason.OVERSLEPT -> R.string.reason_overslept
        ConfirmationReason.FAMILY -> R.string.reason_family
        ConfirmationReason.INTERNET -> R.string.reason_internet
        ConfirmationReason.OTHER -> R.string.reason_other
    }
