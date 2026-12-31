package com.example.cloud

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val label: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?
): Exception {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    val payload = JSONObject().apply {
        put("error", error.message ?: error.toString())
        put("operationType", operationType.label)
        put("path", path ?: JSONObject.NULL)
        put("authInfo", JSONObject().apply {
            put("userId", user?.uid ?: JSONObject.NULL)
            put("email", user?.email ?: JSONObject.NULL)
            put("emailVerified", user?.isEmailVerified ?: false)
            put("isAnonymous", user?.isAnonymous ?: false)
            val providerArray = JSONArray()
            user?.providerData?.forEach { info ->
                providerArray.put(JSONObject().apply {
                    put("providerId", info.providerId)
                    put("email", info.email ?: JSONObject.NULL)
                })
            }
            put("providerInfo", providerArray)
        })
    }
    Log.e("FirestoreError", payload.toString(), error)
    return if (error is Exception) error else RuntimeException(payload.toString(), error)
}
