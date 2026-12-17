package org.freefsm.android.storage

import androidx.room.*
import java.util.UUID

@Entity
internal data class Confirmed(@PrimaryKey val id: String, val content: String, val revision: String)

@Entity
internal class Pending(@PrimaryKey val id: UUID, val format: Int, val bytes: ByteArray)

@Entity
internal class Checkpoint(val cursor: String, @PrimaryKey val singleton: Int = 1)

internal class LocalState(val confirmed: List<Confirmed>, val cursor: String?, val pending: List<Pending>)

@Dao
internal interface Records {
    @Query("SELECT * FROM Confirmed ORDER BY id") fun confirmed(): List<Confirmed>
    @Query("SELECT cursor FROM Checkpoint WHERE singleton = 1") fun cursor(): String?
    @Query("SELECT * FROM Pending") fun pending(): List<Pending>
    @Query("SELECT EXISTS(SELECT 1 FROM Pending WHERE format != :format)")
    fun hasUnsupportedIntent(format: Int): Boolean
    @Query("DELETE FROM Confirmed") fun clearConfirmed()
    @Insert fun insert(rows: List<Confirmed>)
    @Upsert fun advance(checkpoint: Checkpoint)
    @Insert fun insert(row: Pending)
}

@Database(entities = [Confirmed::class, Checkpoint::class, Pending::class], version = 1)
internal abstract class PairingDatabase : RoomDatabase() {
    abstract fun records(): Records
}
