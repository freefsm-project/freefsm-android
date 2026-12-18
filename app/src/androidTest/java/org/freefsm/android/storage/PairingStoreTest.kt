package org.freefsm.android.storage

import android.os.Bundle
import android.security.keystore.KeyInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.freefsm.android.WriteResult
import org.freefsm.android.storage.SubmissionState.*
import org.junit.Assert.*
import org.junit.Test
import org.xmlpull.v1.XmlPullParser

class PairingStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val credential = "fictional credential".toByteArray()
    private val intent = "Pending Field Notes\nπ\u0000".toByteArray()
    private val operation = UUID.fromString("62936061-491a-4468-b4f9-8dc176810260")
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Test fun installedAppExcludesBackupAndTransfer() {
        assertEquals(0, context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
        val rules = context.assets.openXmlResourceParser("AndroidManifest.xml").use { manifest ->
            while (manifest.next() != XmlPullParser.END_DOCUMENT && manifest.name != "application") Unit
            manifest.getAttributeResourceValue(
                "http://schemas.android.com/apk/res/android", "dataExtractionRules", 0)
        }
        assertNotEquals(0, rules)
        val excluded = mutableSetOf<String>()
        context.resources.getXml(rules).use { xml ->
            var section = ""
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                if (xml.depth == 2) section = xml.name
                if (xml.name == "exclude" && xml.getAttributeValue(null, "domain") == "root" &&
                    xml.getAttributeValue(null, "path") == ".") excluded.add(section)
            }
        }
        assertTrue(excluded.containsAll(listOf("cloud-backup", "device-transfer")))
    }

    private fun file(id: UUID, name: String) = File(context.noBackupFilesDir, "$id/$name")

    private fun unwrap(id: UUID, envelope: String = "database", alias: String = "$id.database"): ByteArray {
        val bytes = file(id, envelope).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keys.getKey(alias, null), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }

    private fun inject(id: UUID, sql: String) {
        SQLiteDatabase.openDatabase(file(id, "records.db").path, unwrap(id), null,
            SQLiteDatabase.OPEN_READWRITE, { _, failure -> throw failure }, null).use { it.execSQL(sql) }
    }

    @Test fun separateKeysAndAtomicReplacement() {
        val id = UUID.randomUUID()
        val other = UUID.randomUUID()
        val row = Confirmed("1", "Original", "first")
        PairingStore.create(context, id, credential).use {
            it.replaceConfirmed(listOf(row), "old")
            assertThrows(android.database.sqlite.SQLiteException::class.java) {
                it.replaceConfirmed(listOf(row, row), "new")
            }
        }
        PairingStore.create(context, other, credential).close()
        val factory = SecretKeyFactory.getInstance("AES", "AndroidKeyStore")
        for (purpose in listOf("database", "credential")) {
            val key = keys.getKey("$id.$purpose", null) as javax.crypto.SecretKey
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            assertNull(key.encoded)
            assertEquals(256, info.keySize)
            assertFalse(info.isUserAuthenticationRequired)
            InstrumentationRegistry.getInstrumentation().sendStatus(1, Bundle().apply {
                putString("stream", "\n$purpose security level: ${info.securityLevel}\n")
            })
        }
        assertThrows(AEADBadTagException::class.java) { unwrap(id, "credential") }
        assertThrows(AEADBadTagException::class.java) { unwrap(id, alias = "$other.database") }
        assertThrows(android.database.sqlite.SQLiteException::class.java) {
            SQLiteDatabase.openDatabase(file(id, "records.db").path, unwrap(other), null,
                SQLiteDatabase.OPEN_READONLY, { _, failure -> throw failure }, null).use { it.version }
        }
        assertThrows(IllegalStateException::class.java) { PairingStore.create(context, id, intent).close() }
        PairingStore.open(context, id).use {
            assertEquals(listOf(row), it.read().confirmed)
            assertEquals("old", it.read().cursor)
            assertArrayEquals(credential, it.credential())
        }
    }

    @Test fun incompatibleVersionsPreserveRecoverableWork() {
        val id = UUID.randomUUID()
        PairingStore.create(context, id, credential).use { it.savePending(operation, intent) }
        inject(id, "UPDATE Pending SET format = 99")
        assertThrows(IllegalStateException::class.java) { PairingStore.open(context, id).close() }
        inject(id, "UPDATE Pending SET format = 1 WHERE format = 99")
        inject(id, "PRAGMA user_version = 99")
        assertThrows(IllegalStateException::class.java) { PairingStore.open(context, id).close() }
        inject(id, "PRAGMA user_version = 4")
        PairingStore.open(context, id).use {
            assertArrayEquals(intent, it.read().pending.single().bytes)
            assertArrayEquals(credential, it.credential())
        }
    }

    @Test fun versionThreeKeepsReceiptsAndReconcilesInterruptedWorkBeforeReplay() = runBlocking {
        val id = UUID.randomUUID()
        val edits = mutableListOf<Edit>()
        val rows = listOf("chain", "interrupted", "retry", "uncertain").map { Confirmed(it, "Blue", "guard") }
        PairingStore.create(context, id, credential).use { store ->
            store.replaceConfirmed(rows, "cursor")
            fun add(target: String, content: String) {
                val uuid = UUID.randomUUID()
                val text = store.text(target)
                assertEquals(WriteResult.Committed, store.save(uuid, text.copy(content = content)))
                edits.add(Edit(uuid, target, "guard", text.previous, content))
            }
            add("chain", "confirmed")
            add("chain", "rejected")
            add("chain", "blocked")
            add("uncertain", "lost reply")
            add("interrupted", "died")
            add("retry", "safe")
        }
        // v3 had no RetryWindow. Populate its actual state names and receipt before opening.
        inject(id, "DROP TABLE RetryWindow")
        inject(id, "UPDATE room_master_table SET identity_hash = '6fcdb142644af6ba2347882f38ec30f2'")
        inject(id, "PRAGMA user_version = 3")
        listOf("CONFIRMED", "REJECTED", "BLOCKED_UNSENT", "UNCERTAIN", "IN_FLIGHT", "RETRY_WAIT")
            .forEachIndexed { index, state ->
                inject(id, "UPDATE Pending SET state = '$state' WHERE id IN " +
                    "(SELECT id FROM Edit ORDER BY rowid LIMIT 1 OFFSET $index)")
            }
        inject(id, "INSERT INTO CompletedReceipt SELECT id, 1000 FROM Edit ORDER BY rowid LIMIT 1")
        val checks = java.util.concurrent.ConcurrentLinkedQueue<UUID>()
        val sends = java.util.concurrent.ConcurrentLinkedQueue<Edit>()
        val receiver = object : SubmissionReceiver {
            override suspend fun check(id: UUID): Outcome {
                checks.add(id)
                return Outcome.Confirmed
            }
            override suspend fun submit(edit: Edit): Outcome {
                sends.add(edit)
                return Outcome.Confirmed
            }
        }
        PairingStore.open(context, id).use { store ->
            val state = store.read()
            assertEquals(rows, state.confirmed)
            assertEquals("cursor", state.cursor)
            assertEquals(edits, state.edits)
            assertEquals(mapOf(edits[1].id to REJECTED, edits[2].id to BLOCKED_UNSENT,
                edits[3].id to UNCERTAIN, edits[4].id to UNCERTAIN, edits[5].id to RETRY_WAIT),
                state.pending.associate { it.id to it.state })
            store.pruneReceipts(8_640_000_000L)
            assertEquals(CompletedReceipt(edits.first().id, 1000), store.read().receipts.single())
            store.submissions.runOnce(receiver)
        }
        PairingStore.open(context, id).use { store ->
            store.submissions.runOnce(receiver)
            assertEquals(setOf(edits[3].id, edits[4].id), checks.toSet())
            assertEquals(2, checks.size)
            assertEquals(listOf(edits.last()), sends.toList())
            assertEquals(4, store.read().receipts.size)
            assertEquals(setOf(REJECTED, BLOCKED_UNSENT), store.read().pending.map { it.state }.toSet())
        }
    }

    private fun restoreVersionTwo(id: UUID) {
        inject(id, "DROP TABLE RetryWindow")
        inject(id, "DROP TABLE CompletedReceipt")
        inject(id, "ALTER TABLE Pending DROP COLUMN state")
        inject(id, "UPDATE room_master_table SET identity_hash = 'eb1b29df408408caebb217eadb19adb2'")
        inject(id, "PRAGMA user_version = 2")
    }

    @Test fun versionTwoEditsStartPendingWithOriginalGuardsAndDependencies() {
        val id = UUID.randomUUID()
        val next = UUID.randomUUID()
        PairingStore.create(context, id, credential).use {
            it.replaceConfirmed(listOf(Confirmed("tile", "Blue", "original")), "cursor")
            it.save(operation, it.text("tile").copy(content = "Green"))
            it.save(next, it.text("tile").copy(content = "Red"))
        }
        restoreVersionTwo(id)
        PairingStore.open(context, id).use {
            val state = it.read()
            assertTrue(state.receipts.isEmpty())
            assertTrue(state.pending.all { row -> row.state == SubmissionState.PENDING })
            assertEquals(mapOf(operation to "Green", next to "Red"),
                state.pending.associate { row -> row.id to row.bytes.decodeToString() })
            assertEquals(listOf(Edit(operation, "tile", "original", null, "Green"),
                Edit(next, "tile", "original", operation, "Red")), state.edits)
        }
    }

    @Test fun upgradeAddsOfflineEditsWithoutReinterpretingVersionOneIntent() {
        val id = UUID.randomUUID()
        val row = Confirmed("tile", "Blue", "original")
        PairingStore.create(context, id, credential).use {
            it.replaceConfirmed(listOf(row), "cursor")
            it.savePending(operation, intent)
        }
        restoreVersionTwo(id)
        inject(id, "DROP TABLE Edit")
        inject(id, "UPDATE room_master_table SET identity_hash = '713cbdb99f9dd41bc6d40565be62625e'")
        inject(id, "PRAGMA user_version = 1")
        PairingStore.open(context, id).use {
            assertEquals(row, it.read().confirmed.single())
            assertEquals("cursor", it.read().cursor)
            assertTrue(it.read().edits.isEmpty())
            assertEquals(operation, it.read().pending.single().id)
            assertArrayEquals(intent, it.read().pending.single().bytes)
            assertEquals(org.freefsm.android.WriteResult.Committed,
                it.save(UUID.randomUUID(), it.text("tile").copy(content = "Green")))
        }
    }

    @Test fun restart() {
        val args = InstrumentationRegistry.getArguments()
        val pairing = UUID.fromString(args.getString("pairing") ?: UUID.randomUUID().toString())
        if (args.getString("phase") != "recover") {
            PairingStore.create(context, pairing, credential).use {
                it.savePending(operation, intent)
                it.replaceConfirmed(listOf(Confirmed("Job", "Fictional", "revision")), "cursor")
            }
        }
        PairingStore.open(context, pairing).use {
            assertArrayEquals(credential, it.credential())
            val state = it.read()
            assertEquals("cursor", state.cursor)
            assertEquals(listOf(Confirmed("Job", "Fictional", "revision")), state.confirmed)
            val pending = state.pending.single()
            assertEquals(operation, pending.id)
            assertEquals(1, pending.format)
            assertArrayEquals(intent, pending.bytes)
        }
    }
}
