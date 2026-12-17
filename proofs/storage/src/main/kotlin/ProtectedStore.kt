package org.freefsm.proof.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

@Entity
class Pending(@PrimaryKey val id: String, val format: Int, val bytes: ByteArray)

class InterruptedMigration : RuntimeException()

@Dao
interface Work {
    @Insert fun save(row: Pending)
    @Query("SELECT * FROM Pending") fun all(): List<Pending>
}

class ProtectedStore(private val context: Context) {
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val database = File(context.noBackupFilesDir, "fictional.db")
    private val wrapping = "fictional.deployment.account.client.database"
    private val session = "fictional.deployment.account.client.credential"
    private val other = "fictional.deployment.other.client.database"

    init {
        System.loadLibrary("sqlcipher")
    }

    fun save(intent: ByteArray, credential: ByteArray) {
        seal(wrapping, SecureRandom().generateSeed(32))
        seal(other, SecureRandom().generateSeed(32))
        seal(session, credential)
        withWork { it.save(Pending("fictional-73", 1, intent)) }
    }

    fun pending(interruptMigration: Boolean = false): ByteArray = withWork(interruptMigration) {
        val row = it.all().single()
        check(row.id == "fictional-73" && row.format == 1)
        row.bytes
    }

    fun credential() = recover(session)
    fun credentialWithDatabaseKey() = recover(session, wrapping)
    fun databaseKeyFromOtherPairing() = recover(wrapping, other)

    // Bypass Room's automatic migration; never let a failed probe trigger deletion.
    fun schemaVersion(otherPairing: Boolean = false): Int {
        val key = recover(if (otherPairing) other else wrapping)
        return SQLiteDatabase.openDatabase(
            database.path, key, null, SQLiteDatabase.OPEN_READONLY,
            { _, failure -> throw failure }, null
        ).use { it.version }
    }

    private fun <T> withWork(interruptMigration: Boolean = false, action: (Work) -> T): T {
        val room = Room.databaseBuilder(context, ProofDatabase::class.java, database.path)
            .openHelperFactory(SupportOpenHelperFactory(recover(wrapping)))
            .addMigrations(object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE Receipt (id TEXT NOT NULL PRIMARY KEY)")
                    if (interruptMigration) throw InterruptedMigration()
                }
            })
            .build()
        return try {
            action(room.work())
        } finally {
            room.close()
        }
    }

    private fun seal(alias: String, value: ByteArray) {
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
        File(context.noBackupFilesDir, alias).writeBytes(cipher.iv + cipher.doFinal(value))
    }

    private fun recover(alias: String, keyAlias: String = alias): ByteArray {
        val envelope = File(context.noBackupFilesDir, alias).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keys.getKey(keyAlias, null), GCMParameterSpec(128, envelope, 0, 12))
        return cipher.doFinal(envelope, 12, envelope.size - 12)
    }
}
