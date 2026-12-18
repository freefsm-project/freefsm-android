package org.freefsm.android.storage

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.WriteResult
import org.freefsm.android.storage.SubmissionState.*
import org.junit.Assert.*
import org.junit.Test

class BatchTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pairing = UUID.randomUUID()
    private val batches = mutableListOf<List<Edit>>()
    private val sizes = mutableListOf<Int>()
    private val checks = mutableListOf<UUID>()
    private val missing = mutableSetOf<UUID>()
    private val outcomes = mutableMapOf<UUID, Outcome>()
    private var preparing: (List<Edit>) -> Unit = {}
    private var beforeSend: () -> Unit = {}

    private fun PairingStore.edit(target: String, content: String): UUID {
        val id = UUID.randomUUID()
        assertEquals(WriteResult.Committed, save(id, text(target).copy(content = content)))
        return id
    }

    private val receiver = object : BatchReceiver {
        override fun prepare(edits: List<Edit>): PreparedBatch {
            preparing(edits)
            // Controlled JSON string array, not a FreeFSM encoding. File bytes never enter it.
            val json = edits.joinToString(",", "[", "]") { org.json.JSONObject.quote(it.content) }
            return PreparedBatch(json.encodeToByteArray()) {
                beforeSend()
                sizes.add(it.size)
                batches.add(edits)
                edits.filterNot { it.id in missing }.associate { it.id to (outcomes[it.id] ?: Outcome.Confirmed) }
            }
        }

        override suspend fun check(id: UUID): Outcome {
            assertTrue(id in missing)
            checks.add(id)
            return outcomes.getValue(id)
        }
    }

    @Test fun manualBatchCannotBypassServerDelayButIndependentEditProceeds() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf("a", "b").map { Confirmed(it, "Blue", "guard") }, "cursor")
            val a = store.edit("a", "first")
            outcomes[a] = Outcome.Transient(7_200_000)
            store.submissions.runOnce(receiver, clock = { 0L })
            val child = store.edit("a", "second")
            val b = store.edit("b", "third")
            outcomes.clear()
            store.submissions.runOnce(receiver, manual = true, clock = { 7_199_999L })
            assertEquals(listOf(a, b), batches.flatten().map { it.id })
            store.submissions.runOnce(receiver, clock = { 7_200_000L })
            assertEquals(listOf(a, child), batches.last().map { it.id })
            assertEquals(mapOf(a to 7_200_000L, child to 7_200_000L, b to 7_199_999L),
                store.read().receipts.associate { it.id to it.completedAtMillis })
            assertFalse(store.submissions.hasOutstanding())
        }
    }

    @Test fun safeLookupDefersTheOriginalBatchEditUntilDue() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("a", "Blue", "guard")), "cursor")
            val id = store.edit("a", "first")
            missing.add(id)
            store.submissions.runOnce(receiver)
            outcomes[id] = Outcome.SafeToRetry
            store.submissions.runOnce(receiver, clock = { 1000L })
            assertEquals(listOf(id), checks)
            val due = checkNotNull(store.submissions.nextRetry())
            assertTrue(due in 16_000L..31_000L)
            missing.clear()
            outcomes.clear()
            store.submissions.runOnce(receiver, manual = true, clock = { due - 1 })
            assertEquals(1, batches.size)
            store.submissions.runOnce(receiver, clock = { due })
            assertEquals(List(2) { Edit(id, "a", "guard", null, "first") }, batches.flatten())
            assertEquals(CompletedReceipt(id, due), store.read().receipts.single())
            assertNull(store.submissions.nextRetry())
        }
    }

    @Test fun partialReplyRequiresLookupEvenWhenParentRejected() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf("a", "b").map { Confirmed(it, "Blue", "guard") }, "cursor")
            val a = store.edit("a", "first")
            val child = store.edit("a", "second")
            val b = store.edit("b", "third")
            outcomes[a] = Outcome.Rejected
            missing.add(child)
            store.submissions.runOnce(receiver)
            assertEquals(UNCERTAIN, store.read().pending.single { it.id == child }.state)
            outcomes[child] = Outcome.SafeToRetry
            PairingStore.open(context, pairing).use { reopened ->
                reopened.submissions.runOnce(receiver)
                assertEquals(listOf(child), checks)
                assertEquals(listOf(a, child, b), batches.single().map { it.id })
                assertEquals(b, reopened.read().receipts.single().id)
                assertEquals(BLOCKED, reopened.read().pending.single { it.id == child }.state)
                assertNull(reopened.submissions.cancellation(child))
            }
        }
    }

    @Test fun cancellationWhileSizingCannotSendStaleBatchOrSkipIndependentEdit() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf("a", "b").map { Confirmed(it, "Blue", "guard") }, "cursor")
            val a = store.edit("a", "first")
            val child = store.edit("a", "second")
            val b = store.edit("b", "third")
            preparing = {
                if (it.size == 3) {
                    assertTrue(store.submissions.cancel(store.submissions.cancellation(a)!!))
                }
            }
            store.submissions.runOnce(receiver)
            assertEquals(listOf(b), batches.flatten().map { it.id })
            assertEquals(b, store.read().receipts.single().id)
            assertEquals(child, store.read().pending.single().id)
            assertTrue(store.submissions.hasOutstanding())
            val refreshed = listOf("a", "b").map { Confirmed(it, "Yellow", "new") }
            store.replaceConfirmed(refreshed, "refresh")
            assertEquals(listOf(a, child), store.read().edits.map { it.id })
            assertTrue(store.submissions.cancel(store.submissions.cancellation(child)!!))
            assertFalse(store.submissions.hasOutstanding())
            store.replaceConfirmed(refreshed, "again")
            assertTrue(store.read().edits.isEmpty())
            assertTrue(store.read().pending.isEmpty())
        }
    }

    @Test fun cancellationRechecksImpactAndCannotUndoStartedWork() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf("a", "b", "c").map { Confirmed(it, "Blue", "guard") }, "cursor")
            val a = store.edit("a", "first")
            val stale = store.submissions.cancellation(a)!!
            val child = store.edit("a", "second")
            val last = store.edit("a", "third")
            assertFalse(store.submissions.cancel(stale))
            val impact = store.submissions.cancellation(a)!!
            assertEquals(listOf(child, last), impact.needsReview.map { it.id })
            assertTrue(store.submissions.cancel(impact))
            val b = store.edit("b", "fourth")
            val c = store.edit("c", "fifth")
            val late = store.submissions.cancellation(b)!!
            beforeSend = {
                assertFalse(store.submissions.cancel(late))
                assertEquals(setOf(b, c), store.read().pending.filter { it.state == IN_FLIGHT }.map { it.id }.toSet())
            }
            outcomes[b] = Outcome.SafeToRetry
            outcomes[c] = Outcome.Unknown
            store.submissions.runOnce(receiver)
            PairingStore.open(context, pairing).use { reopened ->
                assertEquals(listOf(b, c), batches.single().map { it.id })
                assertEquals(mapOf(child to BLOCKED_UNSENT, last to BLOCKED_UNSENT,
                    b to RETRY_WAIT, c to UNCERTAIN), reopened.read().pending.associate { it.id to it.state })
                for (id in listOf(a, b, c)) assertNull(reopened.submissions.cancellation(id))
                for (id in listOf(last, child)) {
                    assertTrue(reopened.submissions.cancel(reopened.submissions.cancellation(id)!!))
                }
                assertEquals("Blue", reopened.text("a").content)
                assertNull(reopened.text("a").previous)
                assertEquals(WriteResult.Failed, reopened.save(a, reopened.text("a")))
            }
        }
    }

    @Test fun failedBranchesStopButIndependentWorkAndOriginalGuardsSurviveRestart() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf("a", "b", "c", "d").map { Confirmed(it, "Blue", "guard") }, "cursor")
            val a = store.edit("a", "first")
            val child = store.edit("a", "second")
            val last = store.edit("a", "third")
            val b = store.edit("b", "fourth")
            val tooLarge = store.edit("c", "x".repeat(1048573))
            val waiting = store.edit("c", "fifth")
            val ok = store.edit("d", "sixth")
            val original = store.read().edits
            outcomes.putAll(mapOf(a to Outcome.Rejected, child to Outcome.Blocked,
                last to Outcome.Blocked, b to Outcome.Conflict))
            store.submissions.runOnce(receiver)
            PairingStore.open(context, pairing).use { reopened ->
                reopened.submissions.runOnce(receiver)
                assertEquals(listOf(a, child, last, b, ok), batches.flatten().map { it.id })
                val state = reopened.read()
                assertEquals(original, state.edits)
                assertEquals(ok, state.receipts.single().id)
                assertEquals(mapOf(a to REJECTED, child to BLOCKED, last to BLOCKED, b to CONFLICT,
                    tooLarge to TOO_LARGE, waiting to BLOCKED_UNSENT), state.pending.associate { it.id to it.state })
                for (target in listOf("a", "b", "c")) assertTrue(reopened.text(target).needsReview)
                assertFalse(reopened.text("d").needsReview)
            }
        }
    }

    @Test fun splitsAtOneHundredAndExactDecodedUtf8Limit() = runBlocking {
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            val ids = List(101) { store.edit("tile", "$it") }
            // ["100","…"] has 10 bytes of framing and first value.
            val last = store.edit("tile", "é".repeat(524283))
            val overflow = store.edit("tile", "extra")
            store.submissions.runOnce(receiver)
            assertEquals(listOf(100, 2, 1), batches.map { it.size })
            assertEquals(1048576, sizes[1])
            assertEquals(ids + last + overflow, batches.flatten().map { it.id })
            assertEquals(103, store.read().receipts.size)
        }
    }
}
