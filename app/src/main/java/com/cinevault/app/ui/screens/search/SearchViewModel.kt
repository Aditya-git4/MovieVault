package com.cinevault.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.data.local.UserTasteStore
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val movieRepository: MovieRepository,
    private val nativeResolverClient: NativeResolverClient,
    private val userTasteStore: UserTasteStore
) : ViewModel() {

    val suggestedQueries: List<String> = listOf(
        "Avengers",
        "Venom",
        "Inception",
        "Interstellar",
        "Dune",
        "Breaking Bad",
        "Spider-Man",
        "Stranger Things",
        "One Piece",
        "John Wick"
    )

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<List<Movie>>(emptyList())
    val results: StateFlow<List<Movie>> = _results.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
        val trimmed = newQuery.trim()
        searchJob?.cancel()

        if (trimmed.isEmpty()) {
            _isLoading.value = false
            _errorMessage.value = null
            _results.value = emptyList()
            return
        }

        // Wait for at least 2 characters while typing to avoid noisy single-letter bursts
        if (trimmed.length < 2) {
            _isLoading.value = false
            _errorMessage.value = null
            return
        }

        scheduleSearch(trimmed, debounceMs = 450L)
    }

    fun selectSuggestion(term: String) {
        _query.value = term
        searchJob?.cancel()
        scheduleSearch(term.trim(), debounceMs = 0L)
    }

    fun submitSearch() {
        val trimmed = _query.value.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        scheduleSearch(trimmed, debounceMs = 0L)
    }

    fun retry() {
        submitSearch()
    }

    fun onMovieTapped(movie: Movie) {
        userTasteStore.recordTitleInteraction(movie.title)
    }

    private fun scheduleSearch(term: String, debounceMs: Long) {
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val nativeResult = nativeResolverClient.search(term)
                // Only apply result if the user hasn't already changed the query
                if (_query.value.trim() != term) return@launch

                nativeResult
                    .onSuccess { rawMovies ->
                        val uniqueMovies = rawMovies.distinctBy { it.id }
                        movieRepository.cacheMovies(uniqueMovies)
                        if (uniqueMovies.isNotEmpty()) {
                            userTasteStore.recordSearch(term)
                        }
                        _results.value = uniqueMovies
                        _errorMessage.value = null
                    }
                    .onFailure { error ->
                        if (error is CancellationException) throw error
                        _errorMessage.value = error.localizedMessage
                            ?: error::class.simpleName
                            ?: "Unable to search right now"
                        _results.value = emptyList()
                    }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (_query.value.trim() == term) {
                    _errorMessage.value = t.localizedMessage ?: "Search interrupted"
                }
            } finally {
                if (_query.value.trim() == term) {
                    _isLoading.value = false
                }
            }
        }
    }
}
