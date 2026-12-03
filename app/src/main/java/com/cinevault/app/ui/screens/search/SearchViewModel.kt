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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val movieRepository: MovieRepository,
    private val nativeResolverClient: NativeResolverClient,
    private val userTasteStore: com.cinevault.app.data.local.UserTasteStore
) : ViewModel() {

    val suggestedQueries: List<String> = listOf(
        "Inception",
        "Interstellar",
        "Dune",
        "Breaking Bad",
        "Spider-Man",
        "Oppenheimer",
        "Stranger Things",
        "John Wick"
    )

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _retryTrigger = MutableStateFlow(0)

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val results: StateFlow<List<Movie>> = combine(
        _query.debounce(350),
        _retryTrigger
    ) { raw, _ -> raw }
        .flatMapLatest { raw ->
            flow {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) {
                    _errorMessage.value = null
                    _isLoading.value = false
                    emit(emptyList())
                    return@flow
                }

                _isLoading.value = true
                _errorMessage.value = null
                val nativeResult = nativeResolverClient.search(trimmed)
                nativeResult
                    .onSuccess { movies ->
                        movieRepository.cacheMovies(movies)
                        if (movies.isNotEmpty()) {
                            userTasteStore.recordSearch(trimmed)
                        }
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

    fun retry() {
        if (_query.value.isNotBlank()) {
            _retryTrigger.value += 1
        }
    }
}
