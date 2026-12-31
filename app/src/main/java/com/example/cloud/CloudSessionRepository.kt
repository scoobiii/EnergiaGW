package com.example.cloud

import android.content.Context
import com.example.R
import com.example.telemetry.TelemetryCategory
import com.example.telemetry.TelemetryEventRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface CloudSessionStore {
    val currentUserId: String?
    fun observeSession(userId: String): Flow<UserSessionDoc?>
    suspend fun saveSession(session: UserSessionDoc): Result<Unit>
    suspend fun recordTelemetryEvent(event: TelemetryEventRecord): Result<Unit>
    suspend fun fetchRecentTelemetryEvents(limitCount: Long = 100L): Result<List<TelemetryEventRecord>>
    suspend fun clearTelemetryEvents(): Result<Unit>
}

class CloudSessionRepository(
    context: Context
) : CloudSessionStore {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    override val currentUserId: String?
        get() = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()

    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Usuário não autenticado no Firebase Auth.")

    override fun observeSession(userId: String): Flow<UserSessionDoc?> = callbackFlow {
        val path = "users/$userId"
        val registration = db.collection("users").document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(handleFirestoreError(error, OperationType.GET, path))
                    return@addSnapshotListener
                }
                val doc = snapshot?.takeIf { it.exists() }
                    ?.toObject(UserSessionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                trySend(doc)
            }
        awaitClose { registration.remove() }
    }

    override suspend fun saveSession(session: UserSessionDoc): Result<Unit> = runCatching {
        val uid = requireUserId()
        val path = "users/$uid"
        val ref = db.collection("users").document(uid)
        try {
            val existing = ref.get().await()
            val cleanChecklist = session.checkedChecklistIds
                .filter { it.isNotBlank() }
                .distinct()
                .take(30)
            val safeHubId = session.selectedHubId.ifBlank { "ribeirao_preto" }.take(64)

            if (existing.exists()) {
                val updates = mapOf(
                    "activeTab" to session.activeTab,
                    "mapMode" to session.mapMode,
                    "mapBasemap" to session.mapBasemap,
                    "selectedHubId" to safeHubId,
                    "selectedOimLayer" to session.selectedOimLayer,
                    "showOpenInfraMap" to session.showOpenInfraMap,
                    "showEnergyDataBr" to session.showEnergyDataBr,
                    "showMexPlanning" to session.showMexPlanning,
                    "telemetryOptIn" to session.telemetryOptIn,
                    "checkedChecklistIds" to cleanChecklist,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "activeTab" to session.activeTab,
                    "mapMode" to session.mapMode,
                    "mapBasemap" to session.mapBasemap,
                    "selectedHubId" to safeHubId,
                    "selectedOimLayer" to session.selectedOimLayer,
                    "showOpenInfraMap" to session.showOpenInfraMap,
                    "showEnergyDataBr" to session.showEnergyDataBr,
                    "showMexPlanning" to session.showMexPlanning,
                    "telemetryOptIn" to session.telemetryOptIn,
                    "checkedChecklistIds" to cleanChecklist,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw handleFirestoreError(e, OperationType.WRITE, path)
        }
    }

    override suspend fun recordTelemetryEvent(event: TelemetryEventRecord): Result<Unit> = runCatching {
        val uid = requireUserId()
        val path = "users/$uid/telemetryEvents"
        val cleanKey = event.actionKey.ifBlank { "action" }.take(64)
        val cleanDetail = event.detail.take(240)
        val clampedLatency = event.latencyMs?.coerceIn(0L, 600_000L)
        val payload = hashMapOf<String, Any?>(
            "userId" to uid,
            "category" to event.category.name,
            "actionKey" to cleanKey,
            "detail" to cleanDetail,
            "hasError" to event.isError,
            "latencyMs" to clampedLatency,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            db.collection("users").document(uid)
                .collection("telemetryEvents")
                .add(payload)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    override suspend fun fetchRecentTelemetryEvents(limitCount: Long): Result<List<TelemetryEventRecord>> = runCatching {
        val uid = requireUserId()
        val path = "users/$uid/telemetryEvents"
        try {
            val snapshot = db.collection("users").document(uid)
                .collection("telemetryEvents")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount.coerceIn(1L, 200L))
                .get()
                .await()
            snapshot.documents.mapNotNull { doc ->
                val item = doc.toObject(
                    CloudTelemetryEventDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return@mapNotNull null
                TelemetryEventRecord(
                    id = doc.id.hashCode().toLong(),
                    category = runCatching { TelemetryCategory.valueOf(item.category) }
                        .getOrDefault(TelemetryCategory.NAVIGATION),
                    actionKey = item.actionKey,
                    detail = item.detail,
                    isError = item.hasError,
                    latencyMs = item.latencyMs,
                    createdAtMillis = item.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw handleFirestoreError(e, OperationType.LIST, path)
        }
    }

    override suspend fun clearTelemetryEvents(): Result<Unit> = runCatching {
        val uid = requireUserId()
        val path = "users/$uid/telemetryEvents"
        try {
            val col = db.collection("users").document(uid).collection("telemetryEvents")
            val snapshot = col.get().await()
            if (snapshot.isEmpty) return@runCatching
            snapshot.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw handleFirestoreError(e, OperationType.DELETE, path)
        }
    }
}
