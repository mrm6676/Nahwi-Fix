package com.example.nahwifix.data.firebase

import android.content.Context
import com.example.nahwifix.R
import com.example.nahwifix.data.HistoryEntity
import com.example.nahwifix.model.StrictnessMode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

class CloudHistoryRepository(context: Context) {

    private val databaseId: String = context.getString(R.string.firestore_database_id)
    private val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(databaseId)
    }
    private val auth: FirebaseAuth by lazy {
        FirebaseAuth.getInstance()
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google to access cloud history.")
        }
        return uid
    }

    private fun userDoc(uid: String) = firestore.collection("users").document(uid)

    private fun historyCollection(uid: String) = userDoc(uid).collection("history")

    fun observeHistory(uid: String): Flow<List<CloudHistoryItem>> {
        val path = "users/$uid/history"
        return historyCollection(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(
                        CloudHistoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                throw FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, path)
            }
    }

    suspend fun upsertUserProfile(
        user: FirebaseUser,
        strictnessMode: StrictnessMode
    ): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = userDoc(uid)
            val existing = docRef.get().await()
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "displayName" to user.displayName?.take(120),
                "email" to user.email?.take(160),
                "photoUrl" to user.photoUrl?.toString()?.take(500),
                "strictnessMode" to strictnessMode.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }
            docRef.set(payload.filterValues { it != null }, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    suspend fun saveCheck(
        original: String,
        corrected: String,
        issueCount: Int,
        strictnessMode: StrictnessMode
    ): Result<String> {
        val trimmedOriginal = original.trim()
        if (trimmedOriginal.isEmpty()) {
            return Result.failure(IllegalArgumentException("Original text cannot be empty."))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docId = deterministicHistoryId(trimmedOriginal)
        val path = "users/$uid/history/$docId"
        return try {
            val docRef = historyCollection(uid).document(docId)
            val existing = docRef.get().await()
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "originalText" to trimmedOriginal.take(15000),
                "correctedText" to corrected.trim().take(15000),
                "issueCount" to issueCount.coerceIn(0, 5000).toLong(),
                "strictnessMode" to strictnessMode.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }
            docRef.set(payload.filterValues { it != null }, SetOptions.merge()).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(FirestoreErrorHandler.handleFirestoreError(e, OperationType.CREATE, path))
        }
    }

    suspend fun deleteCheck(docId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/history/$docId"
        return try {
            historyCollection(uid).document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun deleteCheckByOriginalText(originalText: String): Result<Unit> {
        val trimmed = originalText.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        return deleteCheck(deterministicHistoryId(trimmed))
    }

    suspend fun clearAllHistory(): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/history"
        return try {
            val snapshot = historyCollection(uid).limit(500).get().await()
            if (snapshot.isEmpty) return Result.success(Unit)
            val batch = firestore.batch()
            snapshot.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, path))
        }
    }

    suspend fun syncLocalHistory(
        localItems: List<HistoryEntity>,
        strictnessMode: StrictnessMode
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (localItems.isEmpty()) return Result.success(0)
        val path = "users/$uid/history"
        return try {
            var synced = 0
            localItems.distinctBy { it.originalText.trim() }.take(50).forEach { item ->
                val result = saveCheck(
                    original = item.originalText,
                    corrected = item.correctedText,
                    issueCount = item.issueCount,
                    strictnessMode = strictnessMode
                )
                if (result.isSuccess) synced++
            }
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path))
        }
    }

    private fun deterministicHistoryId(originalText: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(originalText.trim().toByteArray(Charsets.UTF_8))
        return "h_" + digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
