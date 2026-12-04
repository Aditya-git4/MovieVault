package com.cinevault.app.ui.screens.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.ExoPlayer
import com.cinevault.app.data.local.SeriesProgressStore
import com.cinevault.app.domain.model.AudioDubOption
import com.cinevault.app.domain.model.SeasonInfo
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.Subtitle
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import com.cinevault.app.player.AudioTrackOption
import com.cinevault.app.player.PlayerController
import com.cinevault.app.player.StreamSessionHolder
import com.cinevault.app.player.VideoQualityOption
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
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
    private val streamSessionHolder: StreamSessionHolder,
    private val seriesProgressStore: SeriesProgressStore
) : ViewModel() {

    private val movieId: String = savedStateHandle.get<String>("movieId").orEmpty()

    val fallbackQualities: List<String> = listOf("1080p", "720p", "480p")
    val availableSpeeds: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _activeQuality = MutableStateFlow("1080p")
    val activeQuality: StateFlow<String> = _activeQuality.asStateFlow()

    private val _activeEpisode = MutableStateFlow<String?>(null)
    val activeEpisode: StateFlow<String?> = _activeEpisode.asStateFlow()

    private val _activeSubjectId = MutableStateFlow(movieId)
    val activeSubjectId: StateFlow<String> = _activeSubjectId.asStateFlow()

    private val _availableDubs = MutableStateFlow<List<AudioDubOption>>(emptyList())
    val availableDubs: StateFlow<List<AudioDubOption>> = _availableDubs.asStateFlow()

    private val _seasons = MutableStateFlow<List<SeasonInfo>>(emptyList())
    val seasons: StateFlow<List<SeasonInfo>> = _seasons.asStateFlow()

    private val _availableStreamQualities = MutableStateFlow<List<String>>(fallbackQualities)
    val availableStreamQualities: StateFlow<List<String>> = _availableStreamQualities.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _showUpNextCard = MutableStateFlow(false)
    val showUpNextCard: StateFlow<Boolean> = _showUpNextCard.asStateFlow()

    private val _resolveError = MutableStateFlow<String?>(null)
    private val _isResolving = MutableStateFlow(false)

    private var expectedDurationMinutes: Int = 0
    private var consecutiveRefreshFailures = 0
    private var lastHealthyTimestampMs = System.currentTimeMillis()
    private var isRefreshingStream = false
    private var lastWorkingDashFallback: StreamInfo? = null
    private var isUpgradingPreview = false

    val isPlaying: StateFlow<Boolean> = playerController.isPlaying
    val playbackSpeed: StateFlow<Float> = playerController.playbackSpeed
    val availableSubtitles: StateFlow<List<Subtitle>> = playerController.availableSubtitles
    val selectedSubtitleIndex: StateFlow<Int> = playerController.selectedSubtitleIndex
    val availableAudioTracks: StateFlow<List<AudioTrackOption>> = playerController.availableAudioTracks
    val availableVideoQualities: StateFlow<List<VideoQualityOption>> = playerController.availableVideoQualities
    val activeResolutionLabel: StateFlow<String> = playerController.activeResolutionLabel
    val streamType: StateFlow<String> = playerController.streamType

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

    init {
        viewModelScope.launch {
            playerController.streamNeedsRefresh.collect { resumePosMs ->
                handleAutomaticStreamRefresh(resumePosMs)
            }
        }

        viewModelScope.launch {
            playerController.previewCapDetected.collect { previewStream ->
                handleRuntimePreviewUpgrade(previewStream)
            }
        }

        viewModelScope.launch {
            playerController.playbackEnded.collect {
                val parsed = SeriesProgressStore.parseEpisodeCode(_activeEpisode.value)
                if (parsed != null) {
                    seriesProgressStore.markEpisodeWatched(movieId, parsed.first, parsed.second)
                    if (nextEpisodePair() != null) {
                        _showUpNextCard.value = true
                    }
                }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                if (playerController.isPlaying.value) {
                    if (System.currentTimeMillis() - lastHealthyTimestampMs > 45_000L) {
                        consecutiveRefreshFailures = 0
                    }
                    val expiryMs = playerController.streamExpiryEpochMs.value
                    val now = System.currentTimeMillis()
                    if (expiryMs > now && (expiryMs - now) <= 35_000L && !isRefreshingStream) {
                        handleAutomaticStreamRefresh(playerController.currentPositionMs())
                    }
                }
            }
        }
    }

    fun getPlayer(): ExoPlayer = playerController.getOrCreatePlayer()

    fun currentPositionMs(): Long = playerController.currentPositionMs()
    fun bufferedPositionMs(): Long = playerController.bufferedPositionMs()
    fun durationMs(): Long = playerController.durationMs()

    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekBy(deltaMs: Long) = playerController.seekBy(deltaMs)
    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)
    fun setPlaybackSpeed(speed: Float) = playerController.setPlaybackSpeed(speed)
    fun selectSubtitle(index: Int) = playerController.selectSubtitle(index)
    fun selectAudioTrack(option: AudioTrackOption) = playerController.selectAudioTrack(option)

    fun activeDubLabel(): String? {
        val activeId = _activeSubjectId.value
        return _availableDubs.value.firstOrNull { it.subjectId == activeId }?.label
    }

    fun currentSeasonEpisode(): Pair<Int, Int>? =
        SeriesProgressStore.parseEpisodeCode(_activeEpisode.value)

    fun nextEpisodePair(): Pair<Int, Int>? {
        val (s, e) = currentSeasonEpisode() ?: return null
        val seasonsList = _seasons.value
        if (seasonsList.isEmpty()) {
            return s to (e + 1)
        }
        val currentSeason = seasonsList.firstOrNull { it.seasonNumber == s }
        if (currentSeason != null && e < currentSeason.episodeCount) {
            return s to (e + 1)
        }
        val nextSeason = seasonsList.firstOrNull { it.seasonNumber > s }
        return nextSeason?.let { it.seasonNumber to 1 }
    }

    fun nextEpisodeLabel(): String? {
        val (s, e) = nextEpisodePair() ?: return null
        return "S$s E$e"
    }

    fun dismissUpNextCard() {
        _showUpNextCard.value = false
    }

    fun startPlayback() {
        viewModelScope.launch {
            _resolveError.value = null
            _showUpNextCard.value = false
            val movieMeta = if (movieId.isNotBlank()) movieRepository.getMovieById(movieId) else null
            expectedDurationMinutes = movieMeta?.durationMinutes ?: 0

            val pending = streamSessionHolder.consumePendingSession()
            if (pending != null) {
                _title.value = pending.title.ifBlank { movieMeta?.title ?: "Now Playing" }
                _activeQuality.value = pending.quality
                _activeEpisode.value = pending.episode
                _activeSubjectId.value = pending.activeSubjectId.ifBlank { movieId }
                _availableDubs.value = pending.availableDubs
                _seasons.value = pending.seasons
                if (pending.expectedDurationMinutes > 0) {
                    expectedDurationMinutes = pending.expectedDurationMinutes
                }
                val resumeMs = computeSavedResumeMs(pending.episode)
                lastHealthyTimestampMs = System.currentTimeMillis()
                playerController.play(
                    streamInfo = pending.streamInfo,
                    startPositionMs = resumeMs,
                    preferredQuality = pending.quality
                )
                refreshAvailableStreamQualities()
                if (_availableDubs.value.size <= 1 || (pending.episode != null && _seasons.value.isEmpty())) {
                    fetchPlayerMetadataInBackground(_title.value)
                }
                return@launch
            }

            _title.value = movieMeta?.title ?: "Now Playing"
            _activeSubjectId.value = movieId
            val seriesState = seriesProgressStore.getState(movieId)
            if (seriesState.isSeries && _activeEpisode.value == null) {
                _activeEpisode.value = seriesState.currentEpisodeCode
            }
            fetchPlayerMetadataInBackground(_title.value)
            val resumeMs = computeSavedResumeMs(_activeEpisode.value)
            resolveAndStart(
                subjectId = _activeSubjectId.value,
                quality = _activeQuality.value,
                episode = _activeEpisode.value,
                resumePositionMs = resumeMs
            )
        }
    }

    private fun fetchPlayerMetadataInBackground(fallbackTitle: String) {
        if (movieId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            nativeResolverClient.getSubjectDetail(movieId, fallbackTitle).onSuccess { detail ->
                if (_availableDubs.value.size <= 1 && detail.dubs.isNotEmpty()) {
                    _availableDubs.value = detail.dubs
                }
                if (_seasons.value.isEmpty() && detail.seasons.isNotEmpty()) {
                    _seasons.value = detail.seasons
                }
                if (expectedDurationMinutes == 0 && detail.durationMinutes > 0) {
                    expectedDurationMinutes = detail.durationMinutes
                }
            }
        }
    }

    /**
     * Switches to a different MovieBox localized dub (e.g. Hindi, Tamil, Telugu, Original Audio)
     * seamlessly at the exact current timestamp without leaving fullscreen playback.
     */
    fun switchAudioDub(dub: AudioDubOption) {
        if (dub.subjectId.isBlank() || dub.subjectId == _activeSubjectId.value) return
        val resumePos = playerController.currentPositionMs()
        val currentSubIdx = playerController.selectedSubtitleIndex.value
        val quality = _activeQuality.value
        val episode = _activeEpisode.value

        viewModelScope.launch {
            _resolveError.value = null
            _isResolving.value = true
            _statusBanner.value = "Switching audio to ${dub.label}..."
            try {
                val result = withContext(Dispatchers.IO) {
                    nativeResolverClient.resolve(
                        subjectId = dub.subjectId,
                        quality = quality,
                        episode = episode,
                        expectedDurationMinutes = expectedDurationMinutes
                    )
                }
                result
                    .onSuccess { streamInfo ->
                        _activeSubjectId.value = dub.subjectId
                        lastWorkingDashFallback = null
                        playerController.clearError()
                        lastHealthyTimestampMs = System.currentTimeMillis()
                        consecutiveRefreshFailures = 0
                        playerController.play(
                            streamInfo = streamInfo,
                            startPositionMs = resumePos,
                            subtitleIndex = currentSubIdx,
                            preferredQuality = quality
                        )
                        refreshAvailableStreamQualities()
                    }
                    .onFailure { error ->
                        _statusBanner.value = "${dub.label} audio unavailable"
                        delay(1_800)
                        if (errorMessage.value == null && playerController.durationMs() <= 0L) {
                            _resolveError.value =
                                "Unable to load ${dub.label} dub: ${error.localizedMessage ?: error::class.simpleName}"
                        }
                    }
            } finally {
                _isResolving.value = false
                _statusBanner.value = null
            }
        }
    }

    fun selectVideoTrack(option: VideoQualityOption?) {
        if (option == null) {
            _activeQuality.value = "1080p"
            playerController.selectVideoQualityTrack(null)
        } else {
            _activeQuality.value = "${option.height}p"
            playerController.selectVideoQualityTrack(option)
        }
    }

    fun switchQualityFallback(quality: String) {
        if (quality == _activeQuality.value && errorMessage.value == null) return
        val resumePos = playerController.currentPositionMs()
        val currentSubIdx = playerController.selectedSubtitleIndex.value
        _activeQuality.value = quality
        viewModelScope.launch {
            _statusBanner.value = "Switching to $quality..."
            try {
                resolveAndStart(
                    subjectId = _activeSubjectId.value.ifBlank { movieId },
                    quality = quality,
                    episode = _activeEpisode.value,
                    resumePositionMs = resumePos,
                    subtitleIndex = currentSubIdx
                )
            } finally {
                if (_statusBanner.value == "Switching to $quality...") {
                    _statusBanner.value = null
                }
            }
        }
    }

    fun playNextEpisode() {
        val current = currentSeasonEpisode()
        if (current != null) {
            seriesProgressStore.markEpisodeWatched(movieId, current.first, current.second)
        }
        val next = nextEpisodePair() ?: return
        playSpecificEpisode(
            season = next.first,
            episode = next.second,
            allowSeasonRollover = _seasons.value.isEmpty()
        )
    }

    fun playSpecificEpisode(
        season: Int,
        episode: Int,
        allowSeasonRollover: Boolean = false
    ) {
        if (movieId.isBlank()) return
        val targetSubjectId = _activeSubjectId.value.ifBlank { movieId }
        _showUpNextCard.value = false
        viewModelScope.launch {
            persistCurrentProgress()

            _resolveError.value = null
            _isResolving.value = true
            _statusBanner.value = "Loading S${season} E${episode}..."
            try {
                var targetSeason = season
                var targetEpisode = episode
                val quality = _activeQuality.value
                val result = withContext(Dispatchers.IO) {
                    val primary = nativeResolverClient.resolve(
                        subjectId = targetSubjectId,
                        quality = quality,
                        episode = "${season}x${episode}",
                        expectedDurationMinutes = expectedDurationMinutes
                    )
                    if (primary.isSuccess || !allowSeasonRollover) {
                        primary
                    } else {
                        val nextSeason = season + 1
                        nativeResolverClient.resolve(
                            subjectId = targetSubjectId,
                            quality = quality,
                            episode = "${nextSeason}x1",
                            expectedDurationMinutes = expectedDurationMinutes
                        ).let { rollover ->
                            if (rollover.isSuccess) {
                                targetSeason = nextSeason
                                targetEpisode = 1
                                rollover
                            } else {
                                primary
                            }
                        }
                    }
                }
                result
                    .onSuccess { streamInfo ->
                        val epCode = "${targetSeason}x${targetEpisode}"
                        _activeEpisode.value = epCode
                        lastWorkingDashFallback = null
                        seriesProgressStore.setCurrentEpisode(movieId, targetSeason, targetEpisode)
                        val savedPos = seriesProgressStore.getEpisodePositionMs(movieId, targetSeason, targetEpisode)
                            .takeIf { it > 5_000L } ?: 0L
                        lastHealthyTimestampMs = System.currentTimeMillis()
                        consecutiveRefreshFailures = 0
                        playerController.play(
                            streamInfo = streamInfo,
                            startPositionMs = savedPos,
                            preferredQuality = quality
                        )
                        refreshAvailableStreamQualities()
                    }
                    .onFailure { error ->
                        _resolveError.value =
                            "Episode S${season} E${episode} unavailable: ${error.localizedMessage ?: error::class.simpleName}"
                    }
            } finally {
                _isResolving.value = false
                _statusBanner.value = null
            }
        }
    }

    fun retryPlayback() {
        consecutiveRefreshFailures = 0
        val resumePos = playerController.currentPositionMs()
        viewModelScope.launch {
            resolveAndStart(
                subjectId = _activeSubjectId.value.ifBlank { movieId },
                quality = _activeQuality.value,
                episode = _activeEpisode.value,
                resumePositionMs = resumePos
            )
        }
    }

    private suspend fun handleRuntimePreviewUpgrade(previewStream: StreamInfo) {
        if (isUpgradingPreview || movieId.isBlank()) return
        // Preserve the working DASH stream as guaranteed fallback before attempting any upgrade
        lastWorkingDashFallback = previewStream
        isUpgradingPreview = true
        try {
            val targetSubjectId = _activeSubjectId.value.ifBlank { movieId }
            val quality = _activeQuality.value
            val episode = _activeEpisode.value
            val upgraded = withContext(Dispatchers.IO) {
                nativeResolverClient.upgradePreviewStream(
                    currentStream = previewStream,
                    subjectId = targetSubjectId,
                    quality = quality,
                    episode = episode,
                    expectedDurationMinutes = expectedDurationMinutes
                )
            }
            if (upgraded != null && _activeSubjectId.value == targetSubjectId && _activeEpisode.value == episode) {
                val resumePos = playerController.currentPositionMs()
                val currentSubIdx = playerController.selectedSubtitleIndex.value
                _statusBanner.value = "Loaded full-length HD stream"
                lastHealthyTimestampMs = System.currentTimeMillis()
                consecutiveRefreshFailures = 0
                playerController.play(
                    streamInfo = upgraded,
                    startPositionMs = resumePos,
                    subtitleIndex = currentSubIdx,
                    preferredQuality = quality
                )
                refreshAvailableStreamQualities()
                delay(2_200)
                if (_statusBanner.value == "Loaded full-length HD stream") {
                    _statusBanner.value = null
                }
            }
        } finally {
            isUpgradingPreview = false
        }
    }

    private suspend fun handleAutomaticStreamRefresh(resumePosMs: Long) {
        if (isRefreshingStream || movieId.isBlank()) return
        if (consecutiveRefreshFailures >= 3) {
            playerController.reportUnrecoverableError("Stream expired and automatic refresh failed. Tap Retry.")
            return
        }

        isRefreshingStream = true
        consecutiveRefreshFailures += 1
        _statusBanner.value = "Refreshing stream..."
        try {
            val targetSubjectId = _activeSubjectId.value.ifBlank { movieId }
            val quality = _activeQuality.value
            val episode = _activeEpisode.value
            val currentSubIdx = playerController.selectedSubtitleIndex.value
            val activeStream = playerController.activeStreamInfo()
            val failedOnUpgradedNonDash = activeStream != null &&
                !activeStream.streamType.equals("dash", ignoreCase = true)

            // Safety net: if an upgraded MP4/HLS stream ever fails, immediately fall back to the proven DASH stream!
            val result = withContext(Dispatchers.IO) {
                if (failedOnUpgradedNonDash) {
                    val savedDash = lastWorkingDashFallback
                    if (savedDash != null) {
                        Result.success(savedDash)
                    } else {
                        nativeResolverClient.resolveDashOnly(
                            subjectId = targetSubjectId,
                            quality = quality,
                            episode = episode
                        )
                    }
                } else {
                    nativeResolverClient.resolve(
                        subjectId = targetSubjectId,
                        quality = quality,
                        episode = episode,
                        expectedDurationMinutes = expectedDurationMinutes
                    )
                }
            }
            result
                .onSuccess { freshStream ->
                    playerController.clearError()
                    lastHealthyTimestampMs = System.currentTimeMillis()
                    playerController.play(
                        streamInfo = freshStream,
                        startPositionMs = resumePosMs,
                        subtitleIndex = currentSubIdx,
                        preferredQuality = quality
                    )
                }
                .onFailure { error ->
                    if (consecutiveRefreshFailures >= 3) {
                        playerController.reportUnrecoverableError(
                            "Stream refresh failed: ${error.localizedMessage ?: error::class.simpleName}"
                        )
                    }
                }
        } finally {
            isRefreshingStream = false
            _statusBanner.value = null
        }
    }

    private suspend fun resolveAndStart(
        subjectId: String,
        quality: String,
        episode: String?,
        resumePositionMs: Long,
        subtitleIndex: Int = -1
    ) {
        if (subjectId.isBlank()) {
            _resolveError.value = "Missing movie ID"
            return
        }

        _resolveError.value = null
        _isResolving.value = true
        try {
            val result = withContext(Dispatchers.IO) {
                val direct = nativeResolverClient.resolve(
                    subjectId = subjectId,
                    quality = quality,
                    episode = episode,
                    expectedDurationMinutes = expectedDurationMinutes
                )
                if (direct.isSuccess || episode != null) {
                    direct
                } else {
                    nativeResolverClient.resolve(
                        subjectId = subjectId,
                        quality = quality,
                        episode = "1x1",
                        expectedDurationMinutes = expectedDurationMinutes
                    ).let { tvAttempt ->
                        if (tvAttempt.isSuccess) {
                            _activeEpisode.value = "1x1"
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
                    playerController.clearError()
                    lastHealthyTimestampMs = System.currentTimeMillis()
                    consecutiveRefreshFailures = 0
                    playerController.play(
                        streamInfo = streamInfo,
                        startPositionMs = resumePositionMs,
                        subtitleIndex = subtitleIndex,
                        preferredQuality = quality
                    )
                    refreshAvailableStreamQualities()
                }
                .onFailure { error ->
                    _resolveError.value =
                        "Native resolver error: ${error.localizedMessage ?: error::class.simpleName}"
                }
        } finally {
            _isResolving.value = false
        }
    }

    private fun refreshAvailableStreamQualities() {
        val sid = _activeSubjectId.value.ifBlank { movieId }
        val discovered = nativeResolverClient.getAvailableQualities(sid, _activeEpisode.value)
        _availableStreamQualities.value = if (discovered.size >= 2) {
            discovered
        } else if (discovered.size == 1) {
            (discovered + fallbackQualities).distinct()
        } else {
            fallbackQualities
        }
    }

    private suspend fun computeSavedResumeMs(episodeCode: String?): Long {
        if (movieId.isBlank()) return 0L
        val parsed = SeriesProgressStore.parseEpisodeCode(episodeCode)
        return if (parsed != null) {
            val pos = seriesProgressStore.getEpisodePositionMs(movieId, parsed.first, parsed.second)
            val dur = seriesProgressStore.getEpisodeDurationMs(movieId, parsed.first, parsed.second)
            if (pos > 5_000L && (dur <= 0L || pos < (dur * 0.94).toLong())) pos else 0L
        } else {
            libraryRepository.getLastPositionMs(movieId).takeIf { it > 5_000L } ?: 0L
        }
    }

    private suspend fun persistCurrentProgress() {
        val position = playerController.currentPositionMs()
        val duration = playerController.durationMs()
        if (movieId.isBlank() || position <= 0L) return

        val parsed = SeriesProgressStore.parseEpisodeCode(_activeEpisode.value)
        if (parsed != null) {
            seriesProgressStore.saveEpisodeProgress(
                movieId = movieId,
                season = parsed.first,
                episode = parsed.second,
                positionMs = position,
                durationMs = duration
            )
        }
        val movie = movieRepository.getMovieById(movieId)
        val displayTitle = buildString {
            append(_title.value.ifBlank { movie?.title ?: "Movie $movieId" })
            parsed?.let { append(" • S${it.first} E${it.second}") }
        }
        libraryRepository.recordWatchHistory(
            movieId = movieId,
            title = displayTitle,
            positionMs = position,
            durationMs = duration
        )
    }

    fun saveProgressAndRelease() {
        val position = playerController.currentPositionMs()
        val duration = playerController.durationMs()
        val epCode = _activeEpisode.value
        val currentTitle = _title.value
        playerController.release()

        if (movieId.isBlank() || position <= 0L) return
        viewModelScope.launch {
            val parsed = SeriesProgressStore.parseEpisodeCode(epCode)
            if (parsed != null) {
                seriesProgressStore.saveEpisodeProgress(
                    movieId = movieId,
                    season = parsed.first,
                    episode = parsed.second,
                    positionMs = position,
                    durationMs = duration
                )
            }
            val movie = movieRepository.getMovieById(movieId)
            val displayTitle = buildString {
                append(currentTitle.ifBlank { movie?.title ?: "Movie $movieId" })
                parsed?.let { append(" • S${it.first} E${it.second}") }
            }
            libraryRepository.recordWatchHistory(
                movieId = movieId,
                title = displayTitle,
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
