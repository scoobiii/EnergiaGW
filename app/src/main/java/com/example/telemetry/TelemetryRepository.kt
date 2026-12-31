package com.example.telemetry

import android.content.Context
import com.example.energy_data_br.local.TelemetryDao
import com.example.energy_data_br.local.TelemetryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

class TelemetryRepository(
    private val telemetryDao: TelemetryDao,
    context: Context? = null
) {
    private val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _optInEnabled = MutableStateFlow(prefs?.getBoolean(KEY_OPT_IN, false) ?: false)
    val optInEnabled: StateFlow<Boolean> = _optInEnabled.asStateFlow()

    val recentEvents: Flow<List<TelemetryEventRecord>> =
        telemetryDao.observeRecent().map { rows -> rows.map { it.toDomain() } }

    fun setOptIn(enabled: Boolean) {
        _optInEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_OPT_IN, enabled)?.apply()
    }

    suspend fun recordIfOptedIn(
        category: TelemetryCategory,
        actionKey: String,
        detail: String,
        isError: Boolean = false,
        latencyMs: Long? = null
    ) {
        if (!_optInEnabled.value) return
        telemetryDao.insert(
            TelemetryEntity(
                categoryCode = category.name,
                actionKey = actionKey.take(64),
                detail = detail.take(240),
                isError = isError,
                latencyMs = latencyMs,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearAll() = telemetryDao.clearAll()

    private fun TelemetryEntity.toDomain(): TelemetryEventRecord = TelemetryEventRecord(
        id = id,
        category = runCatching { TelemetryCategory.valueOf(categoryCode) }
            .getOrDefault(TelemetryCategory.NAVIGATION),
        actionKey = actionKey,
        detail = detail,
        isError = isError,
        latencyMs = latencyMs,
        createdAtMillis = createdAtMillis
    )

    companion object {
        private const val PREFS_NAME = "matriz_br_telemetry_prefs"
        private const val KEY_OPT_IN = "opt_in_enabled"
    }
}
