package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VideoHistoryRepository
import com.example.media.NarrationTtsController
import com.example.media.VideoExporter
import com.example.model.VideoClipRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val clipId: String,
    private val historyRepository: VideoHistoryRepository,
    private val ttsController: NarrationTtsController,
    private val currentUserId: String?
) : ViewModel() {

    val clip: StateFlow<VideoClipRecord?> = historyRepository.observeClipById(clipId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    private val _isPlaying = MutableStateFlow(true)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentTimeSec = MutableStateFlow(0f)
    val currentTimeSec: StateFlow<Float> = _currentTimeSec.asStateFlow()

    private val _voiceoverEnabled = MutableStateFlow(true)
    val voiceoverEnabled: StateFlow<Boolean> = _voiceoverEnabled.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _userNotice = MutableStateFlow<String?>(null)
    val userNotice: StateFlow<String?> = _userNotice.asStateFlow()

    private var playbackJob: Job? = null
    private var lastSpokenSceneIndex = -1

    init {
        startPlaybackLoop()
    }

    private fun startPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var lastTickMs = System.currentTimeMillis()
            while (isActive) {
                delay(33L)
                val nowMs = System.currentTimeMillis()
                val dt = ((nowMs - lastTickMs) / 1000f).coerceIn(0f, 0.1f)
                lastTickMs = nowMs

                val activeClip = clip.value ?: continue
                val totalSec = activeClip.duration.seconds.toFloat().coerceAtLeast(1f)
                if (_isPlaying.value) {
                    var nextTime = _currentTimeSec.value + dt
                    if (nextTime >= totalSec) {
                        nextTime = 0f
                        lastSpokenSceneIndex = -1
                    }
                    _currentTimeSec.value = nextTime
                    triggerSceneNarrationIfNeeded(activeClip, nextTime, totalSec)
                }
            }
        }
    }

    private fun triggerSceneNarrationIfNeeded(
        record: VideoClipRecord,
        elapsedSec: Float,
        totalSec: Float
    ) {
        if (!_voiceoverEnabled.value) return
        val scenes = record.storyboard.scenes
        if (scenes.isEmpty()) return
        val sceneDur = totalSec / scenes.size
        val idx = (elapsedSec / sceneDur).toInt().coerceIn(0, scenes.lastIndex)
        if (idx != lastSpokenSceneIndex) {
            lastSpokenSceneIndex = idx
            val line = scenes[idx].narrationLine
            if (line.isNotBlank()) {
                ttsController.speak(line)
            }
        }
    }

    fun togglePlayPause() {
        val next = !_isPlaying.value
        _isPlaying.value = next
        if (!next) {
            ttsController.stop()
        } else {
            lastSpokenSceneIndex = -1
        }
    }

    fun seekTo(seconds: Float) {
        val total = clip.value?.duration?.seconds?.toFloat() ?: 5f
        _currentTimeSec.value = seconds.coerceIn(0f, total)
        lastSpokenSceneIndex = -1
    }

    fun toggleVoiceover() {
        val next = !_voiceoverEnabled.value
        _voiceoverEnabled.value = next
        if (!next) {
            ttsController.stop()
        } else {
            lastSpokenSceneIndex = -1
        }
    }

    fun downloadToGallery(context: Context) {
        val activeClip = clip.value ?: return
        if (_isDownloading.value) return
        viewModelScope.launch {
            _isDownloading.value = true
            val result = VideoExporter.saveToGallery(
                context = context,
                mp4Path = activeClip.localMp4Path,
                title = activeClip.title
            )
            _isDownloading.value = false
            _userNotice.value = result.fold(
                onSuccess = { msg -> msg },
                onFailure = { err -> err.localizedMessage ?: "Download failed" }
            )
        }
    }

    fun shareClip(context: Context) {
        val activeClip = clip.value ?: return
        VideoExporter.shareVideoOrScript(
            context = context,
            mp4Path = activeClip.localMp4Path,
            title = activeClip.title,
            narrationScript = activeClip.narrationScript
        )
    }

    fun renameClip(newTitle: String) {
        viewModelScope.launch {
            historyRepository.renameClip(clipId, newTitle, currentUserId)
            _userNotice.value = "Title updated"
        }
    }

    fun consumeNotice() {
        _userNotice.value = null
    }

    override fun onCleared() {
        super.onCleared()
        playbackJob?.cancel()
        ttsController.release()
    }
}
