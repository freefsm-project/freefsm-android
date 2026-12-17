package org.freefsm.android.storage

import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freefsm.android.storage.SubmissionState.*

/** Controlled domain boundary. Unknown, including an unavailable receipt, never authorizes a send. */
internal interface SubmissionReceiver {
    suspend fun submit(edit: Edit): Outcome
    suspend fun check(id: UUID): Outcome
}

internal enum class Outcome { Confirmed, SafeToRetry, Unknown }

internal class Submissions(private val pairing: UUID, private val database: PairingDatabase) {
    private val records = database.records()

    // Foreground and WorkManager share the app process. A second store opening in that
    // process must not recover a live submission as if the process had died.
    private companion object {
        val active = ConcurrentHashMap.newKeySet<UUID>()
    }

    init {
        exclusively { records.recover() }
    }

    private inline fun exclusively(block: () -> Unit) {
        if (!active.add(pairing)) return
        try {
            block()
        } finally {
            active.remove(pairing)
        }
    }

    suspend fun runOnce(receiver: SubmissionReceiver) = withContext(Dispatchers.IO) {
        exclusively {
            records.recover()
            // One snapshot per pass: never spin on unknown outcomes or retry in this pass.
            val ready = ConcurrentLinkedQueue(records.ready())
            coroutineScope {
                repeat(2) {
                    launch {
                        while (isActive) attempt(ready.poll() ?: break, receiver)
                    }
                }
            }
        }
    }

    private suspend fun attempt(edit: Edit, receiver: SubmissionReceiver) {
        val id = edit.id
        val prior = records.state(id)
        if (prior != UNCERTAIN && prior != PENDING && prior != RETRY_WAIT) return
        if (records.transition(id, prior, IN_FLIGHT) != 1) return
        var outcome = Outcome.Unknown
        try {
            outcome = if (prior == UNCERTAIN) receiver.check(id) else receiver.submit(edit)
        } catch (_: IOException) {
            // A transport failure says nothing about whether the effect committed.
        } finally {
            database.runInTransaction {
                val state = when (outcome) {
                    Outcome.Unknown -> UNCERTAIN
                    Outcome.SafeToRetry -> RETRY_WAIT
                    Outcome.Confirmed -> CONFIRMED
                }
                check(records.transition(id, IN_FLIGHT, state) == 1)
                if (state == CONFIRMED) records.insert(CompletedReceipt(id, System.currentTimeMillis()))
            }
        }
    }
}
