package com.cinevault.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val movieRepository: MovieRepository,
    private val nativeResolverClient: NativeResolverClient
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val results: StateFlow<List<Movie>> = _query
        .debounce(350)
        .flatMapLatest { raw ->
            flow {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) {
                    _errorMessage.value = null
                    _isLoading.value = false
                    emit(movieRepository.getMovies().first())
                    return@flow
                }

                _isLoading.value = true
                _errorMessage.value = null
                val nativeResult = nativeResolverClient.search(trimmed)
                nativeResult
                    .onSuccess { movies ->
                        movieRepository.cacheMovies(movies)
                        emit(movies)
                    }
                    .onFailure { error ->
                        _errorMessage.value = error.localizedMessage ?: error::class.simpleName ?: "Unknown search error"
                        emit(emptyList())
                    }
                _isLoading.value = false
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
    }
}
