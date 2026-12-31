package com.example.energy_data_br.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [VerificationEntity::class, TelemetryEntity::class], version = 3, exportSchema = false)
abstract class EnergyDatabase : RoomDatabase() {
    abstract fun verificationDao(): VerificationDao
    abstract fun telemetryDao(): TelemetryDao

    companion object {
        @Volatile
        private var instance: EnergyDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ux_telemetry_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `categoryCode` TEXT NOT NULL,
                        `actionKey` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `isError` INTEGER NOT NULL,
                        `latencyMs` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): EnergyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EnergyDatabase::class.java,
                    "energy_data_br.db"
                ).addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
