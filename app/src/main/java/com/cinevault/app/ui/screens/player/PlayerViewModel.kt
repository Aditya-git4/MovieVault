package com.cinevault.app.ui.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playerController: PlayerController,
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    private val movieId: String = checkNotNull(savedStateHandle["movieId"])

    val isBuffering: StateFlow<Boolean> = playerController.isBuffering
    val errorMessage: StateFlow<String?> = playerController.errorMessage

    fun getPlayer(): ExoPlayer = playerController.getOrCreatePlayer()

    fun startPlayback() {
        playerController.playUrl(TEST_MEDIA_URL)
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

    companion object {
        const val TEST_MEDIA_URL =
            "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    }
}
