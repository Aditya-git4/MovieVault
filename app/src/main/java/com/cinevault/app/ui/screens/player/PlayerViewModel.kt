package com.cinevault.app.ui.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import com.cinevault.app.player.PlayerController
import com.cinevault.app.player.StreamSessionHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playerController: PlayerController,
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository,
    private val nativeResolverClient: NativeResolverClient,
    private val streamSessionHolder: StreamSessionHolder
) : ViewModel() {

    private val movieId: String = savedStateHandle.get<String>("movieId").orEmpty()

    private val _resolveError = MutableStateFlow<String?>(null)
    private val _isResolving = MutableStateFlow(false)

    val isBuffering: StateFlow<Boolean> = combine(
        playerController.isBuffering,
        _isResolving
    ) { buffering, resolving ->
        buffering || resolving
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false
    )

    val errorMessage: StateFlow<String?> = combine(
        playerController.errorMessage,
        _resolveError
    ) { playerErr, resolveErr ->
        resolveErr ?: playerErr
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    fun getPlayer(): ExoPlayer = playerController.getOrCreatePlayer()

    fun startPlayback() {
        viewModelScope.launch {
            _resolveError.value = null
            val pending = streamSessionHolder.consumePendingStream()
            if (pending != null) {
                playerController.play(pending)
                return@launch
            }

            if (movieId.isBlank()) {
                _resolveError.value = "Missing movie ID"
                return@launch
            }

            _isResolving.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val direct = nativeResolverClient.resolve(movieId, "1080p", null)
                    if (direct.isSuccess) {
                        direct
                    } else {
                        nativeResolverClient.resolve(movieId, "1080p", "1x1").let { tvAttempt ->
                            if (tvAttempt.isSuccess) tvAttempt else direct
                        }
                    }
                }
                result
                    .onSuccess { streamInfo ->
                        playerController.play(streamInfo)
                    }
                    .onFailure { error ->
                        _resolveError.value =
                            "Native resolver error: ${error.localizedMessage ?: error::class.simpleName}"
                    }
            } finally {
                _isResolving.value = false
            }
        }
    }

    fun saveProgressAndRelease() {
        val position = playerController.currentPositionMs()
        val duration = playerController.durationMs()
        playerController.release()

        if (movieId.isBlank()) return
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
