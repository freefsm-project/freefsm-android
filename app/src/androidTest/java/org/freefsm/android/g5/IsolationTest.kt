package org.freefsm.android.g5

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit.SECONDS

class IsolationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = context.noBackupFilesDir.resolve("g5")
    private var now = 10L
    private val vault = FictionalVault(directory) { now }
    private val work = mapOf(
        Part.Record to "Fictional boiler Job",
        Part.Attachment to "Fictional photo bytes",
        Part.Intent to "Replace fictional valve",
        Part.Receipt to "Fictional sensitive result",
    )

    private fun aliases() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        .aliases().toList().filter { it.startsWith("g5.") }.toSet()

    @Test fun switchWhileWorkerWaitsForResult() {
        val first = vault.pair("client A", 20)
        vault.download(first, "one", work)
        val oldKeys = aliases()
        val oldFiles = directory.listFiles()!!.single()
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val worker = FutureTask {
            assertEquals(work[Part.Intent], vault.read(first, "one", Part.Intent))
            started.countDown()
            assertTrue(resume.await(30, SECONDS))
            work.keys.forEach { assertNull(vault.read(first, "one", it)) }
            assertFalse(vault.complete(first, "one", "late result from A"))
            assertNull(vault.reauthorize(first, 40))
            vault.purge(first, Loss.Revoked)
        }
        Thread(worker).start()
        assertTrue(started.await(10, SECONDS))
        vault.purge(first, Loss.ConfirmedDiscard)
        val second = vault.pair("client B", 20)
        assertFalse(oldFiles.exists())
        assertTrue(oldKeys.intersect(aliases()).isEmpty())
        work.keys.forEach { assertNull(vault.read(second, "one", it)) }
        val other = work.mapValues { "B: ${it.value}" }
        vault.download(second, "one", other)
        resume.countDown()
        worker.get(10, SECONDS)
        other.forEach { (part, value) -> assertEquals(value, vault.read(second, "one", part)) }
        assertTrue(vault.complete(second, "one", "B confirmed"))
        assertEquals("B confirmed", vault.read(second, "one", Part.Receipt))
        vault.purge(second, Loss.ConfirmedDiscard)
    }

    @Test fun mandatoryLossEvenWhileLocked() {
        for (loss in listOf(Loss.Revoked, Loss.Disabled, Loss.ReauthorizationFailed)) {
            now = 10
            val grant = vault.pair("credential", 20)
            vault.download(grant, "one", work)
            vault.download(grant, "two", work)
            assertEquals(3, aliases().size)
            assertEquals(9, directory.walk().count { it.isFile })
            now = 21
            vault.purge(grant, loss)
            assertTrue(aliases().isEmpty())
            assertFalse(directory.exists())
            assertFalse(vault.complete(grant, "one", "late"))
            work.keys.forEach { assertNull(vault.read(grant, "two", it)) }
        }
    }

    @Test fun removalDestroysOnlyWithdrawnScope() {
        val worker = vault.pair("credential", 20)
        vault.download(worker, "two", work)
        val retained = aliases()
        vault.download(worker, "one", work)
        assertEquals(1, (aliases() - retained).size)
        val withdrawn = directory.listFiles()!!.single().resolve("one")
        assertTrue(withdrawn.isDirectory)

        val current = vault.removeScope(worker, "one")
        assertFalse(withdrawn.exists())
        assertEquals(retained, aliases())
        work.forEach { (part, value) ->
            assertNull(vault.read(current, "one", part))
            assertEquals(value, vault.read(current, "two", part))
        }
        vault.download(current, "one", mapOf(Part.Record to "fresh snapshot"))
        assertNull(vault.read(current, "one", Part.Intent))
        assertNull(vault.read(worker, "one", Part.Record))
        assertEquals("fresh snapshot", vault.read(current, "one", Part.Record))
        vault.purge(current, Loss.ConfirmedDiscard)
    }

    @Test fun lease() {
        val phase = InstrumentationRegistry.getArguments().getString("phase")
        if (phase != "recover") {
            val worker = vault.pair("fictional credential", until = 20)
            vault.download(worker, "one", work)
            work.forEach { (part, value) -> assertEquals(value, vault.read(worker, "one", part)) }
            now = 20
            work.keys.forEach { assertNull(vault.read(worker, "one", it)) }
            assertFalse(vault.complete(worker, "one", "late"))
            if (phase == "lock") return
        }
        val reopened = FictionalVault(directory) { now }
        val locked = reopened.lockedGrant()
        work.keys.forEach { assertNull(reopened.read(locked, "one", it)) }
        val recovered = checkNotNull(reopened.reauthorize(locked, until = 30))
        work.forEach { (part, value) -> assertEquals(value, reopened.read(recovered, "one", part)) }
        reopened.purge(recovered, Loss.ConfirmedDiscard)
    }
}
