package org.freefsm.android.storage

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.runBlocking
import org.freefsm.android.FreeFsmApplication
import org.freefsm.android.MainActivity
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SyncTriggerTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun transientSaveRetriesWithoutAnotherUserAction() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FreeFsmApplication
        val pairing = UUID.randomUUID()
        val id = UUID.randomUUID()
        val times = ConcurrentLinkedQueue<Long>()
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                times.add(System.currentTimeMillis())
                return if (times.size == 1) Outcome.Transient() else Outcome.Confirmed
            }
            override suspend fun check(id: UUID) = error("Not uncertain")
        }
        PairingStore.create(app, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            app.sync.account = { SyncAccount(pairing, receiver) }
            try {
                assertEquals(WriteResult.Committed, store.save(id, store.text("tile").copy(content = "Green")))
                ui.waitUntil(90_000) { store.read().receipts.singleOrNull()?.id == id }
                assertEquals(2, times.size)
                assertTrue(times.last() - times.first() >= 15_000)
            } finally {
                app.sync.account = { null }
            }
        }
    }

    @Test fun openThenDurableSaveThenSyncNowReconcileOriginalWork() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FreeFsmApplication
        val pairing = UUID.randomUUID()
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        val attempts = ConcurrentLinkedQueue<UUID>()
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                attempts.add(edit.id)
                return if (edit.id == first) Outcome.Confirmed else Outcome.Transient(7_200_000)
            }
            override suspend fun check(id: UUID) = error("No uncertain outcome")
        }
        PairingStore.create(app, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            fun save(id: UUID, text: String) {
                assertEquals(WriteResult.Committed, store.save(id, store.text("tile").copy(content = text)))
            }
            save(first, "Green")
            app.sync.account = { SyncAccount(pairing, receiver) }
            try {
                ActivityScenario.launch(MainActivity::class.java).use {
                    ui.waitUntil(10_000) { store.read().receipts.singleOrNull()?.id == first }
                    save(second, "Red")
                    ui.waitUntil(10_000) { store.submissions.nextRetry() != null }
                    ui.onNode(hasText("Sync") and hasClickAction()).performClick()
                    ui.onNodeWithText("Sync now").performClick()
                    ui.waitUntil(10_000) {
                        ui.onAllNodesWithText("Waiting to retry").fetchSemanticsNodes().isNotEmpty()
                    }
                    assertEquals(listOf(first, second), attempts.toList())
                    assertEquals(second, store.read().pending.single().id)
                }
            } finally {
                app.sync.account = { null }
            }
        }
    }

    @Test fun syncNowResumesAnExhaustedEdit() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FreeFsmApplication
        val pairing = UUID.randomUUID()
        val id = UUID.randomUUID()
        val receiver = object : SubmissionReceiver {
            var attempts = 0
            override suspend fun submit(edit: Edit): Outcome =
                if (++attempts <= 10) Outcome.Transient() else Outcome.Confirmed
            override suspend fun check(id: UUID) = error("Not uncertain")
        }
        PairingStore.create(app, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            assertEquals(WriteResult.Committed, store.save(id, store.text("tile").copy(content = "Green")))
            runBlocking {
                repeat(10) { hour -> store.submissions.runOnce(receiver, clock = { hour * 3_600_000L }) }
            }
            app.sync.account = { SyncAccount(pairing, receiver) }
            try {
                ActivityScenario.launch(MainActivity::class.java).use {
                    ui.onNode(hasText("Sync") and hasClickAction()).performClick()
                    assertEquals(id, store.read().pending.single().id)
                    ui.onNodeWithText("Sync now").performClick()
                    ui.waitUntil(10_000) { store.read().receipts.singleOrNull()?.id == id }
                    assertEquals(11, receiver.attempts)
                }
            } finally {
                app.sync.account = { null }
            }
        }
    }
}
