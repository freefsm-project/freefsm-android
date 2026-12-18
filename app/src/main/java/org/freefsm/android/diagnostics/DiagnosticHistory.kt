package org.freefsm.android.diagnostics

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeParseException

enum class Failure { Connection, Authorization, Sync, Transfer, Migration }

data class Diagnostic(val time: Instant, val failure: Failure, val retries: Int) {
    internal val canonicalLine = "$time $failure $retries"
}

// Closed input vocabulary: no throwable, payload or identifier. There is no verified
// opaque request reference in a published field API contract yet.
class DiagnosticHistory(directory: File, private val clock: Clock = Clock.systemUTC()) {
    private val file = File(directory, "diagnostics")
    private val temp = File(directory, "diagnostics.tmp")

    fun purge() {
        synchronized(lock) {
            Files.deleteIfExists(file.toPath())
            Files.deleteIfExists(temp.toPath())
        }
    }

    fun record(failure: Failure, retries: Int = 0) {
        require(retries >= 0)
        synchronized(lock) {
            update(Diagnostic(clock.instant(), failure, retries))
        }
    }

    fun recent(): List<Diagnostic> = synchronized(lock) {
        update(null).asReversed()
    }

    private fun update(addition: Diagnostic?): List<Diagnostic> {
        val cutoff = clock.instant().minus(14, ChronoUnit.DAYS)
        val events = load().filterTo(mutableListOf()) { it.time > cutoff }
        if (addition != null) events.add(addition)
        events.sortBy { it.time }
        var bytes = 0L
        // Canonical lines are ASCII with one LF. Keep a contiguous newest suffix.
        val retained = events.takeLastWhile {
            val size = it.canonicalLine.length + 1
            if (bytes + size > 5_000_000) false else {
                bytes += size
                true
            }
        }
        if (addition != null || bytes != file.length()) save(retained)
        return retained
    }

    private fun load(): List<Diagnostic> =
        if (!file.exists()) emptyList() else file.useLines { lines ->
            var previous: Diagnostic? = null
            lines.mapNotNull { line ->
                // Reuse only a fully validated canonical event, once per occurrence.
                if (line == previous?.canonicalLine) return@mapNotNull previous
                previous = null
                val fields = line.split(' ', limit = 4)
                if (fields.size != 3) return@mapNotNull null
                val time = try {
                    Instant.parse(fields[0])
                } catch (_: DateTimeParseException) {
                    return@mapNotNull null
                }
                val failure = Failure.entries.find { it.name == fields[1] } ?: return@mapNotNull null
                val retries = fields[2].toIntOrNull() ?: return@mapNotNull null
                Diagnostic(time, failure, retries)
                    .takeIf { retries >= 0 && it.canonicalLine == line }
                    .also { previous = it }
            }.toList()
        }

    private fun save(events: List<Diagnostic>) {
        try {
            temp.bufferedWriter().use { writer ->
                events.forEach { writer.appendLine(it.canonicalLine) }
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            temp.delete()
        }
    }

    private companion object {
        val lock = Any()
    }
}
