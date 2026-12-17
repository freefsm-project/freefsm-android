package org.freefsm.proof.storage

import android.app.Instrumentation
import android.database.sqlite.SQLiteException
import android.os.Bundle
import javax.crypto.AEADBadTagException

class StorageProof : Instrumentation() {
    private lateinit var phase: String

    override fun onCreate(arguments: Bundle) {
        phase = requireNotNull(arguments.getString("phase"))
        start()
    }

    override fun onStart() {
        val store = ProtectedStore(targetContext)
        val intent = "Job 73\nField Notes: Δ 3.20 °C\u0000".encodeToByteArray()
        val credential = "fictional-pairing-secret".encodeToByteArray()
        if (phase == "seed") store.save(intent, credential)
        if (phase == "rollback") {
            check(store.schemaVersion() == 1)
            val error = runCatching { store.pending(interruptMigration = true) }.exceptionOrNull()
            check(generateSequence(error) { it.cause }.any { it is InterruptedMigration })
            check(store.schemaVersion() == 1)
            check(store.credential().contentEquals(credential))
            finish(-1, Bundle().apply { putString("passed", phase) })
            return
        }
        check(store.pending().contentEquals(intent))
        check(store.credential().contentEquals(credential))
        check(runCatching { store.credentialWithDatabaseKey() }.exceptionOrNull() is AEADBadTagException)
        check(runCatching { store.databaseKeyFromOtherPairing() }.exceptionOrNull() is AEADBadTagException)
        val version = if (phase.startsWith("upgrade")) 2 else 1
        check(store.schemaVersion() == version)
        val failure = runCatching { store.schemaVersion(otherPairing = true) }.exceptionOrNull()
        check(failure is SQLiteException && failure.message.orEmpty().contains("not a database", ignoreCase = true)) {
            "Expected SQLCipher key rejection, got $failure"
        }
        check(store.pending().contentEquals(intent))
        finish(-1, Bundle().apply { putString("passed", phase) })
    }
}
