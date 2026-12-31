package com.example.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class UserSessionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activeTab: String = "OVERVIEW",
    val mapMode: String = "MAPLIBRE_3_LAYERS",
    val mapBasemap: String = "MAP",
    val selectedHubId: String = "ribeirao_preto",
    val selectedOimLayer: String = "OIL_GAS",
    val showOpenInfraMap: Boolean = true,
    val showEnergyDataBr: Boolean = true,
    val showMexPlanning: Boolean = false,
    val telemetryOptIn: Boolean = false,
    val checkedChecklistIds: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudTelemetryEventDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "NAVIGATION",
    val actionKey: String = "",
    val detail: String = "",
    val hasError: Boolean = false,
    val latencyMs: Long? = null,
    val createdAt: Timestamp? = null
)

sealed interface CloudSyncStatus {
    data object Idle : CloudSyncStatus
    data object Syncing : CloudSyncStatus
    data class Synced(val lastSyncedAtMillis: Long) : CloudSyncStatus
    data class Error(val reason: String) : CloudSyncStatus
}
