package org.freefsm.android

import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assume.assumeTrue
import org.junit.Test

// Each invocation runs in a new app process. Only the two proof databases survive.
class G2 {
    private lateinit var step: String
    private lateinit var id: String

    @Test
    fun executeBoundary() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue("Requires proofs/g2.sh", arguments.containsKey("g2Step"))
        step = arguments.getString("g2Step")!!
        id = arguments.getString("g2Id")!!
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.openOrCreateDatabase("g2-local", 0, null).use { local ->
            context.openOrCreateDatabase("g2-receiver", 0, null).use { receiver ->
                runStep(local, receiver)
            }
        }
        report("passed")
    }

    private fun report(name: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(1, Bundle().apply { putString(name, step) })
    }

    private fun runStep(local: SQLiteDatabase, receiver: SQLiteDatabase) {
        fun expect(state: String, attempts: Int, committed: Boolean) {
            check(local.rows("tiles") == listOf(listOf("blue")))
            check(local.rows("intent") == listOf(listOf(id, "blue", state)))
            check(receiver.rows("attempts") == List(attempts) { listOf(id) })
            val effects = if (committed) listOf(listOf(id, "blue")) else emptyList()
            check(receiver.rows("effects") == effects)
        }

        when (step) {
            "save", "die-before-local", "die-after-local" -> {
                receiver.execSQL("CREATE TABLE IF NOT EXISTS attempts (id TEXT)")
                receiver.execSQL("CREATE TABLE IF NOT EXISTS effects (id TEXT PRIMARY KEY, color TEXT)")
                receiver.execSQL("DELETE FROM attempts")
                receiver.execSQL("DELETE FROM effects")
                save(local)
            }
            "empty" -> {
                check(local.rows("tiles").isEmpty())
                check(local.rows("intent").isEmpty())
            }
            "pending" -> expect("PENDING", 0, false)
            "race" -> race(local, receiver)
            "die-before-start", "die-after-start", "die-before-remote", "die-after-remote" ->
                submit(local, receiver)
            "uncertain-unsent", "uncertain-rolled-back", "uncertain-committed" -> {
                local.execSQL("UPDATE intent SET state='UNCERTAIN' WHERE state='IN_FLIGHT'")
                check(!submit(local, receiver))
                expect("UNCERTAIN", if (step == "uncertain-unsent") 0 else 1, step == "uncertain-committed")
            }
            "reconcile" -> reconcile(local, receiver)
            "confirmed" -> expect("CONFIRMED", 1, true)
            "confirmed-after-retry" -> expect("CONFIRMED", 2, true)
            else -> error(step)
        }
    }

    private fun reconcile(local: SQLiteDatabase, receiver: SQLiteDatabase) {
        val (key, color, state) = local.rows("intent").single()
        if (state == "UNCERTAIN") {
            val receipt = receiver.rows("effects").singleOrNull { it.first() == key }
            if (receipt != null) {
                check(receipt.last() == color)
                local.execSQL("UPDATE intent SET state='CONFIRMED' WHERE id=?", arrayOf(key))
                return
            }
            local.execSQL("UPDATE intent SET state='PENDING' WHERE id=?", arrayOf(key))
        }
        race(local, receiver)
    }

    private fun race(local: SQLiteDatabase, receiver: SQLiteDatabase) {
        val pool = Executors.newFixedThreadPool(2)
        val barrier = CyclicBarrier(2)
        try {
            val claims = listOf("foreground", "worker").map { name ->
                pool.submit<Boolean> {
                    Thread.currentThread().name = name
                    barrier.await(10, TimeUnit.SECONDS)
                    submit(local, receiver)
                }
            }
            check(claims.count { it.get(20, TimeUnit.SECONDS) } == 1)
        } finally {
            pool.shutdownNow()
        }
    }

    private fun submit(local: SQLiteDatabase, receiver: SQLiteDatabase): Boolean {
        dieAt("before-start")
        val claimed = local.compileStatement(
            "UPDATE intent SET state='IN_FLIGHT' WHERE state='PENDING'",
        ).use { it.executeUpdateDelete() }
        if (claimed == 0) return false
        dieAt("after-start")
        val (key, color) = local.rows("intent").single()
        receiver.execSQL("INSERT INTO attempts VALUES (?)", arrayOf(key))
        receiver.beginTransaction()
        try {
            receiver.execSQL("INSERT INTO effects VALUES (?, ?)", arrayOf(key, color))
            receiver.setTransactionSuccessful()
        } finally {
            dieAt("before-remote")
            receiver.endTransaction()
        }
        dieAt("after-remote")
        local.execSQL("UPDATE intent SET state='CONFIRMED' WHERE id=?", arrayOf(key))
        return true
    }

    private fun save(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS tiles (color TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS intent (id TEXT PRIMARY KEY, color TEXT, state TEXT)")
        db.execSQL("DELETE FROM tiles")
        db.execSQL("DELETE FROM intent")
        db.beginTransaction()
        try {
            db.execSQL("INSERT INTO tiles VALUES ('blue')")
            db.execSQL("INSERT INTO intent VALUES (?, 'blue', 'PENDING')", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            dieAt("before-local")
            db.endTransaction()
        }
        dieAt("after-local")
    }

    private fun dieAt(point: String) {
        if (step != "die-$point") return
        report("boundary")
        Process.killProcess(Process.myPid())
        error("Process survived $point")
    }

    private fun SQLiteDatabase.rows(table: String) =
        rawQuery("SELECT * FROM $table", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(List(cursor.columnCount) { cursor.getString(it) })
            }
        }
}
