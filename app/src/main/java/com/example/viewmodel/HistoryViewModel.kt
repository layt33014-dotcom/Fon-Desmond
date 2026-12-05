package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VideoHistoryRepository
import com.example.model.FirestoreVideoProject
import com.example.model.VideoClipRecord
import com.example.model.VideoStyle
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "HistoryViewModel"

sealed interface CloudHistoryUiState {
    data object GuestOnly : CloudHistoryUiState
    data object Loading : CloudHistoryUiState
    data class Success(val cloudProjects: List<FirestoreVideoProject>) : CloudHistoryUiState
    data class Error(val message: String) : CloudHistoryUiState
}

class HistoryViewModel(
    private val historyRepository: VideoHistoryRepository,
    private val currentUserId: String?
) : ViewModel() {

    private val _selectedStyleFilter = MutableStateFlow<VideoStyle?>(null)
    val selectedStyleFilter: StateFlow<VideoStyle?> = _selectedStyleFilter.asStateFlow()

    val localClips: StateFlow<List<VideoClipRecord>> = combine(
        historyRepository.observeLocalClips(),
        _selectedStyleFilter
    ) { clips, filter ->
        if (filter == null) clips else clips.filter { it.style == filter }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val allLocalCount: StateFlow<Int> = historyRepository.observeLocalClips()
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = 0
        )

    val cloudState: StateFlow<CloudHistoryUiState> = if (currentUserId.isNullOrBlank()) {
        flowOf(CloudHistoryUiState.GuestOnly)
    } else {
        historyRepository.observeCloudVideos(currentUserId)
            .map<List<FirestoreVideoProject>, CloudHistoryUiState> { CloudHistoryUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud history", rootError)
                emit(CloudHistoryUiState.Error(rootError.localizedMessage ?: "Cloud sync unavailable"))
            }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = if (currentUserId.isNullOrBlank()) CloudHistoryUiState.GuestOnly else CloudHistoryUiState.Loading
    )

    fun setStyleFilter(style: VideoStyle?) {
        _selectedStyleFilter.value = style
    }

    fun deleteClip(clip: VideoClipRecord) {
        viewModelScope.launch {
            historyRepository.deleteClip(clip, currentUserId)
        }
    }

    fun renameClip(clipId: String, newTitle: String) {
        viewModelScope.launch {
            historyRepository.renameClip(clipId, newTitle, currentUserId)
        }
    }
}
