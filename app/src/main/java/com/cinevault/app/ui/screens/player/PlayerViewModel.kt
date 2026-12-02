package com.cinevault.app.ui.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeBridge
import com.cinevault.app.player.PlayerController
import com.cinevault.app.player.StreamSessionHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playerController: PlayerController,
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository,
    private val nativeBridge: NativeBridge,
    private val streamSessionHolder: StreamSessionHolder
) : ViewModel() {

    private val movieId: String = checkNotNull(savedStateHandle["movieId"])

    val isBuffering: StateFlow<Boolean> = playerController.isBuffering
    val errorMessage: StateFlow<String?> = playerController.errorMessage

    fun getPlayer(): ExoPlayer = playerController.getOrCreatePlayer()

    fun startPlayback() {
        viewModelScope.launch {
            val streamInfo = streamSessionHolder.consumePendingStream()
                ?: withContext(Dispatchers.IO) {
                    nativeBridge.resolveNative("test_id", "1080p", null)
                }
            playerController.play(streamInfo)
        }
    }

    fun saveProgressAndRelease() {
        val position = playerController.currentPositionMs()
        val duration = playerController.durationMs()
        playerController.release()

        viewModelScope.launch {
            val movie = movieRepository.getMovieById(movieId)
            libraryRepository.recordWatchHistory(
                movieId = movieId,
                title = movie?.title ?: "Movie $movieId",
                positionMs = position,
                durationMs = duration
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        playerController.release()
    }
}
