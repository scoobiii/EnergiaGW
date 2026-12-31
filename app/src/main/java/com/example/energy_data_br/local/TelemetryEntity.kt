package com.example.energy_data_br.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ux_telemetry_events")
data class TelemetryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryCode: String,
    val actionKey: String,
    val detail: String,
    val isError: Boolean,
    val latencyMs: Long?,
    val createdAtMillis: Long
)
