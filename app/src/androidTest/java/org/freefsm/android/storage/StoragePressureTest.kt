package org.freefsm.android.storage

import android.database.sqlite.SQLiteFullException
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Test

class StoragePressureTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pairing = UUID.randomUUID()
    private val original = Confirmed("Job", "Original", "revision")

    @Test fun ninetyDaysOfEvidenceThenCleanupWithoutReplayOrJobExpiry() = runBlocking {
        val id = UUID.randomUUID()
        val receiver = object : SubmissionReceiver {
            var submissions = 0
            override suspend fun submit(edit: Edit): Outcome {
                submissions++
                return Outcome.Confirmed
            }
            override suspend fun check(id: UUID): Outcome = error("Already confirmed")
        }
        val completed = 1_700_000_000_000L
        val boundary = completed + 7_776_000_000L
        PairingStore.create(context, pairing, byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(original), "cursor")
            assertEquals(WriteResult.Committed, it.save(id, it.text("Job").copy(content = "Saved")))
            it.submissions.runOnce(receiver, clock = { completed })
        }
        PairingStore.open(context, pairing).use {
            assertEquals(CompletedReceipt(id, completed), it.read().receipts.single())
            it.pruneReceipts(boundary)
            assertEquals(id, it.read().receipts.single().id)
            it.pruneReceipts(boundary + 1)
        }
        PairingStore.open(context, pairing).use {
            assertTrue(it.read().receipts.isEmpty())
            assertEquals(listOf(original), it.read().confirmed)
            assertEquals("cursor", it.read().cursor)
            assertTrue(it.text("Job").confirmed)
            assertEquals(WriteResult.Failed, it.save(id, it.text("Job")))
            it.submissions.runOnce(receiver)
            assertEquals(1, receiver.submissions)
        }
    }

    @Test fun pendingAndUncertainDescendantKeepWholeChainUntilResolution() = runBlocking {
        val chain = List(3) { UUID.randomUUID() }
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit) =
                if (edit.id == chain.last()) Outcome.Unknown else Outcome.Confirmed
            override suspend fun check(id: UUID): Outcome {
                assertEquals(chain.last(), id)
                return Outcome.Confirmed
            }
        }
        val later = PairingStore.create(context, pairing, byteArrayOf(1)).use {
            val rows = listOf(original, original.copy(id = "Independent"))
            it.replaceConfirmed(rows, "cursor")
            for (id in chain) {
                assertEquals(WriteResult.Committed, it.save(id, it.text("Job").copy(content = id.toString())))
            }
            assertEquals(WriteResult.Committed, it.save(UUID.randomUUID(), it.text("Independent")))
            repeat(2) { _ -> it.submissions.runOnce(receiver) }
            assertEquals(3, it.read().receipts.size)
            it.replaceConfirmed(rows, "refresh")
            val later = System.currentTimeMillis() + 8_640_000_000L
            it.pruneReceipts(later)
            assertEquals(chain.take(2).toSet(), it.read().receipts.map { row -> row.id }.toSet())
            it.submissions.runOnce(receiver)
            later
        }
        PairingStore.open(context, pairing).use {
            it.pruneReceipts(later)
            assertTrue(it.text("Job").checking)
            assertEquals(chain.take(2).toSet(), it.read().receipts.map { row -> row.id }.toSet())
            it.submissions.runOnce(receiver)
            assertEquals(3, it.read().receipts.size)
            it.pruneReceipts(later)
            assertTrue(it.read().receipts.isEmpty())
            assertTrue(it.read().pending.isEmpty())
        }
    }

    @Test fun retryAfterOldestDownloadIsEnoughCommitsOnceAndKeepsNewerCopy() {
        val newest = File.createTempFile("new", null, context.cacheDir)
        val oldest = File.createTempFile("old", null, context.cacheDir)
        val copies = listOf(
            DownloadCopy(newest, 20, pinned = false, pendingUpload = false),
            DownloadCopy(oldest, 10, pinned = false, pendingUpload = false),
        )
        val id = UUID.randomUUID()
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(original), "cursor")
            val change = store.text("Job").copy(content = "Saved")
            assertEquals(WriteResult.Committed, store.save(id, change, copies) {
                if (oldest.exists()) throw SQLiteFullException()
            })
        }
        assertTrue(newest.exists())
        assertFalse(oldest.exists())
        PairingStore.open(context, pairing).use {
            assertEquals(id, it.read().pending.single().id)
            assertEquals("Saved", it.text("Job").content)
        }
    }

    @Test fun fullSaveReclaimsOnlyUnprotectedCopiesAndPreservesPriorWork() {
        val first = UUID.randomUUID()
        val pinned = File.createTempFile("pin", null, context.cacheDir)
        val upload = File.createTempFile("upload", null, context.cacheDir)
        val unused = File.createTempFile("unused", null, context.cacheDir)
        val copies = listOf(
            DownloadCopy(upload, 0, pinned = false, pendingUpload = false),
            DownloadCopy(pinned, 1, pinned = true, pendingUpload = false),
            DownloadCopy(upload, 2, pinned = false, pendingUpload = true),
            DownloadCopy(unused, 3, pinned = false, pendingUpload = false),
        )
        PairingStore.create(context, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(original), "cursor")
            assertEquals(WriteResult.Committed, store.save(first, store.text("Job").copy(content = "First")))
            val change = store.text("Job").copy(content = "Second")
            val second = UUID.randomUUID()
            assertEquals(WriteResult.Full, store.save(second, change, copies) {
                throw SQLiteFullException()
            })
        }
        assertFalse(unused.exists())
        assertTrue(pinned.exists() && upload.exists())
        PairingStore.open(context, pairing).use {
            val state = it.read()
            assertEquals(listOf(original), state.confirmed)
            assertEquals("cursor", state.cursor)
            assertEquals(first, state.pending.single().id)
            assertArrayEquals("First".toByteArray(), state.pending.single().bytes)
            assertEquals(first, state.edits.single().id)
            assertEquals("First", it.text("Job").content)
        }
    }
}
