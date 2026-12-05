package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

data class VideoClipRecord(
    val id: String,
    val ownerUid: String,
    val prompt: String,
    val title: String,
    val style: VideoStyle,
    val duration: VideoDuration,
    val aspectRatio: VideoAspectRatio,
    val storyboard: VideoStoryboard,
    val narrationScript: String,
    val localMp4Path: String,
    val engineLabel: String,
    val syncedToCloud: Boolean,
    val createdAtMillis: Long
)

@Keep
@IgnoreExtraProperties
data class FirestoreVideoProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prompt: String = "",
    val title: String = "",
    val style: String = VideoStyle.CINEMATIC.name,
    val durationSeconds: Long = 5L,
    val aspectRatio: String = VideoAspectRatio.RATIO_16_9.name,
    val narrationScript: String = "",
    val sceneCount: Long = 3L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
