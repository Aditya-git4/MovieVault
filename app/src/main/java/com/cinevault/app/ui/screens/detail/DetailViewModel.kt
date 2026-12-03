package com.cinevault.app.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import com.cinevault.app.player.StreamSessionHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository,
    private val nativeResolverClient: NativeResolverClient,
    private val streamSessionHolder: StreamSessionHolder
) : ViewModel() {

    private val movieId: String = savedStateHandle.get<String>("movieId").orEmpty()

    private val _movie = MutableStateFlow<Movie?>(null)
    val movie: StateFlow<Movie?> = _movie.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    private val _errorEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errorEvents: SharedFlow<String> = _errorEvents.asSharedFlow()

    val isInWatchlist: StateFlow<Boolean> = libraryRepository
        .isInWatchlist(movieId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    init {
        if (movieId.isNotBlank()) {
            viewModelScope.launch {
                _movie.value = movieRepository.getMovieById(movieId) ?: Movie(
                    id = movieId,
                    title = "Title #$movieId",
                    year = 0,
                    posterUrl = "",
                    overview = "",
                    genre = "",
                    durationMinutes = 0,
                    rating = 0.0
                )
            }
        }
    }

    fun toggleWatchlist() {
        val current = _movie.value ?: return
        viewModelScope.launch {
            libraryRepository.toggleWatchlist(
                movieId = current.id,
                title = current.title,
                posterUrl = current.posterUrl
            )
        }
    }

    fun resolveAndPlay(onResolved: (String) -> Unit) {
        if (_isResolvingStream.value || movieId.isBlank()) return
        viewModelScope.launch {
            _isResolvingStream.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val direct = nativeResolverClient.resolve(movieId, "1080p", null)
                    if (direct.isSuccess) {
                        direct
                    } else {
                        // Retry as Season 1 Episode 1 in case the selected subject is a TV series.
                        nativeResolverClient.resolve(movieId, "1080p", "1x1").let { tvAttempt ->
                            if (tvAttempt.isSuccess) tvAttempt else direct
                        }
                    }
                }
                result
                    .onSuccess { streamInfo ->
                        streamSessionHolder.setPendingStream(streamInfo)
                        onResolved(movieId)
                    }
                    .onFailure { error ->
                        _errorEvents.tryEmit(
                            "Native resolver error: ${error.localizedMessage ?: error::class.simpleName}"
                        )
                    }
            } finally {
                _isResolvingStream.value = false
            }
        }
    }
}
