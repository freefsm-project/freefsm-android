package org.freefsm.android.storage

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Test

class RetryQueueTest {
    @Test fun safeLookupAfterServerDelayKeepsTheRetryBudget() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID()
        var lookups = 0
        var sends = 0
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                sends++
                return Outcome.Unknown
            }
            override suspend fun check(id: UUID): Outcome =
                if (++lookups == 10) Outcome.SafeToRetry else Outcome.Transient(7_200_000)
        }
        PairingStore.create(context, UUID.randomUUID(), byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            store.save(id, store.text("tile").copy(content = "Green"))
            store.submissions.runOnce(receiver)
            var now = 0L
            repeat(9) {
                store.submissions.runOnce(receiver, clock = { now })
                now += 7_200_000
                assertEquals(now, store.submissions.nextRetry())
            }
            store.submissions.runOnce(receiver, manual = true, clock = { now - 1 })
            assertEquals(9, lookups)
            store.submissions.runOnce(receiver, clock = { now })
            assertEquals(10, lookups)
            assertNull(store.submissions.nextRetry())
            store.submissions.runOnce(receiver, manual = true, clock = { now + 1 })
            store.submissions.runOnce(receiver, clock = { now + 3_600_000 })
            assertEquals(1, sends)
            assertEquals(SubmissionState.RETRY_WAIT, store.read().pending.single().state)
        }
    }

    @Test fun delayedReceiptLookupNeverAuthorizesResubmission() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID()
        var lookups = 0
        var sends = 0
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                sends++
                return Outcome.Unknown
            }
            override suspend fun check(id: UUID): Outcome =
                if (++lookups == 1) Outcome.Transient(60_000) else Outcome.Confirmed
        }
        PairingStore.create(context, UUID.randomUUID(), byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            assertEquals(WriteResult.Committed, it.save(id, it.text("tile").copy(content = "Green")))
            it.submissions.runOnce(receiver)
            it.submissions.runOnce(receiver, clock = { 1000L })
            assertTrue(it.text("tile").checking)
            it.submissions.runOnce(receiver, manual = true, clock = { 60_999L })
            assertEquals(1, lookups)
            it.submissions.runOnce(receiver, clock = { 61_000L })
            assertEquals(id, it.read().receipts.single().id)
            assertEquals(1, sends)
        }
    }

    @Test fun manualWakeCannotBypassThrottleAndExhaustionPreservesOriginal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pairing = UUID.randomUUID()
        val id = UUID.randomUUID()
        var now = 1000L
        val attempts = mutableListOf<Edit>()
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                attempts.add(edit)
                return if (attempts.size <= 10) Outcome.Transient(7_200_000) else Outcome.Confirmed
            }
            override suspend fun check(id: UUID) = error("Known safe retry")
        }
        PairingStore.create(context, pairing, byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            assertEquals(WriteResult.Committed, it.save(id, it.text("tile").copy(content = "Green")))
            it.submissions.runOnce(receiver, clock = { now })
        }
        PairingStore.open(context, pairing).use {
            now += 7_199_999
            it.submissions.runOnce(receiver, manual = true, clock = { now })
            assertEquals(1, attempts.size)
            now++
            repeat(9) { _ ->
                it.submissions.runOnce(receiver, clock = { now })
                now += 7_200_000
            }
            it.submissions.runOnce(receiver, clock = { now })
            assertEquals(10, attempts.size)
            assertEquals(id, it.read().pending.single().id)
            assertEquals("Green", it.text("tile").content)
            it.submissions.runOnce(receiver, manual = true, clock = { now })
            assertEquals(List(11) { Edit(id, "tile", "guard", null, "Green") }, attempts)
            assertEquals(id, it.read().receipts.single().id)
        }
    }
}
