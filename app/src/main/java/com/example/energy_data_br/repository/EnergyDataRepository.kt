package com.example.energy_data_br.repository

import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.local.VerificationDao
import com.example.energy_data_br.local.VerificationEntity
import com.example.energy_data_br.model.OverpassCheckSpec
import com.example.energy_data_br.model.VerificationSnapshot
import com.example.energy_data_br.model.VerificationStatus
import com.example.energy_data_br.remote.OverpassService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class EnergyDataRepository(
    private val verificationDao: VerificationDao,
    private val overpassService: OverpassService = OverpassService()
) {
    val verificationHistory: Flow<List<VerificationSnapshot>> =
        verificationDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    val energySources = EnergyCatalog.energyMatrixSources
    val pipelineHubs = EnergyCatalog.pipelineHubs
    val pipelineSegments = EnergyCatalog.pipelineSegments
    val overpassChecks = EnergyCatalog.overpassChecks
    val architectureRepos = EnergyCatalog.architectureRepos
    val initialChecklist = EnergyCatalog.initialChecklist

    suspend fun executeOverpassCheck(spec: OverpassCheckSpec): VerificationSnapshot {
        val result = overpassService.runCheck(spec)
        verificationDao.insert(result.toEntity())
        return result
    }

    suspend fun clearHistory() {
        verificationDao.clearAll()
    }

    private fun VerificationEntity.toDomain(): VerificationSnapshot = VerificationSnapshot(
        id = id,
        specId = specId,
        title = title,
        osmTagHint = osmTagHint,
        status = runCatching { VerificationStatus.valueOf(statusCode) }
            .getOrDefault(VerificationStatus.OFFLINE_ERROR),
        httpCode = httpCode,
        elementCount = elementCount,
        payloadSha256 = payloadSha256,
        payloadBytes = payloadBytes,
        licenseAttribution = licenseAttribution,
        sourceClass = sourceClass,
        rawSnippet = rawSnippet,
        sampleNames = sampleNames,
        errorMessage = errorMessage,
        checkedAtMillis = checkedAtMillis
    )

    private fun VerificationSnapshot.toEntity(): VerificationEntity = VerificationEntity(
        id = id,
        specId = specId,
        title = title,
        osmTagHint = osmTagHint,
        statusCode = status.name,
        httpCode = httpCode,
        elementCount = elementCount,
        payloadSha256 = payloadSha256,
        payloadBytes = payloadBytes,
        licenseAttribution = licenseAttribution,
        sourceClass = sourceClass,
        rawSnippet = rawSnippet,
        sampleNames = sampleNames,
        errorMessage = errorMessage,
        checkedAtMillis = checkedAtMillis
    )
}
