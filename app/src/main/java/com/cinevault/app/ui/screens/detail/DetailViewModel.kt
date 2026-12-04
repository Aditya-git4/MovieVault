package com.cinevault.app.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.data.local.SeriesProgressState
import com.cinevault.app.data.local.SeriesProgressStore
import com.cinevault.app.domain.model.AudioDubOption
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.SeasonInfo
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
    val title: String,
    val durationSeconds: Int,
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

    private val _isLoadingDetails = MutableStateFlow(true)
    val isLoadingDetails: StateFlow<Boolean> = _isLoadingDetails.asStateFlow()

    private val _selectedQuality = MutableStateFlow("1080p")
    val selectedQuality: StateFlow<String> = _selectedQuality.asStateFlow()

    private val _availableDubs = MutableStateFlow<List<AudioDubOption>>(emptyList())
    val availableDubs: StateFlow<List<AudioDubOption>> = _availableDubs.asStateFlow()

    private val _selectedDub = MutableStateFlow<AudioDubOption?>(null)
    val selectedDub: StateFlow<AudioDubOption?> = _selectedDub.asStateFlow()

    private val _isSeriesMode = MutableStateFlow(false)
    val isSeriesMode: StateFlow<Boolean> = _isSeriesMode.asStateFlow()

    private val _seasons = MutableStateFlow<List<SeasonInfo>>(emptyList())
    val seasons: StateFlow<List<SeasonInfo>> = _seasons.asStateFlow()

    private val _season = MutableStateFlow(1)
    val season: StateFlow<Int> = _season.asStateFlow()

    private val _episode = MutableStateFlow(1)
    val episode: StateFlow<Int> = _episode.asStateFlow()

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
                _season.value = savedProgress.currentSeason
                _episode.value = savedProgress.currentEpisode

                loadRealSubjectMetadata(loadedMovie)
            }
        }
    }

    private suspend fun loadRealSubjectMetadata(baseMovie: Movie) {
        _isLoadingDetails.value = true
        try {
            val detailResult = nativeResolverClient.getSubjectDetail(
                subjectId = movieId,
                fallbackTitle = baseMovie.title
            )
            detailResult.onSuccess { detail ->
                val enriched = baseMovie.copy(
                    title = detail.title.ifBlank { baseMovie.title },
                    year = if (detail.year > 0) detail.year else baseMovie.year,
                    posterUrl = detail.posterUrl.ifBlank { baseMovie.posterUrl },
                    overview = detail.overview.ifBlank { baseMovie.overview },
                    genre = detail.genre.ifBlank { baseMovie.genre },
                    durationMinutes = if (detail.durationMinutes > 0) detail.durationMinutes else baseMovie.durationMinutes,
                    rating = if (detail.rating > 0.0) detail.rating else baseMovie.rating
                )
                _movie.value = enriched
                movieRepository.cacheMovies(listOf(enriched))

                _availableDubs.value = detail.dubs
                if (_selectedDub.value == null) {
                    _selectedDub.value = detail.dubs.firstOrNull { it.subjectId == movieId }
                        ?: detail.dubs.firstOrNull()
                }

                // Real series vs movie classification strictly from MovieBox metadata (never falsely toggle a movie!)
                val hasRealSeasons = detail.seasons.isNotEmpty()
                val realIsSeries = detail.isSeries && hasRealSeasons
                _isSeriesMode.value = realIsSeries
                seriesProgressStore.markAsSeries(movieId, realIsSeries)

                if (realIsSeries) {
                    _seasons.value = detail.seasons
                    val validSeasonNumbers = detail.seasons.map { it.seasonNumber }
                    val saved = seriesProgressStore.getState(movieId)
                    _seriesProgress.value = saved
                    val activeSeason = if (saved.currentSeason in validSeasonNumbers) {
                        saved.currentSeason
                    } else {
                        validSeasonNumbers.first()
                    }
                    _season.value = activeSeason
                    val (upNextS, upNextE) = computeNextPlayableEpisode(saved, detail.seasons)
                    _episode.value = if (upNextS == activeSeason) upNextE else 1
                    rebuildEpisodeList()
                } else {
                    _seasons.value = emptyList()
                    _episodesForSeason.value = emptyList()
                }
            }.onFailure {
                // Fallback if metadata endpoint temporarily unavailable: keep movie default unless previously confirmed series
                val saved = seriesProgressStore.getState(movieId)
                _isSeriesMode.value = false
                if (_availableDubs.value.isEmpty()) {
                    val defaultDub = AudioDubOption(
                        subjectId = movieId,
                        language = "orig",
                        label = "Original Audio",
                        isOriginal = true
                    )
                    _availableDubs.value = listOf(defaultDub)
                    _selectedDub.value = defaultDub
                }
                if (saved.isSeries) {
                    _isSeriesMode.value = true
                    _seasons.value = listOf(SeasonInfo(seasonNumber = saved.currentSeason, episodeCount = 12))
                    rebuildEpisodeList()
                }
            }
        } finally {
            _isLoadingDetails.value = false
        }
    }

    fun refreshProgress() {
        if (movieId.isBlank()) return
        viewModelScope.launch {
            _lastPositionMs.value = libraryRepository.getLastPositionMs(movieId)
            val savedProgress = seriesProgressStore.getState(movieId)
            _seriesProgress.value = savedProgress
            if (_isSeriesMode.value && _seasons.value.isNotEmpty()) {
                val (upNextS, upNextE) = computeNextPlayableEpisode(savedProgress, _seasons.value)
                _season.value = upNextS
                _episode.value = upNextE
                rebuildEpisodeList()
            }
        }
    }

    fun selectQuality(quality: String) {
        _selectedQuality.value = quality
    }

    fun selectDub(dub: AudioDubOption) {
        _selectedDub.value = dub
    }

    fun selectSeason(seasonNumber: Int) {
        if (_seasons.value.none { it.seasonNumber == seasonNumber }) return
        _season.value = seasonNumber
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

    fun upNextTarget(): Pair<Int, Int> {
        return computeNextPlayableEpisode(_seriesProgress.value, _seasons.value)
    }

    fun nextEpisodeAfterCurrent(): Pair<Int, Int>? {
        val seasonsList = _seasons.value
        if (seasonsList.isEmpty()) return null
        val curS = _seriesProgress.value.currentSeason
        val curE = _seriesProgress.value.currentEpisode
        val currentSeasonInfo = seasonsList.firstOrNull { it.seasonNumber == curS }
        if (currentSeasonInfo != null && curE < currentSeasonInfo.episodeCount) {
            return curS to (curE + 1)
        }
        val nextSeasonInfo = seasonsList.firstOrNull { it.seasonNumber > curS }
        return nextSeasonInfo?.let { it.seasonNumber to 1 }
    }

    fun resolveAndPlay(onResolved: (String) -> Unit) {
        if (_isSeriesMode.value && _seasons.value.isNotEmpty()) {
            val (targetSeason, targetEpisode) = upNextTarget()
            resolveAndPlayEpisode(targetSeason, targetEpisode, onResolved)
            return
        }

        if (_isResolvingStream.value || movieId.isBlank()) return
        val quality = _selectedQuality.value
        val activeDub = _selectedDub.value
        val targetSubjectId = activeDub?.subjectId?.ifBlank { movieId } ?: movieId
        val movieMeta = _movie.value
        val title = movieMeta?.title.orEmpty()
        val expectedMin = movieMeta?.durationMinutes ?: 0

        viewModelScope.launch {
            _isResolvingStream.value = true
            val dubSuffix = activeDub?.takeIf { !it.isOriginal }?.let { " (${it.label})" }.orEmpty()
            _resolvingLabel.value = "Resolving $quality$dubSuffix..."
            try {
                var effectiveEpisode: String? = null
                val result = withContext(Dispatchers.IO) {
                    val direct = nativeResolverClient.resolve(
                        subjectId = targetSubjectId,
                        quality = quality,
                        episode = null,
                        expectedDurationMinutes = expectedMin
                    )
                    if (direct.isSuccess) {
                        direct
                    } else {
                        // Only fall back to 1x1 if this title actually failed as a movie
                        nativeResolverClient.resolve(
                            subjectId = targetSubjectId,
                            quality = quality,
                            episode = "1x1",
                            expectedDurationMinutes = expectedMin
                        ).let { tvAttempt ->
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
                        if (effectiveEpisode != null && !_isSeriesMode.value) {
                            _isSeriesMode.value = true
                            if (_seasons.value.isEmpty()) {
                                _seasons.value = listOf(SeasonInfo(seasonNumber = 1, episodeCount = 12))
                            }
                            _seriesProgress.value = seriesProgressStore.getState(movieId)
                            rebuildEpisodeList()
                        }
                        streamSessionHolder.setPendingStream(
                            streamInfo = streamInfo,
                            title = title,
                            quality = quality,
                            episode = effectiveEpisode,
                            activeSubjectId = targetSubjectId,
                            availableDubs = _availableDubs.value,
                            seasons = _seasons.value,
                            expectedDurationMinutes = expectedMin
                        )
                        onResolved(movieId)
                    }
                    .onFailure { error ->
                        _errorEvents.tryEmit(
                            "Unable to load stream: ${error.localizedMessage ?: error::class.simpleName}"
                        )
                    }
            } finally {
                _isResolvingStream.value = false
                _resolvingLabel.value = null
            }
        }
    }

    fun resolveAndPlayNextEpisode(onResolved: (String) -> Unit) {
        val next = nextEpisodeAfterCurrent()
        if (next == null) {
            _errorEvents.tryEmit("You've reached the latest available episode.")
            return
        }
        resolveAndPlayEpisode(
            seasonNum = next.first,
            episodeNum = next.second,
            onResolved = onResolved
        )
    }

    fun resolveAndPlayEpisode(
        seasonNum: Int,
        episodeNum: Int,
        onResolved: (String) -> Unit
    ) {
        if (_isResolvingStream.value || movieId.isBlank()) return
        val quality = _selectedQuality.value
        val activeDub = _selectedDub.value
        val targetSubjectId = activeDub?.subjectId?.ifBlank { movieId } ?: movieId
        val movieMeta = _movie.value
        val title = movieMeta?.title.orEmpty()
        val expectedMin = movieMeta?.durationMinutes ?: 0

        viewModelScope.launch {
            _isResolvingStream.value = true
            val dubSuffix = activeDub?.takeIf { !it.isOriginal }?.let { " • ${it.label}" }.orEmpty()
            _resolvingLabel.value = "Loading S${seasonNum} E${episodeNum}$dubSuffix..."
            try {
                val epCode = "${seasonNum}x${episodeNum}"
                val result = withContext(Dispatchers.IO) {
                    nativeResolverClient.resolve(
                        subjectId = targetSubjectId,
                        quality = quality,
                        episode = epCode,
                        expectedDurationMinutes = expectedMin
                    )
                }
                result
                    .onSuccess { streamInfo ->
                        seriesProgressStore.setCurrentEpisode(movieId, seasonNum, episodeNum)
                        _season.value = seasonNum
                        _episode.value = episodeNum
                        _seriesProgress.value = seriesProgressStore.getState(movieId)
                        rebuildEpisodeList()

                        streamSessionHolder.setPendingStream(
                            streamInfo = streamInfo,
                            title = title,
                            quality = quality,
                            episode = epCode,
                            activeSubjectId = targetSubjectId,
                            availableDubs = _availableDubs.value,
                            seasons = _seasons.value,
                            expectedDurationMinutes = expectedMin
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

    private fun computeNextPlayableEpisode(
        progress: SeriesProgressState,
        seasonsList: List<SeasonInfo>
    ): Pair<Int, Int> {
        if (seasonsList.isEmpty()) {
            return progress.currentSeason to progress.currentEpisode
        }
        val firstSeason = seasonsList.first()
        val curSeasonInfo = seasonsList.firstOrNull { it.seasonNumber == progress.currentSeason }
            ?: return firstSeason.seasonNumber to 1

        val curEp = progress.currentEpisode.coerceIn(1, curSeasonInfo.episodeCount)
        if (!progress.isWatched(curSeasonInfo.seasonNumber, curEp)) {
            return curSeasonInfo.seasonNumber to curEp
        }
        if (curEp < curSeasonInfo.episodeCount) {
            return curSeasonInfo.seasonNumber to (curEp + 1)
        }
        val nextSeason = seasonsList.firstOrNull { it.seasonNumber > curSeasonInfo.seasonNumber }
        return if (nextSeason != null) {
            nextSeason.seasonNumber to 1
        } else {
            curSeasonInfo.seasonNumber to curEp
        }
    }

    private fun rebuildEpisodeList() {
        val currentSeason = _season.value
        val seasonInfo = _seasons.value.firstOrNull { it.seasonNumber == currentSeason } ?: run {
            _episodesForSeason.value = emptyList()
            return
        }
        val progress = _seriesProgress.value
        val (upNextSeason, upNextEpisode) = computeNextPlayableEpisode(progress, _seasons.value)
        val detailsByEp = seasonInfo.episodes.associateBy { it.episodeNumber }

        _episodesForSeason.value = (1..seasonInfo.episodeCount).map { ep ->
            val meta = detailsByEp[ep]
            EpisodeUiItem(
                season = currentSeason,
                episode = ep,
                title = meta?.title.orEmpty(),
                durationSeconds = meta?.durationSeconds ?: 0,
                isWatched = progress.isWatched(currentSeason, ep),
                isUpNext = currentSeason == upNextSeason && ep == upNextEpisode,
                positionMs = seriesProgressStore.getEpisodePositionMs(movieId, currentSeason, ep),
                durationMs = seriesProgressStore.getEpisodeDurationMs(movieId, currentSeason, ep)
            )
        }
    }
}
