package org.freefsm.android.storage

import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Test

class OfflineSaveTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val original = Confirmed("fictional", "Original", "first")

    @Test fun staleFormCannotSkipThePendingPredecessor() {
        PairingStore.create(context, UUID.randomUUID(), byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(original), "cursor")
            val baseline = it.text(original.id)
            val first = UUID.randomUUID()
            assertEquals(WriteResult.Committed, it.save(first, baseline.copy(content = "Saved")))
            assertEquals(WriteResult.Stale, it.save(UUID.randomUUID(), baseline.copy(content = "Stale")))
            assertEquals(first, it.read().pending.single().id)
            assertEquals("Saved", it.text(original.id).content)
        }
    }

    @Test fun successiveEditsKeepTheirOwnGuardIntentAndDependency() {
        val pairing = UUID.randomUUID()
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        PairingStore.create(context, pairing, byteArrayOf(1)).use {
            it.replaceConfirmed(listOf(original), "cursor")
            assertEquals(WriteResult.Committed, it.save(first, it.text(original.id).copy(content = "π")))
            assertEquals(WriteResult.Committed, it.save(second, it.text(original.id).copy(content = "Next")))
            assertEquals(WriteResult.Failed, it.save(first, it.text(original.id).copy(content = "Replacement")))
            it.replaceConfirmed(listOf(original.copy(content = "Updated", revision = "later")), "new")
        }
        PairingStore.open(context, pairing).use {
            val state = it.read()
            assertEquals("Updated", state.confirmed.single().content)
            assertEquals("new", state.cursor)
            assertEquals(listOf(Edit(first, "fictional", "first", null, "π"),
                Edit(second, "fictional", "first", first, "Next")), state.edits)
            assertEquals(mapOf(first to "π", second to "Next"),
                state.pending.associate { row -> row.id to row.bytes.decodeToString() })
        }
    }
}
