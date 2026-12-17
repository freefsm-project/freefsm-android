package org.freefsm.proof.storage

import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase

@Entity
class Receipt(@PrimaryKey val id: String)

@Database(entities = [Pending::class, Receipt::class], version = 2, exportSchema = false)
abstract class ProofDatabase : RoomDatabase() {
    abstract fun work(): Work
}
