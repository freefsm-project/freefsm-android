package org.freefsm.android.storage

import androidx.room.*
import java.util.UUID

@Entity
internal data class Confirmed(@PrimaryKey val id: String, val content: String, val revision: String)

@Entity
internal class Pending(
    @PrimaryKey val id: UUID,
    val format: Int,
    val bytes: ByteArray,
    @ColumnInfo(defaultValue = "'PENDING'") val state: SubmissionState = SubmissionState.PENDING,
)

internal enum class SubmissionState { PENDING, IN_FLIGHT, UNCERTAIN, RETRY_WAIT, CONFIRMED }

@Entity
internal data class CompletedReceipt(@PrimaryKey val id: UUID, val completedAtMillis: Long)

@Entity
internal data class RetryWindow(@PrimaryKey val id: UUID, val failures: Int, val dueMillis: Long)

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
    val receipts: List<CompletedReceipt>,
)

@Dao
internal interface Records {
    @Query("SELECT * FROM Confirmed ORDER BY id") fun confirmed(): List<Confirmed>
    @Query("SELECT * FROM Confirmed WHERE id = :target") fun confirmed(target: String): Confirmed?
    @Query("SELECT * FROM Edit WHERE target = :target ORDER BY rowid DESC LIMIT 1")
    fun latest(target: String): Edit?
    @Query("SELECT cursor FROM Checkpoint WHERE singleton = 1") fun cursor(): String?
    @Query("SELECT * FROM Pending WHERE state != 'CONFIRMED'") fun pending(): List<Pending>
    @Query("SELECT * FROM CompletedReceipt") fun receipts(): List<CompletedReceipt>
    @Insert fun insert(receipt: CompletedReceipt)
    @Upsert fun defer(window: RetryWindow)
    @Query("SELECT * FROM RetryWindow WHERE id = :id") fun retry(id: UUID): RetryWindow?
    @Query("DELETE FROM RetryWindow WHERE id = :id") fun clearRetry(id: UUID)
    @Query("""
        SELECT MIN(dueMillis) FROM RetryWindow JOIN Pending USING(id) JOIN Edit USING(id)
        WHERE failures < :limit AND (state = 'UNCERTAIN' OR (state = 'RETRY_WAIT'
            AND (previous IS NULL OR previous IN (SELECT id FROM Pending WHERE state = 'CONFIRMED'))))
    """)
    fun nextRetry(limit: Int): Long?
    @Query("SELECT EXISTS(SELECT 1 FROM Pending WHERE state != 'CONFIRMED')")
    fun hasOutstanding(): Boolean
    // Only trim evidence. The immutable operation and its submission state prevent replay.
    @Query("""
        DELETE FROM CompletedReceipt WHERE completedAtMillis < :cutoff
        AND id IN (SELECT id FROM Pending WHERE state = 'CONFIRMED')
        AND id NOT IN (
            WITH RECURSIVE needed(id) AS (
                SELECT id FROM Pending WHERE state != 'CONFIRMED'
                UNION
                SELECT previous FROM Edit JOIN needed ON Edit.id = needed.id
                WHERE previous IS NOT NULL
            )
            SELECT id FROM needed
        )
    """)
    fun pruneReceipts(cutoff: Long)
    @Query("SELECT state FROM Pending WHERE id = :id") fun state(id: UUID): SubmissionState
    @Query("""
        SELECT EXISTS(SELECT 1 FROM Edit JOIN Pending USING(id)
            WHERE target = :target AND state IN ('IN_FLIGHT', 'UNCERTAIN'))
    """)
    fun checking(target: String): Boolean
    @Query("""
        SELECT Edit.* FROM Edit JOIN Pending USING(id)
        WHERE state IN ('PENDING', 'RETRY_WAIT', 'UNCERTAIN')
        AND (previous IS NULL OR previous IN (SELECT id FROM Pending WHERE state = 'CONFIRMED'))
        ORDER BY Edit.rowid
    """)
    fun ready(): List<Edit>
    @Query("UPDATE Pending SET state = :toState WHERE id = :id AND state = :fromState")
    fun transition(id: UUID, fromState: SubmissionState, toState: SubmissionState): Int
    @Query("UPDATE Pending SET state = 'UNCERTAIN' WHERE state = 'IN_FLIGHT'")
    fun recover()
    @Query("SELECT * FROM Edit ORDER BY rowid") fun edits(): List<Edit>
    @Insert fun insert(edit: Edit)
    @Query("SELECT EXISTS(SELECT 1 FROM Pending WHERE format != :format)")
    fun hasUnsupportedIntent(format: Int): Boolean
    @Query("DELETE FROM Confirmed") fun clearConfirmed()
    // A fresh snapshot supersedes a completed overlay. Keep the entire predecessor
    // chain for outstanding edits and keep UUID/state independently of receipts.
    @Query("""
        DELETE FROM Edit WHERE target NOT IN (
            SELECT target FROM Edit JOIN Pending USING(id) WHERE state != 'CONFIRMED'
        )
    """)
    fun clearCompletedOverlays()
    @Insert fun insert(rows: List<Confirmed>)
    @Upsert fun advance(checkpoint: Checkpoint)
    @Insert fun insert(row: Pending)
}

@Database(
    entities = [Confirmed::class, Checkpoint::class, Pending::class, Edit::class, CompletedReceipt::class,
        RetryWindow::class],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4)],
)
internal abstract class PairingDatabase : RoomDatabase() {
    abstract fun records(): Records
}
