package org.freefsm.android.storage

import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Test

class SubmissionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pairing = UUID.randomUUID()

    @Test fun competingWakeupsShareTwoSlotsAndNeverReclaimLiveWork() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val active = AtomicInteger()
        val attempts = ConcurrentLinkedQueue<UUID>()
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                attempts.add(edit.id)
                val count = active.incrementAndGet()
                assertTrue(count <= 2)
                if (count == 2) entered.complete(Unit)
                release.await()
                active.decrementAndGet()
                return Outcome.Confirmed
            }

            override suspend fun check(id: UUID): Outcome = error("Live work was reclaimed")
        }
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            val rows = List(5) { Confirmed("tile$it", "Blue", "original") }
            store.replaceConfirmed(rows, "cursor")
            val ids = rows.map {
                val id = UUID.randomUUID()
                assertEquals(WriteResult.Committed, store.save(id, store.text(it.id).copy(content = "Green")))
                id
            }
            withTimeout(10000) {
                val foreground = launch { store.submissions.runOnce(receiver) }
                entered.await()
                PairingStore.open(context, pairing).use { worker ->
                    worker.submissions.runOnce(receiver)
                    assertEquals(2, worker.read().pending.count { it.state == SubmissionState.IN_FLIGHT })
                    assertEquals(2, attempts.size)
                }
                release.complete(Unit)
                foreground.join()
            }
            assertEquals(ids.toSet(), attempts.toSet())
            assertEquals(ids.size, attempts.size)
            assertEquals(ids.toSet(), store.read().receipts.map { it.id }.toSet())
            store.replaceConfirmed(listOf(Confirmed("tile0", "Yellow", "new")), "updated")
            assertEquals("Yellow", store.text("tile0").content)
            assertEquals("new", store.text("tile0").revision)
            assertEquals(WriteResult.Failed, store.save(ids.first(), store.text("tile0")))
        }
    }

    @Test fun lostResponseRequiresOriginalReceiptBeforeDescendant() = runBlocking {
        val first = UUID.randomUUID()
        val next = UUID.randomUUID()
        val effects = mutableListOf<Edit>()
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                effects.add(edit)
                throw IOException()
            }

            override suspend fun check(id: UUID): Outcome {
                assertEquals(first, id)
                return Outcome.Confirmed
            }
        }
        PairingStore.create(context, pairing, byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(Confirmed("tile", "Blue", "original")), "cursor")
            assertEquals(WriteResult.Committed, it.save(first, it.text("tile").copy(content = "Green")))
            assertEquals(WriteResult.Committed, it.save(next, it.text("tile").copy(content = "Red")))
            it.submissions.runOnce(receiver)
            assertTrue(it.text("tile").checking)
            assertEquals(WriteResult.Stale, it.save(UUID.randomUUID(), it.text("tile")))
            assertTrue(it.read().receipts.isEmpty())
        }
        PairingStore.open(context, pairing).use {
            it.submissions.runOnce(receiver)
            assertEquals(listOf(Edit(first, "tile", "original", null, "Green")), effects)
            assertEquals(first, it.read().receipts.single().id)
            assertEquals(next, it.read().pending.single().id)
            assertEquals("Red", it.text("tile").content)
            assertEquals("Blue", it.read().confirmed.single().content)
            it.replaceConfirmed(listOf(Confirmed("tile", "Green", "new")), "updated")
            assertEquals("Red", it.text("tile").content)
            assertEquals("original", it.text("tile").revision)
            assertEquals(first, it.read().edits.single { edit -> edit.id == next }.previous)
        }
    }
}
