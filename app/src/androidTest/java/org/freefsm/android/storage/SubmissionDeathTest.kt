package org.freefsm.android.storage

import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.EditForm
import org.freefsm.android.WriteResult
import org.freefsm.android.offlineForm
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test

class SubmissionDeathTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun recoverOriginal() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("submissionPhase")
        assumeNotNull(phase)
        val pairing = UUID.fromString(args.getString("pairing"))
        val id = UUID.fromString(args.getString("operation"))
        val original = Edit(id, "tile", "guard", null, "Green")
        val committed = args.getString("boundary") == "after"
        // Separate fictional receiver ledger. Deliberately count every send and effect,
        // so server-side deduplication cannot hide an erroneous second submission.
        val attempts = File(ui.activity.filesDir, "$pairing-attempts")
        val effects = File(ui.activity.filesDir, "$pairing-effects")
        fun File.record() = java.io.FileOutputStream(this, true).use {
            it.write("$id\n".toByteArray())
            it.fd.sync()
        }
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                assertEquals(original, edit)
                attempts.record()
                if (committed || phase == "retry") effects.record()
                if (phase == "kill") {
                    InstrumentationRegistry.getInstrumentation().sendStatus(1, Bundle().apply {
                        putString("boundary", args.getString("boundary"))
                    })
                    Process.killProcess(Process.myPid())
                    error("Expected process death")
                }
                return Outcome.Confirmed
            }

            override suspend fun check(id: UUID): Outcome {
                assertEquals(original.id, id)
                return when {
                    phase == "unknown" -> Outcome.Unknown
                    effects.exists() -> Outcome.Confirmed
                    else -> Outcome.SafeToRetry
                }
            }
        }
        if (phase == "kill") {
            val store = PairingStore.create(ui.activity, pairing, byteArrayOf(1))
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            assertEquals(WriteResult.Committed, store.save(id, store.text("tile").copy(content = "Green")))
            store.submissions.runOnce(receiver)
            error("Expected submission")
        }
        PairingStore.open(ui.activity, pairing).use { store ->
            if (phase == "unknown" || phase == "lookup") {
                assertEquals(SubmissionState.UNCERTAIN, store.read().pending.single().state)
                assertTrue(store.read().receipts.isEmpty())
                val model = offlineForm(ui.activity.resources, store.text("tile"), store::save)
                ui.setContent { EditForm(model, mapOf(Unit to "Color"), {}) }
                ui.onNodeWithText("Checking outcome").assertIsDisplayed()
                ui.onNodeWithText("Save").assertIsNotEnabled()
                assertEquals(WriteResult.Stale, store.save(UUID.randomUUID(), store.text("tile")))
            }
            // Advance to the persisted deadline after a safe lookup, across process death.
            val now = if (phase == "retry" && !committed) checkNotNull(store.submissions.nextRetry())
                else System.currentTimeMillis()
            store.submissions.runOnce(receiver, clock = { now })
            val state = store.read()
            when {
                phase == "unknown" -> assertEquals(SubmissionState.UNCERTAIN, state.pending.single().state)
                phase == "lookup" && !committed ->
                    assertEquals(SubmissionState.RETRY_WAIT, state.pending.single().state)
                else -> {
                    assertEquals(id, state.receipts.single().id)
                    assertTrue(state.pending.isEmpty())
                    assertTrue(store.text("tile").confirmed)
                }
            }
            val retried = !committed && (phase == "retry" || phase == "done")
            assertEquals(List(if (retried) 2 else 1) { id.toString() }, attempts.readLines())
            if (committed || retried) assertEquals(listOf(id.toString()), effects.readLines())
            else assertFalse(effects.exists())
        }
    }
}
