package com.unimate.app.ui

import android.content.ContentValues
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.R
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.feature.timetable.*
import com.unimate.app.domain.timetable.Cycle
import com.unimate.app.domain.timetable.SessionRule
import com.unimate.app.ui.theme.UniMateTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class TimetableImportAcceptanceTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, UniMateDatabase::class.java).build()
    private val repository = ScheduleRepository(db, CalendarRepository(db))
    private val model = ScheduleViewModel(repository)

    @After fun close() = db.close()

    private fun button(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun click(id: Int) = button(id).performScrollTo().performClick()

    private fun pick(body: String) {
        val name = "UniMate-QA-${System.nanoTime()}.pdf"
        val resolver = context.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
        }))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(body.toByteArray()) }
            click(R.string.import_choose_file)
            val automation = instrumentation.uiAutomation
            fun findFile() = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(name)
                ?.firstOrNull { it.text?.toString() == name }
            fun tap(node: AccessibilityNodeInfo?) {
                val bounds = android.graphics.Rect()
                requireNotNull(node).getBoundsInScreen(bounds)
                val command = "input tap ${bounds.centerX()} ${bounds.centerY()}"
                ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
            }
            fun roots() = automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Show roots")?.firstOrNull()
            compose.waitUntil(10000) { findFile() != null || roots() != null }
            if (findFile() == null) {
                tap(roots())
                compose.waitUntil(5000) { automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Downloads")?.isNotEmpty() == true }
                tap(automation.rootInActiveWindow.findAccessibilityNodeInfosByText("Downloads").last())
            }
            compose.waitUntil(8000) { findFile() != null }
            automation.waitForIdle(400, 5000)
            tap(findFile())
            compose.waitUntil(10000) { model.draft.source.isNotBlank() || model.error.isNotEmpty() }
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun screens() {
        val preview = mutableStateOf(false)
        compose.setContent {
            if (preview.value) ImportPreviewScreen(model, { preview.value = false }, { preview.value = false })
            else ImportTimetableScreen(model) { preview.value = true }
        }
    }

    private fun activate() {
        click(R.string.qa_review_and_activate)
        button(R.string.ui_confirm_and_activate).performClick()
        compose.waitUntil(10000) { runBlocking { repository.semesters.first().any { it.active } } }
    }

    @Test fun pickedGridReviewGroupsAndActivate() {
        val stream = buildString {
            for (x in listOf(0,100,300)) append("$x 0 m $x 140 l S\n")
            for (y in listOf(0,110,140)) append("0 $y m 300 $y l S\n")
            append("200 0 m 200 110 l S\n0 55 m 100 55 l S\n")
            fun label(x: Int,y: Int,value: String) { append("BT /F1 10 Tf 1 0 0 1 $x $y Tm ($value) Tj ET\n") }
            label(5,180,"QA Semester")
            label(5,155,"01/01/2030 - 31/01/2030")
            label(140,120,"Wednesday")
            label(15,85,"08:00 - 09:00")
            label(15,30,"09:00 - 10:00")
            label(140,90,"CS1234")
            label(140,65,"G1")
            label(240,90,"CS1234")
            label(240,65,"G2")
        }
        screens()
        pick("%PDF-1.4\n1 0 obj\n<< /Type /Page /Contents 2 0 R >>\nendobj\n" +
            "2 0 obj\n<< /Length ${stream.length} >>\nstream\n${stream}endstream\nendobj\n%%EOF")
        click(R.string.ui_review_extracted_sessions)
        val group = compose.onNodeWithText("CS1234 · G2")
        group.performScrollTo().performClick().assertIsOff()
        activate()
        runBlocking {
            val semester = repository.semesters.first().single { it.active }
            assertEquals("QA Semester", semester.name)
            val rows = repository.schedule(semester.id).first()
            assertEquals(5, rows.size)
            assertTrue(rows.all { it.rule.groupName == "G1" && it.start == "08:00" && it.end == "10:00" })
        }
    }

    @Test fun unsupportedDocumentAllowsManualSessionActivation() {
        model.draft = model.draft.copy(name = "Manual QA", start = "2030-01-01", end = "2030-01-31")
        screens()
        pick("unsupported synthetic input")
        button(R.string.qa_you_can_still_create_or_correct).assertExists()
        click(R.string.ui_continue_to_manual_entry)
        click(R.string.release_ui_add_session)
        fun enter(id: Int, value: String) = button(id).performScrollTo().performTextReplacement(value)
        enter(R.string.ui_module_code, "QA1234")
        enter(R.string.ui_start_hh_mm, "13:00")
        enter(R.string.ui_end_hh_mm, "14:00")
        click(R.string.qa_save_draft_session)
        activate()
        runBlocking {
            val rows = repository.schedule(repository.semesters.first().single().id).first()
            assertEquals(4, rows.size)
            assertTrue(rows.all { it.rule.code == "QA1234" })
        }
    }

    @Test fun fortnightlyReviewLinksToInvalidSessionAndPreviewsOnlyChosenPhase() {
        val anchor = LocalDate.of(2030, 1, 14)
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(context.resources.configuration.locales[0])
        model.draft = model.draft.copy(name = "Fortnightly fixture", start = "2030-01-01", end = "2030-01-31",
            rules = listOf(SessionRule(code = "CS2400", groupName = "G2", weekday = anchor.dayOfWeek.value,
                start = "09:00", end = "10:00", cycle = Cycle.Fortnightly)))
        compose.setContent { UniMateTheme(false) { ImportPreviewScreen(model, {}, {}) } }
        button(R.string.import_validation_title).assertIsDisplayed()
        button(R.string.qa_review_and_activate).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.import_fix_session, "CS2400 · G2 · 09:00"))
            .performScrollTo().performClick()
        button(R.string.import_cycle_needs_date).assertExists()
        compose.onNodeWithText(anchor.format(formatter)).performScrollTo().performClick()
        val dates = listOf(anchor, anchor.plusWeeks(2)).joinToString(" · ") { it.format(formatter) }
        val preview = context.getString(R.string.import_cycle_preview, dates)
        compose.onNodeWithText(preview).assertExists()
        click(R.string.qa_save_draft_session)
        compose.onNodeWithText(preview).assertExists()
        button(R.string.qa_review_and_activate).assertIsEnabled()
        assertEquals(anchor.toString(), model.draft.rules.single().anchor)
        compose.waitForIdle()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            context.cacheDir.resolve("import-review-light.png").outputStream().use {
                check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            screenshot.recycle()
        }
    }
}
