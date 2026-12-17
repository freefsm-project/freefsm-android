package org.freefsm.proof.storage

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Pending::class], version = 1, exportSchema = false)
abstract class ProofDatabase : RoomDatabase() {
    abstract fun work(): Work
}
