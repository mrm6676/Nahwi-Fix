package com.example.nahwifix.data.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

object FirestoreErrorHandler {
    private const val TAG = "FirestoreError"

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String
    ): Throwable {
        val user = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Throwable) {
            null
        }
        val payload = buildJsonObject {
            put("error", error.message ?: error::class.java.simpleName)
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", buildJsonObject {
                put("userId", user?.uid ?: "")
                put("email", user?.email ?: "")
                put("emailVerified", user?.isEmailVerified ?: false)
                put("isAnonymous", user?.isAnonymous ?: false)
                put("providerCount", user?.providerData?.size ?: 0)
            })
        }
        Log.e(TAG, Json.encodeToString(payload), error)
        return error
    }
}
