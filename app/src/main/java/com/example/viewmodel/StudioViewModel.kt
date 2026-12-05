package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VideoHistoryRepository
import com.example.media.AiStoryboardService
import com.example.media.Mp4VideoRenderer
import com.example.model.VideoAspectRatio
import com.example.model.VideoClipRecord
import com.example.model.VideoDuration
import com.example.model.VideoStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "StudioViewModel"

sealed interface GenerationUiState {
    data object Idle : GenerationUiState
    data class Generating(
        val stageLabel: String,
        val detailLabel: String,
        val progress: Float
    ) : GenerationUiState
    data class Error(val message: String) : GenerationUiState
}

data class StudioDraftState(
    val prompt: String = "",
    val style: VideoStyle = VideoStyle.CARTOON,
    val duration: VideoDuration = VideoDuration.FIVE,
    val aspectRatio: VideoAspectRatio = VideoAspectRatio.RATIO_9_16
)

class StudioViewModel(
    private val aiStoryboardService: AiStoryboardService,
    private val mp4Renderer: Mp4VideoRenderer,
    private val historyRepository: VideoHistoryRepository,
    private val currentUserId: String?
) : ViewModel() {

    private val _draft = MutableStateFlow(StudioDraftState())
    val draft: StateFlow<StudioDraftState> = _draft.asStateFlow()

    private val _generationState = MutableStateFlow<GenerationUiState>(GenerationUiState.Idle)
    val generationState: StateFlow<GenerationUiState> = _generationState.asStateFlow()

    private val _readyClipId = MutableStateFlow<String?>(null)
    val readyClipId: StateFlow<String?> = _readyClipId.asStateFlow()

    fun updatePrompt(value: String) {
        _draft.update { it.copy(prompt = value.take(450)) }
        if (_generationState.value is GenerationUiState.Error) {
            _generationState.value = GenerationUiState.Idle
        }
    }

    fun selectStyle(style: VideoStyle) {
        _draft.update { it.copy(style = style) }
    }

    fun selectDuration(duration: VideoDuration) {
        _draft.update { it.copy(duration = duration) }
    }

    fun selectAspectRatio(aspectRatio: VideoAspectRatio) {
        _draft.update { it.copy(aspectRatio = aspectRatio) }
    }

    fun dismissError() {
        if (_generationState.value is GenerationUiState.Error) {
            _generationState.value = GenerationUiState.Idle
        }
    }

    fun consumeReadyClip() {
        _readyClipId.value = null
    }

    fun generateVideo() {
        val currentDraft = _draft.value
        val cleanPrompt = currentDraft.prompt.trim()
        if (cleanPrompt.isEmpty()) {
            _generationState.value = GenerationUiState.Error("Enter a video idea first, like \"a cat dancing in Bamenda\".")
            return
        }
        if (_generationState.value is GenerationUiState.Generating) return

        viewModelScope.launch {
            _generationState.value = GenerationUiState.Generating(
                stageLabel = "Directing AI Storyboard",
                detailLabel = "Composing ${currentDraft.duration.sceneCount} ${currentDraft.style.label.lowercase()} scenes...",
                progress = 0.12f
            )
            try {
                val storyboard = aiStoryboardService.generateStoryboard(
                    userPrompt = cleanPrompt,
                    style = currentDraft.style,
                    duration = currentDraft.duration,
                    aspectRatio = currentDraft.aspectRatio,
                    onStreamChunk = { chunks ->
                        val stepProgress = (0.15f + (chunks * 0.025f)).coerceAtMost(0.45f)
                        _generationState.value = GenerationUiState.Generating(
                            stageLabel = "Directing AI Storyboard",
                            detailLabel = "Writing script & motion cues ($chunks chunks)...",
                            progress = stepProgress
                        )
                    }
                )

                val clipId = UUID.randomUUID().toString()
                _generationState.value = GenerationUiState.Generating(
                    stageLabel = "Rendering Video Frames",
                    detailLabel = "Encoding ${currentDraft.aspectRatio.label} MP4 (${currentDraft.duration.label})...",
                    progress = 0.5f
                )

                val mp4Path = mp4Renderer.renderToMp4(
                    clipId = clipId,
                    storyboard = storyboard,
                    style = currentDraft.style,
                    duration = currentDraft.duration,
                    aspectRatio = currentDraft.aspectRatio,
                    onProgress = { renderProgress ->
                        _generationState.value = GenerationUiState.Generating(
                            stageLabel = "Rendering Video Frames",
                            detailLabel = "Encoding ${currentDraft.aspectRatio.label} MP4 (${(renderProgress * 100).toInt()}%)...",
                            progress = 0.5f + renderProgress * 0.42f
                        )
                    }
                ).orEmpty()

                _generationState.value = GenerationUiState.Generating(
                    stageLabel = "Saving to Studio Library",
                    detailLabel = if (currentUserId != null) "Saving locally & syncing..." else "Saving to local storage...",
                    progress = 0.95f
                )

                val record = VideoClipRecord(
                    id = clipId,
                    ownerUid = currentUserId ?: "guest",
                    prompt = cleanPrompt,
                    title = storyboard.title,
                    style = currentDraft.style,
                    duration = currentDraft.duration,
                    aspectRatio = currentDraft.aspectRatio,
                    storyboard = storyboard,
                    narrationScript = storyboard.narrationScript,
                    localMp4Path = mp4Path,
                    engineLabel = if (mp4Path.isNotBlank()) "Gemini AI + MP4 Studio" else "Gemini AI Motion Studio",
                    syncedToCloud = false,
                    createdAtMillis = System.currentTimeMillis()
                )

                historyRepository.saveGeneratedClip(record, currentUserId)
                _generationState.value = GenerationUiState.Idle
                _readyClipId.value = clipId
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI storyboard generation timed out", e)
                _generationState.value = GenerationUiState.Error(
                    "AI generation timed out. Check your connection and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video generation failed", e)
                _generationState.value = GenerationUiState.Error(
                    e.localizedMessage ?: "Failed to generate video. Please try again."
                )
            }
        }
    }
}
