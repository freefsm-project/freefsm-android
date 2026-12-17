package org.freefsm.android.storage

import androidx.room.*
import java.util.UUID

@Entity
internal data class Confirmed(@PrimaryKey val id: String, val content: String, val revision: String)

@Entity
internal class Pending(@PrimaryKey val id: UUID, val format: Int, val bytes: ByteArray)

@Entity
internal class Checkpoint(val cursor: String, @PrimaryKey val singleton: Int = 1)

/** One fictional text replacement. Its prerequisite is the prior pending edit, if any. */
@Entity(
    foreignKeys = [
        ForeignKey(Pending::class, ["id"], ["id"]),
        ForeignKey(Pending::class, ["id"], ["previous"]),
    ],
    indices = [Index("previous")],
)
internal data class Edit(
    @PrimaryKey val id: UUID,
    val target: String,
    val revision: String,
    val previous: UUID?,
    val content: String,
)

internal class LocalState(
    val confirmed: List<Confirmed>,
    val cursor: String?,
    val pending: List<Pending>,
    val edits: List<Edit>,
)

@Dao
internal interface Records {
    @Query("SELECT * FROM Confirmed ORDER BY id") fun confirmed(): List<Confirmed>
    @Query("SELECT * FROM Confirmed WHERE id = :target") fun confirmed(target: String): Confirmed?
    @Query("SELECT * FROM Edit WHERE target = :target ORDER BY rowid DESC LIMIT 1")
    fun latest(target: String): Edit?
    @Query("SELECT cursor FROM Checkpoint WHERE singleton = 1") fun cursor(): String?
    @Query("SELECT * FROM Pending") fun pending(): List<Pending>
    @Query("SELECT * FROM Edit ORDER BY rowid") fun edits(): List<Edit>
    @Insert fun insert(edit: Edit)
    @Query("SELECT EXISTS(SELECT 1 FROM Pending WHERE format != :format)")
    fun hasUnsupportedIntent(format: Int): Boolean
    @Query("DELETE FROM Confirmed") fun clearConfirmed()
    @Insert fun insert(rows: List<Confirmed>)
    @Upsert fun advance(checkpoint: Checkpoint)
    @Insert fun insert(row: Pending)
}

@Database(
    entities = [Confirmed::class, Checkpoint::class, Pending::class, Edit::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
internal abstract class PairingDatabase : RoomDatabase() {
    abstract fun records(): Records
}
