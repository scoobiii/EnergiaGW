package com.example.energy_data_br.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TelemetryDao {
    @Query("SELECT * FROM ux_telemetry_events ORDER BY createdAtMillis DESC LIMIT 500")
    fun observeRecent(): Flow<List<TelemetryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TelemetryEntity)

    @Query("DELETE FROM ux_telemetry_events")
    suspend fun clearAll()
}
