package org.freefsm.android.storage

import android.content.Context
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import org.freefsm.android.OfflineText
import org.freefsm.android.FreeFsmApplication
import org.freefsm.android.WriteResult
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Room
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.time.Duration
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

private const val INTENT_FORMAT = 1

/** Blocking storage boundary. Session authority supplies a unique local UUID per pairing. */
internal class PairingStore private constructor(
    private val database: PairingDatabase,
    private val secrets: PairingSecrets,
    private val passphrase: ByteArray,
    private val sync: SyncCoordinator,
) : AutoCloseable {
    private val records = database.records()
    val submissions = Submissions(secrets.pairing, database)

    fun credential() = secrets.recover("credential")

    fun pruneReceipts(nowMillis: Long) {
        val retention = Duration.ofDays(90).toMillis()
        if (nowMillis >= retention) records.pruneReceipts(nowMillis - retention)
    }

    fun savePending(id: UUID, bytes: ByteArray) = records.insert(Pending(id, INTENT_FORMAT, bytes))

    fun text(target: String): OfflineText = database.runInTransaction<OfflineText> {
        checkNotNull(projection(target))
    }

    private fun projection(target: String): OfflineText? {
        val confirmed = records.confirmed(target) ?: return null
        val edit = records.latest(target)
        val state = edit?.let { records.state(it.id) }
        return OfflineText(target, edit?.revision ?: confirmed.revision, edit?.id,
            edit?.content ?: confirmed.content, checking = records.checking(target),
            confirmed = state == null || state == SubmissionState.CONFIRMED,
            needsReview = state?.stopsDescendants == true)
    }

    fun save(
        id: UUID,
        change: OfflineText,
        copies: List<DownloadCopy> = emptyList(),
        beforeCommit: () -> Unit = {},
    ): WriteResult = saveUnderPressure(copies) { commit(id, change, beforeCommit) }

    private fun commit(id: UUID, change: OfflineText, beforeCommit: () -> Unit): WriteResult = try {
        database.runInTransaction<WriteResult> {
            val current = projection(change.target)
            if (current == null || current.checking || current.previous != change.previous ||
                current.revision != change.revision) {
                return@runInTransaction WriteResult.Stale
            }
            savePending(id, change.content.encodeToByteArray(throwOnInvalidSequence = true))
            records.insert(Edit(id, change.target, change.revision, change.previous, change.content))
            if (current.needsReview) {
                records.transition(id, SubmissionState.PENDING, SubmissionState.BLOCKED_UNSENT)
            }
            beforeCommit()
            if (current.needsReview) WriteResult.CommittedBlocked else WriteResult.Committed
        }.also {
            if (it == WriteResult.Committed || it == WriteResult.CommittedBlocked) sync.saved(secrets.pairing)
        }
    } catch (_: SQLiteFullException) {
        WriteResult.Full
    } catch (_: SQLiteException) {
        WriteResult.Failed
    } catch (_: java.nio.charset.CharacterCodingException) {
        WriteResult.Failed
    }

    fun replaceConfirmed(rows: List<Confirmed>, cursor: String) = database.runInTransaction {
        records.clearCompletedOverlays()
        records.clearConfirmed()
        records.insert(rows)
        records.advance(Checkpoint(cursor))
        pruneReceipts(System.currentTimeMillis())
    }

    fun read(): LocalState = database.runInTransaction<LocalState> {
        LocalState(records.confirmed(), records.cursor(), records.pending(), records.edits(), records.receipts())
    }

    override fun close() {
        database.close()
        passphrase.fill(0)
    }

    companion object {
        fun create(context: Context, pairing: UUID, credential: ByteArray): PairingStore {
            val secrets = PairingSecrets(context, pairing)
            check(secrets.directory.mkdir())
            val key = SecureRandom().generateSeed(32)
            try {
                secrets.seal("database", key)
                secrets.seal("credential", credential)
            } finally {
                key.fill(0)
            }
            return connect(context, secrets, creating = true)
        }

        fun open(context: Context, pairing: UUID): PairingStore {
            val secrets = PairingSecrets(context, pairing)
            check(secrets.file.length() > 0)
            return connect(context, secrets, creating = false)
        }

        private fun connect(context: Context, secrets: PairingSecrets, creating: Boolean): PairingStore {
            System.loadLibrary("sqlcipher")
            val key = secrets.recover("database")
            val database = Room.databaseBuilder(context, PairingDatabase::class.java, secrets.file.path)
                .openHelperFactory { config ->
                    val callback = config.callback
                    // SQLCipher's default corruption handler may delete the database.
                    object : SQLiteOpenHelper(config.context, config.name, key, null, callback.version,
                        0, { _, failure -> throw failure }, null, false) {
                        override fun onConfigure(db: SQLiteDatabase) = callback.onConfigure(db)
                        override fun onCreate(db: SQLiteDatabase) {
                            check(creating) { "Missing pairing schema" }
                            callback.onCreate(db)
                        }
                        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) =
                            callback.onUpgrade(db, old, new)
                        override fun onDowngrade(db: SQLiteDatabase, old: Int, new: Int) =
                            error("Unsupported pairing database version")
                        override fun onOpen(db: SQLiteDatabase) = callback.onOpen(db)
                    }
                }
                .build()
            try {
                check(!database.records().hasUnsupportedIntent(INTENT_FORMAT)) {
                    "Unsupported pending intent format"
                }
                return PairingStore(database, secrets, key, (context.applicationContext as FreeFsmApplication).sync)
            } catch (failure: Throwable) {
                database.close()
                key.fill(0)
                throw failure
            }
        }
    }
}

private class PairingSecrets(context: Context, val pairing: UUID) {
    val directory = File(context.noBackupFilesDir, pairing.toString())
    val file = File(directory, "records.db")
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun seal(purpose: String, value: ByteArray) {
        val alias = "$pairing.$purpose"
        check(!keys.containsAlias(alias))
        val spec = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(spec)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, generator.generateKey())
        check(cipher.iv.size == 12)
        File(directory, purpose).outputStream().use {
            it.write(cipher.iv)
            it.write(cipher.doFinal(value))
            it.fd.sync()
        }
    }

    fun recover(purpose: String): ByteArray {
        val envelope = File(directory, purpose).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keys.getKey("$pairing.$purpose", null),
            GCMParameterSpec(128, envelope, 0, 12))
        return cipher.doFinal(envelope, 12, envelope.size - 12)
    }
}
