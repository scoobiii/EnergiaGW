package com.example.energy_data_br.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [VerificationEntity::class], version = 2, exportSchema = false)
abstract class EnergyDatabase : RoomDatabase() {
    abstract fun verificationDao(): VerificationDao

    companion object {
        @Volatile
        private var instance: EnergyDatabase? = null

        fun getInstance(context: Context): EnergyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EnergyDatabase::class.java,
                    "energy_data_br.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
