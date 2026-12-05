package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoClipDao {
    @Query("SELECT * FROM video_clips ORDER BY createdAtMillis DESC")
    fun observeAllClips(): Flow<List<VideoClipEntity>>

    @Query("SELECT * FROM video_clips WHERE id = :id LIMIT 1")
    fun observeClipById(id: String): Flow<VideoClipEntity?>

    @Query("SELECT * FROM video_clips WHERE id = :id LIMIT 1")
    suspend fun getClipById(id: String): VideoClipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClip(clip: VideoClipEntity)

    @Query("UPDATE video_clips SET title = :title WHERE id = :id")
    suspend fun updateTitle(id: String, title: String)

    @Query("UPDATE video_clips SET syncedToCloud = :synced, ownerUid = :ownerUid WHERE id = :id")
    suspend fun markSynced(id: String, synced: Boolean, ownerUid: String)

    @Query("DELETE FROM video_clips WHERE id = :id")
    suspend fun deleteById(id: String)
}
