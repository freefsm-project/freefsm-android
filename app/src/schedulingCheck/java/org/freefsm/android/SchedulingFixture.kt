package org.freefsm.android

import java.util.UUID
import org.freefsm.android.storage.*

/** Isolated APK only. Count every effect, including duplicates, across process loss. */
class SchedulingFixture : FreeFsmApplication() {
    override fun onCreate() {
        super.onCreate()
        val marker = filesDir.resolve("fictional")
        if (!marker.isFile) return
        val pairing = UUID.fromString(marker.readText())
        val receiver = object : SubmissionReceiver {
            override suspend fun submit(edit: Edit): Outcome {
                check(edit == Edit(edit.id, "tile", "guard", null, "Red"))
                filesDir.resolve("effects").appendText("${edit.id}\n")
                return Outcome.Confirmed
            }
            override suspend fun check(id: UUID) = Outcome.Unknown
        }
        sync.account = { if (marker.isFile) SyncAccount(pairing, receiver) else null }
    }
}
