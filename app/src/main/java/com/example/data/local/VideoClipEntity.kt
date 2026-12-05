package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_clips")
data class VideoClipEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val prompt: String,
    val title: String,
    val style: String,
    val durationSeconds: Int,
    val aspectRatio: String,
    val storyboardJson: String,
    val narrationScript: String,
    val localMp4Path: String,
    val engineLabel: String,
    val syncedToCloud: Boolean,
    val createdAtMillis: Long
)
