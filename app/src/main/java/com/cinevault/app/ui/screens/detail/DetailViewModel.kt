package com.cinevault.app.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.data.local.SeriesProgressState
import com.cinevault.app.data.local.SeriesProgressStore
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

data class EpisodeUiItem(
    val season: Int,
    val episode: Int,
    val isWatched: Boolean,
    val isUpNext: Boolean,
    val positionMs: Long,
    val durationMs: Long
) {
    val code: String get() = "${season}x${episode}"
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository,
    private val nativeResolverClient: NativeResolverClient,
    private val streamSessionHolder: StreamSessionHolder,
    private val seriesProgressStore: SeriesProgressStore
) : ViewModel() {

    private val movieId: String = savedStateHandle.get<String>("movieId").orEmpty()

    val availableQualities: List<String> = listOf("1080p", "720p", "480p")

    private val _movie = MutableStateFlow<Movie?>(null)
    val movie: StateFlow<Movie?> = _movie.asStateFlow()

    private val _selectedQuality = MutableStateFlow("1080p")
    val selectedQuality: StateFlow<String> = _selectedQuality.asStateFlow()

    private val _isSeriesMode = MutableStateFlow(false)
    val isSeriesMode: StateFlow<Boolean> = _isSeriesMode.asStateFlow()

    private val _season = MutableStateFlow(1)
    val season: StateFlow<Int> = _season.asStateFlow()

    private val _episode = MutableStateFlow(1)
    val episode: StateFlow<Int> = _episode.asStateFlow()

    private val _seasonCount = MutableStateFlow(5)
    val seasonCount: StateFlow<Int> = _seasonCount.asStateFlow()

    private val _visibleEpisodeCount = MutableStateFlow(12)
    val visibleEpisodeCount: StateFlow<Int> = _visibleEpisodeCount.asStateFlow()

    private val _seriesProgress = MutableStateFlow(SeriesProgressState())
    val seriesProgress: StateFlow<SeriesProgressState> = _seriesProgress.asStateFlow()

    private val _episodesForSeason = MutableStateFlow<List<EpisodeUiItem>>(emptyList())
    val episodesForSeason: StateFlow<List<EpisodeUiItem>> = _episodesForSeason.asStateFlow()

    private val _lastPositionMs = MutableStateFlow(0L)
    val lastPositionMs: StateFlow<Long> = _lastPositionMs.asStateFlow()

    private val _isResolvingStream = MutableStateFlow(false)
    val isResolvingStream: StateFlow<Boolean> = _isResolvingStream.asStateFlow()

    private val _resolvingLabel = MutableStateFlow<String?>(null)
    val resolvingLabel: StateFlow<String?> = _resolvingLabel.asStateFlow()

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
                val loadedMovie = movieRepository.getMovieById(movieId) ?: Movie(
                    id = movieId,
                    title = "Title #$movieId",
                    year = 0,
                    posterUrl = "",
                    overview = "",
                    genre = "",
                    durationMinutes = 0,
                    rating = 0.0
                )
                _movie.value = loadedMovie
                _lastPositionMs.value = libraryRepository.getLastPositionMs(movieId)

                val savedProgress = seriesProgressStore.getState(movieId)
                _seriesProgress.value = savedProgress
                _isSeriesMode.value = savedProgress.isSeries
                _season.value = savedProgress.currentSeason
                _episode.value = if (savedProgress.isWatched(savedProgress.currentSeason, savedProgress.currentEpisode)) {
                    savedProgress.currentEpisode + 1
                } else {
                    savedProgress.currentEpisode
                }
                if (_season.value > _seasonCount.value) {
                    _seasonCount.value = _season.value + 2
                }
                if (_episode.value > _visibleEpisodeCount.value) {
                    _visibleEpisodeCount.value = ((_episode.value / 12) + 1) * 12
                }
                rebuildEpisodeList()

                // Auto-detect if this title is a Series / Anime when not yet classified.
                if (!savedProgress.isSeries) {
                    detectIfSeriesInBackground()
                }
            }
        }
    }

    fun refreshProgress() {
        if (movieId.isBlank()) return
        viewModelScope.launch {
            _lastPositionMs.value = libraryRepository.getLastPositionMs(movieId)
            val savedProgress = seriesProgressStore.getState(movieId)
            _seriesProgress.value = savedProgress
            if (savedProgress.isSeries) {
                _isSeriesMode.value = true
                _season.value = savedProgress.currentSeason
                _episode.value = if (savedProgress.isWatched(savedProgress.currentSeason, savedProgress.currentEpisode)) {
                    savedProgress.currentEpisode + 1
                } else {
                    savedProgress.currentEpisode
                }
            }
            rebuildEpisodeList()
        }
    }

    private fun detectIfSeriesInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            val movieAttempt = nativeResolverClient.resolve(movieId, "720p", null)
            if (movieAttempt.isFailure) {
                val seriesAttempt = nativeResolverClient.resolve(movieId, "720p", "1x1")
                if (seriesAttempt.isSuccess) {
                    seriesProgressStore.markAsSeries(movieId, true)
                    val updated = seriesProgressStore.getState(movieId)
                    _seriesProgress.value = updated
                    _isSeriesMode.value = true
                    rebuildEpisodeList()
                }
            }
        }
    }

    fun selectQuality(quality: String) {
        _selectedQuality.value = quality
    }

    fun setSeriesMode(enabled: Boolean) {
        _isSeriesMode.value = enabled
        seriesProgressStore.markAsSeries(movieId, enabled)
        rebuildEpisodeList()
    }

    fun selectSeason(newSeason: Int) {
        val clamped = newSeason.coerceIn(1, 50)
        _season.value = clamped
        if (clamped >= _seasonCount.value) {
            _seasonCount.value = clamped + 1
        }
        _visibleEpisodeCount.value = 12
        rebuildEpisodeList()
    }

    fun addSeasonTab() {
        val next = (_seasonCount.value + 1).coerceAtMost(50)
        _seasonCount.value = next
        _season.value = next
        _visibleEpisodeCount.value = 12
        rebuildEpisodeList()
    }

    fun loadMoreEpisodes() {
        _visibleEpisodeCount.value = (_visibleEpisodeCount.value + 12).coerceAtMost(240)
        rebuildEpisodeList()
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
        if (_isSeriesMode.value) {
            val progress = _seriesProgress.value
            val targetSeason = progress.currentSeason
            val targetEpisode = if (progress.isWatched(progress.currentSeason, progress.currentEpisode)) {
                progress.currentEpisode + 1
            } else {
                progress.currentEpisode
            }
            resolveAndPlayEpisode(targetSeason, targetEpisode, onResolved)
            return
        }

        if (_isResolvingStream.value || movieId.isBlank()) return
        val quality = _selectedQuality.value
        val title = _movie.value?.title.orEmpty()

        viewModelScope.launch {
            _isResolvingStream.value = true
            _resolvingLabel.value = "Resolving $quality..."
            try {
                var effectiveEpisode: String? = null
                val result = withContext(Dispatchers.IO) {
                    val direct = nativeResolverClient.resolve(movieId, quality, null)
                    if (direct.isSuccess) {
                        direct
                    } else {
                        // Retry as Season 1 Episode 1 in case the selected subject is a TV series/anime.
                        nativeResolverClient.resolve(movieId, quality, "1x1").let { tvAttempt ->
                            if (tvAttempt.isSuccess) {
                                effectiveEpisode = "1x1"
                                seriesProgressStore.setCurrentEpisode(movieId, 1, 1)
                                tvAttempt
                            } else {
                                direct
                            }
                        }
                    }
                }
                result
                    .onSuccess { streamInfo ->
                        if (effectiveEpisode != null) {
                            _isSeriesMode.value = true
                            _seriesProgress.value = seriesProgressStore.getState(movieId)
                            rebuildEpisodeList()
                        }
                        streamSessionHolder.setPendingStream(
                            streamInfo = streamInfo,
                            title = title,
                            quality = quality,
                            episode = effectiveEpisode
                        )
                        onResolved(movieId)
                    }
                    .onFailure { error ->
                        _errorEvents.tryEmit(
                            "Native resolver error: ${error.localizedMessage ?: error::class.simpleName}"
                        )
                    }
            } finally {
                _isResolvingStream.value = false
                _resolvingLabel.value = null
            }
        }
    }

    fun resolveAndPlayNextEpisode(onResolved: (String) -> Unit) {
        val progress = _seriesProgress.value
        val nextSeason = progress.currentSeason
        val nextEpisode = progress.currentEpisode + 1
        resolveAndPlayEpisode(
            seasonNum = nextSeason,
            episodeNum = nextEpisode,
            onResolved = onResolved,
            allowSeasonRollover = true
        )
    }

    fun resolveAndPlayEpisode(
        seasonNum: Int,
        episodeNum: Int,
        onResolved: (String) -> Unit,
        allowSeasonRollover: Boolean = false
    ) {
        if (_isResolvingStream.value || movieId.isBlank()) return
        val quality = _selectedQuality.value
        val title = _movie.value?.title.orEmpty()

        viewModelScope.launch {
            _isResolvingStream.value = true
            _resolvingLabel.value = "Loading S${seasonNum} E${episodeNum}..."
            try {
                var resolvedSeason = seasonNum
                var resolvedEpisode = episodeNum
                val result = withContext(Dispatchers.IO) {
                    val primary = nativeResolverClient.resolve(movieId, quality, "${seasonNum}x${episodeNum}")
                    if (primary.isSuccess || !allowSeasonRollover) {
                        primary
                    } else {
                        // Roll over to next season Episode 1 if end of current season reached.
                        val nextSeason = seasonNum + 1
                        nativeResolverClient.resolve(movieId, quality, "${nextSeason}x1").let { rollover ->
                            if (rollover.isSuccess) {
                                resolvedSeason = nextSeason
                                resolvedEpisode = 1
                                rollover
                            } else {
                                primary
                            }
                        }
                    }
                }
                result
                    .onSuccess { streamInfo ->
                        seriesProgressStore.setCurrentEpisode(movieId, resolvedSeason, resolvedEpisode)
                        _isSeriesMode.value = true
                        _season.value = resolvedSeason
                        _episode.value = resolvedEpisode
                        _seriesProgress.value = seriesProgressStore.getState(movieId)
                        rebuildEpisodeList()

                        streamSessionHolder.setPendingStream(
                            streamInfo = streamInfo,
                            title = title,
                            quality = quality,
                            episode = "${resolvedSeason}x${resolvedEpisode}"
                        )
                        onResolved(movieId)
                    }
                    .onFailure { error ->
                        _errorEvents.tryEmit(
                            "Episode S${seasonNum} E${episodeNum} unavailable: ${error.localizedMessage ?: error::class.simpleName}"
                        )
                    }
            } finally {
                _isResolvingStream.value = false
                _resolvingLabel.value = null
            }
        }
    }

    private fun rebuildEpisodeList() {
        val currentSeason = _season.value
        val count = _visibleEpisodeCount.value
        val progress = _seriesProgress.value
        val upNextSeason = progress.currentSeason
        val upNextEpisode = if (progress.isWatched(progress.currentSeason, progress.currentEpisode)) {
            progress.currentEpisode + 1
        } else {
            progress.currentEpisode
        }

        _episodesForSeason.value = (1..count).map { ep ->
            EpisodeUiItem(
                season = currentSeason,
                episode = ep,
                isWatched = progress.isWatched(currentSeason, ep),
                isUpNext = currentSeason == upNextSeason && ep == upNextEpisode,
                positionMs = seriesProgressStore.getEpisodePositionMs(movieId, currentSeason, ep),
                durationMs = seriesProgressStore.getEpisodeDurationMs(movieId, currentSeason, ep)
            )
        }
    }
}
