package org.freefsm.android.diagnostics

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticHistoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = Instant.parse("2026-12-17T12:00:00Z")

    private fun history(at: Instant = now) =
        DiagnosticHistory(folder.root, Clock.fixed(at, ZoneOffset.UTC))

    @Test
    fun discardingAccountDiagnosticsLeavesOtherDataAlone() {
        val receipt = folder.newFile("receipt")
        receipt.writeText("pending")
        history().record(Failure.Sync)
        history().purge()
        assertTrue(history().recent().isEmpty())
        assertEquals("pending", receipt.readText())
    }

    @Test
    fun oldestFailuresExpireOnReadAndMakeRoomOnWrite() {
        val file = folder.newFile("diagnostics")
        val start = now.minusSeconds(1)
        file.writeText("$start Sync 0\n" + "$now Sync 1\n".repeat(178_570))
        history().record(Failure.Authorization)
        val retained = history().recent()
        assertEquals(178_571, retained.size)
        assertEquals(Failure.Authorization, retained.first().failure)
        assertEquals(1, retained.last().retries)
        assertTrue(file.length() <= 5_000_000)

        val later = now.plusSeconds(14 * 86400 + 1)
        assertTrue(history(later).recent().isEmpty())
        assertTrue(history().recent().isEmpty())
    }

    @Test
    fun repeatedEventsKeepMultiplicityButNeverAdmitNoncanonicalNeighbors() {
        val file = folder.newFile("diagnostics")
        val sync = "$now Sync 2\n"
        val other = "$now Authorization 3\n"
        file.writeText(sync.repeat(2) + "$now Sync 02\n".repeat(2) + "$now Sync 2 private\n" +
            other.repeat(2) + sync)
        val a = Diagnostic(now, Failure.Sync, 2)
        val b = Diagnostic(now, Failure.Authorization, 3)
        assertEquals(listOf(a, b, b, a, a), history().recent())
        assertEquals(sync.repeat(2) + other.repeat(2) + sync, file.readText())
    }

    @Test
    fun reopeningOnlyExposesStructuredFailuresEvenWithContaminatedHistory() {
        val file = folder.newFile("diagnostics")
        val forbidden = listOf(
            "Bearer secret", "https://server.test", "session=42", "operation=7", "receipt=9",
            "Job 123", "Ada Smith", "51.5,-0.12", "Field Notes", "photo bytes", "GET /private",
            "IOException: raw error", "dcd39b22-4d72-4f0d-b3c9-2b9b04a9805f"
        )
        file.writeText(forbidden.joinToString("") { "$now Sync 1 $it\n$now $it 1\n" })
        history().record(Failure.Connection, retries = 2)
        assertEquals(listOf(Diagnostic(now, Failure.Connection, 2)), history().recent())
        assertEquals("$now Connection 2\n", file.readText())
    }
}
