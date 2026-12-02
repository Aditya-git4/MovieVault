package com.cinevault.app.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeBridge
import com.cinevault.app.player.StreamSessionHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    private val nativeBridge: NativeBridge,
    private val streamSessionHolder: StreamSessionHolder
) : ViewModel() {

    private val movieId: String = checkNotNull(savedStateHandle["movieId"])

    private val _movie = MutableStateFlow<Movie?>(null)
    val movie: StateFlow<Movie?> = _movie.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    val isInWatchlist: StateFlow<Boolean> = libraryRepository
        .isInWatchlist(movieId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    init {
        viewModelScope.launch {
            _movie.value = movieRepository.getMovieById(movieId)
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
        if (_isResolvingStream.value) return
        viewModelScope.launch {
            _isResolvingStream.value = true
            try {
                val streamInfo = withContext(Dispatchers.IO) {
                    nativeBridge.resolveNative("test_id", "1080p", null)
                }
                streamSessionHolder.setPendingStream(streamInfo)
                onResolved(movieId)
            } finally {
                _isResolvingStream.value = false
            }
        }
    }
}
