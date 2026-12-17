package org.freefsm.android.storage

import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.UUID
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReconciliationTest {
    @Test fun acrossBoot() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(app.packageName.endsWith(".scheduling") && args.containsKey("phase"))
        val marker = app.filesDir.resolve("fictional")
        val ledger = app.filesDir.resolve("effects")
        val id = UUID.fromString(args.getString("operation"))
        when (args.getString("phase")) {
            "seed" -> {
                val pairing = UUID.randomUUID()
                PairingStore.create(app, pairing, byteArrayOf(1)).use {
                    it.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
                    assertEquals(WriteResult.Committed, it.save(id, it.text("tile").copy(content = "Red")))
                }
                ledger.writeText("")
                marker.writeText(pairing.toString())
            }
            "queued", "confirmed" -> {
                val info = WorkManager.getInstance(app).getWorkInfosForUniqueWork("reconcile").get().single()
                assertEquals(1_800_000L, info.periodicityInfo!!.repeatIntervalMillis)
                assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
                assertEquals(WorkInfo.State.ENQUEUED, info.state)
                PairingStore.open(app, UUID.fromString(marker.readText())).use {
                    if (args.getString("phase") == "queued") {
                        assertEquals(id, it.read().pending.single().id)
                        assertTrue(ledger.readLines().isEmpty())
                    } else {
                        assertEquals(listOf(id.toString()), ledger.readLines())
                        assertEquals(id, it.read().receipts.single().id)
                        assertTrue(it.read().pending.isEmpty())
                        marker.delete()
                    }
                }
            }
            else -> error("Unknown phase")
        }
    }
}
