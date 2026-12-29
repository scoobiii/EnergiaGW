package com.example.energy_data_br.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VerificationDao {
    @Query("SELECT * FROM verification_snapshots ORDER BY checkedAtMillis DESC")
    fun observeAll(): Flow<List<VerificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: VerificationEntity)

    @Query("DELETE FROM verification_snapshots")
    suspend fun clearAll()
}
