package org.freefsm.android.storage

import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freefsm.android.storage.SubmissionState.*

/** Controlled domain boundary. Unknown, including an unavailable receipt, never authorizes a send. */
internal interface SubmissionReceiver {
    suspend fun submit(edit: Edit): Outcome
    suspend fun check(id: UUID): Outcome
}

/** Prepare without I/O. Measure the entire uncompressed JSON including framing,
 * excluding separate File streams. Send exactly the measured request. */
internal class PreparedBatch(
    private val decodedJson: ByteArray,
    private val transmit: suspend (ByteArray) -> Map<UUID, Outcome>,
) {
    val fits get() = decodedJson.size in 1..1_048_576

    suspend fun send(): Map<UUID, Outcome> {
        check(fits)
        return transmit(decodedJson)
    }
}

internal interface BatchReceiver : SubmissionReceiver {
    fun prepare(edits: List<Edit>): PreparedBatch

    override suspend fun submit(edit: Edit): Outcome =
        prepare(listOf(edit)).send()[edit.id] ?: Outcome.Unknown
}

internal data class Cancellation(val unsubmitted: Edit, val needsReview: List<Edit>)

internal sealed interface Outcome {
    data object Confirmed : Outcome
    data object SafeToRetry : Outcome
    data object Unknown : Outcome
    data object Rejected : Outcome
    data object Conflict : Outcome
    data object Blocked : Outcome
    data class Transient(val serverDelayMillis: Long = 0) : Outcome
}

internal class Submissions(private val pairing: UUID, private val database: PairingDatabase) {
    private val records = database.records()
    private val policy = RetryPolicy()
    fun nextRetry() = records.nextRetry(AUTOMATIC_LIMIT)
    fun outstandingStates() = records.outstandingStates()
    fun hasOutstanding() = outstandingStates().isNotEmpty()

    // Foreground and WorkManager share the app process. A second store opening in that
    // process must not recover a live submission as if the process had died.
    private companion object {
        const val AUTOMATIC_LIMIT = 10
        val active = ConcurrentHashMap.newKeySet<UUID>()
    }

    init {
        exclusively { records.recover() }
    }

    private fun impact(id: UUID) = records.unsubmitted(id)?.let { Cancellation(it, records.affected(id)) }

    fun cancellation(id: UUID): Cancellation? = database.runInTransaction<Cancellation?> { impact(id) }

    /** A stale preview cannot cancel newly claimed work or silently strand a new follow-up. */
    fun cancel(reviewed: Cancellation): Boolean = database.runInTransaction<Boolean> {
        val id = reviewed.unsubmitted.id
        if (impact(id) != reviewed) return@runInTransaction false
        check(records.transition(id, records.state(id), CANCELLED) == 1)
        records.blockDescendants(id)
        true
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
            if (receiver is BatchReceiver) {
                ordered(receiver, manual, clock)
                return@exclusively
            }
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

    private suspend fun ordered(receiver: BatchReceiver, manual: Boolean, clock: () -> Long) {
        var batch = emptyList<Edit>()
        var request: PreparedBatch? = null
        suspend fun flush() {
            var prepared = request ?: return
            while (batch.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                if (!prepared.fits) break
                val remaining = claim(batch)
                if (remaining == batch) {
                    send(batch, prepared, clock)
                    break
                }
                // Cancellation won the race. Never transmit the stale encoding.
                batch = remaining
                if (batch.isNotEmpty()) prepared = receiver.prepare(batch)
            }
            batch = emptyList()
            request = null
        }

        for (edit in records.candidates()) {
            when (records.state(edit.id)) {
                UNCERTAIN -> {
                    attempt(edit, receiver, manual, clock)
                    continue
                }
                RETRY_WAIT -> if (!due(edit.id, manual, clock)) continue
                PENDING -> Unit
                else -> continue
            }
            fun eligible() = edit.previous == null || batch.any { it.id == edit.previous } ||
                records.state(edit.previous) == CONFIRMED
            if (!eligible()) continue
            var candidate = receiver.prepare(batch + edit)
            if (!candidate.fits && batch.isNotEmpty()) {
                flush()
                if (!eligible()) continue
                candidate = receiver.prepare(listOf(edit))
            }
            if (!candidate.fits) {
                database.runInTransaction {
                    if (records.transition(edit.id, PENDING, TOO_LARGE) == 1 ||
                        records.transition(edit.id, RETRY_WAIT, BLOCKED) == 1) {
                        records.blockDescendants(edit.id)
                    }
                }
                continue
            }
            batch = batch + edit
            request = candidate
            if (batch.size == 100) flush()
        }
        flush()
    }

    /** Claim all or none. A shortened list is returned unclaimed for remeasurement. */
    private fun claim(batch: List<Edit>): List<Edit> = database.runInTransaction<List<Edit>> {
        val states = batch.associate { it.id to records.state(it.id) }
        val remaining = batch.filter { states[it.id] == PENDING || states[it.id] == RETRY_WAIT }
        if (remaining.size == batch.size) {
            for ((id, state) in states) check(records.transition(id, state, IN_FLIGHT) == 1)
        }
        remaining
    }

    private suspend fun send(batch: List<Edit>, prepared: PreparedBatch, clock: () -> Long) {
        var outcomes = emptyMap<UUID, Outcome>()
        try {
            outcomes = prepared.send()
        } catch (_: IOException) {
            // Any number of the operations may have committed.
        } finally {
            database.runInTransaction {
                batch.forEach { finish(it, outcomes[it.id] ?: Outcome.Unknown, clock, lookup = false) }
            }
        }
    }

    private fun due(id: UUID, manual: Boolean, clock: () -> Long): Boolean {
        val retry = records.retry(id) ?: return true
        return clock() >= retry.dueMillis && (manual || retry.failures < AUTOMATIC_LIMIT)
    }

    private suspend fun attempt(edit: Edit, receiver: SubmissionReceiver, manual: Boolean, clock: () -> Long) {
        val id = edit.id
        if (!due(id, manual, clock)) return
        val prior = records.state(id)
        if (prior != UNCERTAIN && prior != PENDING && prior != RETRY_WAIT) return
        if (records.transition(id, prior, IN_FLIGHT) != 1) return
        var outcome: Outcome = Outcome.Unknown
        try {
            outcome = if (prior == UNCERTAIN) receiver.check(id) else receiver.submit(edit)
        } catch (_: IOException) {
            // A transport failure says nothing about whether the effect committed.
        } finally {
            database.runInTransaction { finish(edit, outcome, clock, lookup = prior == UNCERTAIN) }
        }
    }

    private fun finish(edit: Edit, outcome: Outcome, clock: () -> Long, lookup: Boolean) {
        val id = edit.id
        val state = when (outcome) {
            Outcome.Unknown -> UNCERTAIN
            Outcome.SafeToRetry, is Outcome.Transient -> when {
                lookup && outcome is Outcome.Transient -> UNCERTAIN
                edit.previous != null && records.state(edit.previous).stopsDescendants -> BLOCKED
                else -> RETRY_WAIT
            }
            Outcome.Confirmed -> CONFIRMED
            Outcome.Rejected -> REJECTED
            Outcome.Conflict -> CONFLICT
            Outcome.Blocked -> BLOCKED
        }
        check(records.transition(id, IN_FLIGHT, state) == 1)
        val transient = outcome as? Outcome.Transient
        // A safe lookup authorizes a later send. It still needs a deadline and retry budget.
        if (state != BLOCKED && (transient != null || outcome == Outcome.SafeToRetry)) {
            val failures = ((records.retry(id)?.failures ?: 0) + 1).coerceAtMost(AUTOMATIC_LIMIT)
            val delay = policy.delayMillis(failures, transient?.serverDelayMillis ?: 0)
            val now = clock()
            records.defer(RetryWindow(id, failures, now + minOf(delay, Long.MAX_VALUE - now)))
        } else {
            records.clearRetry(id)
        }
        if (state == CONFIRMED) records.insert(CompletedReceipt(id, clock()))
        if (state.stopsDescendants) records.blockDescendants(id)
    }
}
