package com.example.energy_data_br.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "verification_snapshots")
data class VerificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val specId: String,
    val title: String,
    val osmTagHint: String,
    val statusCode: String,
    val httpCode: Int,
    val elementCount: Int,
    val payloadSha256: String,
    val payloadBytes: Int,
    val licenseAttribution: String,
    val sourceClass: String,
    val rawSnippet: String,
    val sampleNames: String,
    val errorMessage: String?,
    val checkedAtMillis: Long
)
