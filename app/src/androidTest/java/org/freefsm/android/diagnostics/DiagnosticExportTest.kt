package org.freefsm.android.diagnostics

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.MainActivity
import org.freefsm.android.WriteResult
import org.freefsm.android.storage.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DiagnosticExportTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun openReport() {
        val history = DiagnosticHistory(ui.activity.noBackupFilesDir)
        history.purge()
        history.record(Failure.Connection, 2)
        ui.onNode(hasText("Account") and hasClickAction()).performClick()
        click("Diagnostics")
        await("Connection failed")
    }

    private fun click(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()

    private fun await(text: String) = ui.waitUntil(10_000) {
        ui.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun preview(): String {
        fun row(part: String) = ui.onNodeWithText(part, substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        return row("FreeFSM build") + "\n" + row("Connection failed")
    }

    private fun intercept(label: String, result: Instrumentation.ActivityResult?): Intent {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var launched: Intent
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
                launched = intent
                return result ?: throw ActivityNotFoundException("synthetic failure")
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            click(label)
            ui.waitForIdle()
            return launched
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun unavailableHandlersAndWriteFailuresKeepTheReviewedReport() {
        openReport()
        val expected = preview()
        for (action in listOf("Save report", "Share report")) {
            intercept(action, null)
            await("No app available")
            assertEquals(expected, preview())
        }
        val missing = Intent().setData(Uri.parse("content://org.freefsm.invalid/missing"))
        intercept("Save report", Instrumentation.ActivityResult(Activity.RESULT_OK, missing))
        await("Could not save")
        assertEquals(expected, preview())
    }

    @Test
    fun capacityPreviewIsReadyWithinTheUsualWaitAndPreservesEveryOccurrence() {
        val directory = ui.activity.noBackupFilesDir
        val stamp = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val canonical = "$stamp Sync 1\n".repeat(178_571)
        val file = File(directory, "diagnostics")
        file.writeText("${stamp.minusSeconds(60)} Connection 0\n" + canonical + "$stamp Sync 1 private\n")
        ui.onNode(hasText("Account") and hasClickAction()).performClick()
        val start = android.os.SystemClock.elapsedRealtime()
        click("Diagnostics")
        await("Sync failed")
        InstrumentationRegistry.getInstrumentation().sendStatus(1, android.os.Bundle().apply {
            putString("stream", "\nCapacity preview: ${android.os.SystemClock.elapsedRealtime() - start} ms\n")
        })
        assertEquals(canonical, file.readText())
        val header = ui.onNodeWithText("FreeFSM build", substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val row = ui.onAllNodes(hasText("Sync failed", substring = true))[0]
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val chooser = intercept("Share report", Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null))
        @Suppress("DEPRECATION")
        val send = checkNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        @Suppress("DEPRECATION")
        val stream = checkNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        ui.activity.contentResolver.openInputStream(stream)!!.bufferedReader().use { reader ->
            assertEquals(header, reader.readLine())
            val lines = row.lines()
            repeat(178_571) { lines.forEach { assertEquals(it, reader.readLine()) } }
            assertEquals(null, reader.readLine())
        }
        click("Clear diagnostics")
        await("No recent failures")
    }

    @Test
    fun mixedReportKeepsItsOriginalEventsAndRegionThroughExport() {
        val now = Instant.parse("2026-12-17T13:05:00Z")
        val first = Diagnostic(now, Failure.Sync, 1)
        val second = Diagnostic(now.minusSeconds(60), Failure.Connection, 2)
        // This report cannot fit inline; even the final mixed rows must remain frozen.
        val events = MutableList(32_001) { first }.apply { add(second); add(first) }
        val original = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.US)
            val report = DiagnosticReport(ui.activity, events)
            events.clear()
            Locale.setDefault(Locale.Category.FORMAT, Locale.GERMANY)
            val output = ByteArrayOutputStream()
            report.writeTo(output)
            val text = output.toString("UTF-8")
            val lines = text.lines()
            assertEquals(32_003, lines.count { it.startsWith("Dec 17, 2026") })
            assertEquals(1, lines.count { it.endsWith("Retries: 2") })
            assertEquals("Connection failed", lines[lines.size - 4])
            assertEquals("Sync failed", lines[lines.size - 2])
            assertEquals(report.rows.joinToString("\n") { it.value }, text)
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original)
        }
    }

    @Test
    fun largeShareIsAReadOnlyTextStreamContainingEveryPreviewRow() {
        val directory = ui.activity.noBackupFilesDir
        DiagnosticHistory(directory).purge()
        val now = java.time.Instant.now()
        File(directory, "diagnostics").writeText("$now Connection 2\n".repeat(15000))
        ui.onNode(hasText("Account") and hasClickAction()).performClick()
        click("Diagnostics")
        await("Connection failed")
        val header = ui.onNodeWithText("FreeFSM build", substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val row = ui.onAllNodes(hasText("Connection failed", substring = true))[0]
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val chooser = intercept("Share report", Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null))
        @Suppress("DEPRECATION")
        val send = checkNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        @Suppress("DEPRECATION")
        val stream = checkNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals("content", stream.scheme)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        assertEquals("text/plain", send.type)
        assertEquals(null, send.getStringExtra(Intent.EXTRA_TEXT))
        val resolver = ui.activity.contentResolver
        val received = resolver.openInputStream(stream)!!.bufferedReader().use { it.readText() }
        assertEquals(header + "\n$row".repeat(15000), received)
        click("Clear diagnostics")
        await("No recent failures")
        assertTrue(runCatching { resolver.openInputStream(stream)?.close() }.isFailure)
    }

    @Test
    fun chooserHasOnlyPreviewTextAndNoRecipientAndCancellationKeepsPreview() {
        openReport()
        val expected = preview()
        val cancelled = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        intercept("Save report", cancelled)
        await("Save cancelled")
        val chooser = intercept("Share report", cancelled)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = checkNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals(null, send.component)
        assertEquals(null, send.`package`)
        assertEquals(null, send.data)
        assertEquals(setOf(Intent.EXTRA_TEXT), send.extras!!.keySet())
        assertEquals(expected, send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(expected, preview())
        assertEquals(1, DiagnosticHistory(ui.activity.noBackupFilesDir).recent().size)
    }

    @Test
    fun pickerWritesExactlyTheDisplayedSnapshotEvenIfHistoryChanges() {
        openReport()
        val expected = preview()
        DiagnosticHistory(ui.activity.noBackupFilesDir).record(Failure.Migration)
        val resolver = ui.activity.contentResolver
        val document = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "synthetic-diagnostics.txt")
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
        try {
            val picker = intercept("Save report",
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(document)))
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
            assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
            assertEquals("text/plain", picker.type)
            await("Report saved")
            assertEquals(expected, resolver.openInputStream(document)!!.bufferedReader().use { it.readText() })
        } finally {
            resolver.delete(document, null, null)
        }
    }

    @Test
    fun clearingSurvivesReopenAndPreservesEncryptedWorkAndReceipts() {
        val directory = ui.activity.noBackupFilesDir
        val pairing = UUID.randomUUID()
        val confirmed = UUID.randomUUID()
        val pending = UUID.randomUUID()
        val before = PairingStore.create(ui.activity, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            assertEquals(WriteResult.Committed, store.save(confirmed, store.text("tile").copy(content = "Red")))
            runBlocking {
                store.submissions.runOnce(object : SubmissionReceiver {
                    override suspend fun submit(edit: Edit) = Outcome.Confirmed
                    override suspend fun check(id: UUID) = error("No uncertain change")
                })
            }
            assertEquals(WriteResult.Committed, store.save(pending, store.text("tile").copy(content = "Green")))
            store.read()
        }
        assertEquals(confirmed, before.receipts.single().id)
        openReport()
        click("Clear diagnostics")
        await("No recent failures")
        ui.onNodeWithText("Close").performClick()
        click("Diagnostics")
        await("No recent failures")
        assertTrue(DiagnosticHistory(directory).recent().isEmpty())
        PairingStore.open(ui.activity, pairing).use { store ->
            val after = store.read()
            assertEquals(before.receipts, after.receipts)
            assertEquals(before.edits, after.edits)
            assertEquals("cursor", after.cursor)
            val work = after.pending.single()
            assertEquals(pending, work.id)
            assertEquals(SubmissionState.PENDING, work.state)
            assertEquals("Green", work.bytes.decodeToString())
        }
    }
}
