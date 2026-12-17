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

internal sealed interface Outcome {
    data object Confirmed : Outcome
    data object SafeToRetry : Outcome
    data object Unknown : Outcome
    data class Transient(val serverDelayMillis: Long = 0) : Outcome
}

internal class Submissions(private val pairing: UUID, private val database: PairingDatabase) {
    private val records = database.records()
    private val policy = RetryPolicy()
    fun nextRetry() = records.nextRetry(AUTOMATIC_LIMIT)
    fun hasOutstanding() = records.hasOutstanding()

    // Foreground and WorkManager share the app process. A second store opening in that
    // process must not recover a live submission as if the process had died.
    private companion object {
        const val AUTOMATIC_LIMIT = 10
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

    suspend fun runOnce(
        receiver: SubmissionReceiver,
        manual: Boolean = false,
        clock: () -> Long = System::currentTimeMillis,
    ) = withContext(Dispatchers.IO) {
        exclusively {
            records.recover()
            // One snapshot per pass: never spin on unknown outcomes or retry in this pass.
            val ready = ConcurrentLinkedQueue(records.ready())
            coroutineScope {
                repeat(2) {
                    launch {
                        while (isActive) attempt(ready.poll() ?: break, receiver, manual, clock)
                    }
                }
            }
        }
    }

    private suspend fun attempt(edit: Edit, receiver: SubmissionReceiver, manual: Boolean, clock: () -> Long) {
        val id = edit.id
        val retry = records.retry(id)
        if (retry != null && (clock() < retry.dueMillis || (!manual && retry.failures >= AUTOMATIC_LIMIT))) return
        val prior = records.state(id)
        if (prior != UNCERTAIN && prior != PENDING && prior != RETRY_WAIT) return
        if (records.transition(id, prior, IN_FLIGHT) != 1) return
        var outcome: Outcome = Outcome.Unknown
        try {
            outcome = if (prior == UNCERTAIN) receiver.check(id) else receiver.submit(edit)
        } catch (_: IOException) {
            // A transport failure says nothing about whether the effect committed.
        } finally {
            database.runInTransaction {
                val state = when (outcome) {
                    Outcome.Unknown -> UNCERTAIN
                    Outcome.SafeToRetry -> RETRY_WAIT
                    is Outcome.Transient -> if (prior == UNCERTAIN) UNCERTAIN else RETRY_WAIT
                    Outcome.Confirmed -> CONFIRMED
                }
                check(records.transition(id, IN_FLIGHT, state) == 1)
                val transient = outcome as? Outcome.Transient
                if (transient != null || (prior != UNCERTAIN && outcome == Outcome.SafeToRetry)) {
                    val failures = ((retry?.failures ?: 0) + 1).coerceAtMost(AUTOMATIC_LIMIT)
                    val delay = policy.delayMillis(failures, transient?.serverDelayMillis ?: 0)
                    val now = clock()
                    records.defer(RetryWindow(id, failures, now + minOf(delay, Long.MAX_VALUE - now)))
                } else {
                    records.clearRetry(id)
                }
                if (state == CONFIRMED) records.insert(CompletedReceipt(id, System.currentTimeMillis()))
            }
        }
    }
}
