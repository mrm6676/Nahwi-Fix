package com.example.nahwifix.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudHistoryItem(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val originalText: String = "",
    val correctedText: String = "",
    val issueCount: Long = 0L,
    val strictnessMode: String = "CONSERVATIVE",
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val strictnessMode: String = "CONSERVATIVE",
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null
)
