package com.example.data

import com.example.data.local.VideoClipDao
import com.example.data.local.VideoClipEntity
import com.example.data.remote.FirestoreVideoRepository
import com.example.model.FirestoreVideoProject
import com.example.model.MotionType
import com.example.model.SubjectMotif
import com.example.model.VideoAspectRatio
import com.example.model.VideoClipRecord
import com.example.model.VideoDuration
import com.example.model.VideoScene
import com.example.model.VideoStoryboard
import com.example.model.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class VideoHistoryRepository(
    private val dao: VideoClipDao,
    private val firestoreRepo: FirestoreVideoRepository
) {
    fun observeLocalClips(): Flow<List<VideoClipRecord>> =
        dao.observeAllClips().map { list -> list.mapNotNull { it.toRecord() } }

    fun observeClipById(id: String): Flow<VideoClipRecord?> =
        dao.observeClipById(id).map { it?.toRecord() }

    suspend fun getClipById(id: String): VideoClipRecord? =
        dao.getClipById(id)?.toRecord()

    fun observeCloudVideos(userId: String): Flow<List<FirestoreVideoProject>> =
        firestoreRepo.observeUserVideos(userId)

    suspend fun saveGeneratedClip(clip: VideoClipRecord, signedInUid: String?): Result<Boolean> {
        dao.upsertClip(clip.toEntity())
        if (!signedInUid.isNullOrBlank()) {
            val syncResult = firestoreRepo.saveVideoProject(clip)
            if (syncResult.isSuccess) {
                dao.markSynced(clip.id, synced = true, ownerUid = signedInUid)
                return Result.success(true)
            }
            return Result.failure(syncResult.exceptionOrNull() ?: IllegalStateException("Cloud sync failed"))
        }
        return Result.success(false)
    }

    suspend fun renameClip(id: String, newTitle: String, signedInUid: String?): Result<Unit> {
        val cleanTitle = newTitle.trim().take(120)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Title cannot be empty"))
        dao.updateTitle(id, cleanTitle)
        if (!signedInUid.isNullOrBlank()) {
            return firestoreRepo.renameVideoProject(signedInUid, id, cleanTitle)
        }
        return Result.success(Unit)
    }

    suspend fun deleteClip(clip: VideoClipRecord, signedInUid: String?): Result<Unit> {
        dao.deleteById(clip.id)
        withContext(Dispatchers.IO) {
            if (clip.localMp4Path.isNotBlank()) {
                runCatching { File(clip.localMp4Path).delete() }
            }
        }
        if (!signedInUid.isNullOrBlank() && clip.syncedToCloud) {
            return firestoreRepo.deleteVideoProject(signedInUid, clip.id)
        }
        return Result.success(Unit)
    }

    private fun VideoClipRecord.toEntity(): VideoClipEntity = VideoClipEntity(
        id = id,
        ownerUid = ownerUid,
        prompt = prompt,
        title = title,
        style = style.name,
        durationSeconds = duration.seconds,
        aspectRatio = aspectRatio.name,
        storyboardJson = storyboard.toJsonString(),
        narrationScript = narrationScript,
        localMp4Path = localMp4Path,
        engineLabel = engineLabel,
        syncedToCloud = syncedToCloud,
        createdAtMillis = createdAtMillis
    )

    private fun VideoClipEntity.toRecord(): VideoClipRecord? {
        val parsedStoryboard = VideoStoryboard.fromJsonString(storyboardJson) ?: VideoStoryboard(
            title = title,
            mood = "Dynamic",
            narrationScript = narrationScript,
            scenes = listOf(
                VideoScene(
                    caption = title,
                    visualCue = prompt,
                    narrationLine = narrationScript,
                    subjectMotif = SubjectMotif.MUSIC_BEAT,
                    primaryColorHex = "#0F172A",
                    secondaryColorHex = "#1E1B4B",
                    accentColorHex = "#22D3EE",
                    motionType = MotionType.ZOOM_IN,
                    locationLabel = ""
                )
            )
        )
        return VideoClipRecord(
            id = id,
            ownerUid = ownerUid,
            prompt = prompt,
            title = title,
            style = VideoStyle.fromRaw(style),
            duration = VideoDuration.fromSeconds(durationSeconds),
            aspectRatio = VideoAspectRatio.fromRaw(aspectRatio),
            storyboard = parsedStoryboard,
            narrationScript = narrationScript,
            localMp4Path = localMp4Path,
            engineLabel = engineLabel,
            syncedToCloud = syncedToCloud,
            createdAtMillis = createdAtMillis
        )
    }
}
