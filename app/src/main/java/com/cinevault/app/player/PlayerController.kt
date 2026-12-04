package com.cinevault.app.player

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.Subtitle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Locale
import javax.inject.Inject

data class AudioTrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val languageCode: String,
    val channelsLabel: String,
    val isSelected: Boolean
)

data class VideoQualityOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val height: Int,
    val bitrate: Int,
    val label: String,
    val isSelected: Boolean
)

@OptIn(UnstableApi::class)
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var activeStreamInfo: StreamInfo? = null
    private var lastTracks: Tracks = Tracks.EMPTY
    private var desiredTargetHeight: Int = 1080
    private var hasAutoLockedInitialHd: Boolean = false
    private var lastPreviewCheckedUrl: String? = null

    @Volatile
    private var lastKnownPositionMs: Long = 0L

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _availableSubtitles = MutableStateFlow<List<Subtitle>>(emptyList())
    val availableSubtitles: StateFlow<List<Subtitle>> = _availableSubtitles.asStateFlow()

    private val _selectedSubtitleIndex = MutableStateFlow(-1)
    val selectedSubtitleIndex: StateFlow<Int> = _selectedSubtitleIndex.asStateFlow()

    private val _availableAudioTracks = MutableStateFlow<List<AudioTrackOption>>(emptyList())
    val availableAudioTracks: StateFlow<List<AudioTrackOption>> = _availableAudioTracks.asStateFlow()

    private val _availableVideoQualities = MutableStateFlow<List<VideoQualityOption>>(emptyList())
    val availableVideoQualities: StateFlow<List<VideoQualityOption>> = _availableVideoQualities.asStateFlow()

    private val _activeResolutionLabel = MutableStateFlow("")
    val activeResolutionLabel: StateFlow<String> = _activeResolutionLabel.asStateFlow()

    private val _streamType = MutableStateFlow("")
    val streamType: StateFlow<String> = _streamType.asStateFlow()

    private val _streamExpiryEpochMs = MutableStateFlow(0L)
    val streamExpiryEpochMs: StateFlow<Long> = _streamExpiryEpochMs.asStateFlow()

    // Emits exact position (ms) when a stream expires/drops (e.g. 15-min signed cookie TTL) so ViewModel refreshes seamlessly.
    private val _streamNeedsRefresh = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val streamNeedsRefresh: SharedFlow<Long> = _streamNeedsRefresh.asSharedFlow()

    // Emits once per DASH stream URL if ExoPlayer itself reports a ~14:59 / 15:00 preview duration.
    private val _previewCapDetected = MutableSharedFlow<StreamInfo>(extraBufferCapacity = 1)
    val previewCapDetected: SharedFlow<StreamInfo> = _previewCapDetected.asSharedFlow()

    // Emits when playback reaches the end of the video/episode.
    private val _playbackEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playbackEnded: SharedFlow<Unit> = _playbackEnded.asSharedFlow()

    fun activeStreamInfo(): StreamInfo? = activeStreamInfo

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            updateLastKnownPosition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _isBuffering.value = playbackState == Player.STATE_BUFFERING
            updateLastKnownPosition()
            if (playbackState == Player.STATE_READY) {
                val durMs = exoPlayer?.duration ?: 0L
                val stream = activeStreamInfo
                if (durMs in 885_000L..915_000L &&
                    stream != null &&
                    stream.streamType.equals("dash", ignoreCase = true) &&
                    lastPreviewCheckedUrl != stream.streamUrl
                ) {
                    lastPreviewCheckedUrl = stream.streamUrl
                    _previewCapDetected.tryEmit(stream)
                }
            }
            if (playbackState == Player.STATE_ENDED) {
                _playbackEnded.tryEmit(Unit)
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height > 0 || videoSize.width > 0) {
                _activeResolutionLabel.value = formatResolutionBadge(videoSize.width, videoSize.height)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            lastTracks = tracks
            parseAudioTracks(tracks)
            parseVideoTracks(tracks)
            if (!hasAutoLockedInitialHd && _availableVideoQualities.value.isNotEmpty()) {
                hasAutoLockedInitialHd = true
                applyPreferredHdTrack(desiredTargetHeight)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _isBuffering.value = false
            updateLastKnownPosition()

            // Detect signed cookie / URL expiry (typically ~15 min TTL returning HTTP 401/403/410)
            // or transient mid-stream IO drop and trigger seamless auto-refresh at exact timestamp.
            if (isRecoverableStreamExpiryOrIoError(error)) {
                Log.w(
                    TAG,
                    "Recoverable stream error (${error.errorCodeName}) at ${lastKnownPositionMs}ms; requesting seamless stream refresh",
                    error
                )
                _streamNeedsRefresh.tryEmit(lastKnownPositionMs)
                return
            }

            val causeMessage = error.cause?.localizedMessage
            val details = if (!causeMessage.isNullOrBlank()) {
                "${error.errorCodeName}: ${error.message} ($causeMessage)"
            } else {
                "${error.errorCodeName}: ${error.message ?: error.localizedMessage ?: "Playback error"}"
            }
            Log.e(TAG, "Player error: $details", error)
            _errorMessage.value = details
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        return exoPlayer ?: run {
            val selector = DefaultTrackSelector(context).apply {
                setParameters(
                    buildUponParameters()
                        // Force highest crisp HD bitrate instead of starting on blurry 360p/480p
                        .setForceHighestSupportedBitrate(true)
                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setExceedRendererCapabilitiesIfNecessary(false)
                )
            }
            trackSelector = selector

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 30_000,
                    /* maxBufferMs = */ 120_000,
                    /* bufferForPlaybackMs = */ 1_200,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_500
                )
                .build()

            ExoPlayer.Builder(context)
                .setTrackSelector(selector)
                .setLoadControl(loadControl)
                .build()
                .apply {
                    // Keep network & CPU awake during long movie playback (prevents 15-min sleep drops)
                    setWakeMode(C.WAKE_MODE_NETWORK)
                    addListener(playerListener)
                    playWhenReady = true
                    exoPlayer = this
                }
        }
    }

    fun play(
        streamInfo: StreamInfo,
        startPositionMs: Long = 0L,
        subtitleIndex: Int = -1,
        preferredQuality: String = "1080p"
    ) {
        _errorMessage.value = null
        activeStreamInfo = streamInfo
        hasAutoLockedInitialHd = false
        desiredTargetHeight = parseQualityHeight(preferredQuality)
        _availableSubtitles.value = streamInfo.subtitles
        _streamType.value = streamInfo.streamType.uppercase()
        _streamExpiryEpochMs.value = parseStreamExpiryEpochMs(streamInfo)
        if (startPositionMs > 0L) {
            lastKnownPositionMs = startPositionMs
        }

        val validSubIndex = if (subtitleIndex in streamInfo.subtitles.indices) subtitleIndex else -1
        _selectedSubtitleIndex.value = validSubIndex

        val player = getOrCreatePlayer()
        applyTrackSelectorBaseline(desiredTargetHeight)

        val headers = buildMap {
            putAll(streamInfo.headers)
            if (streamInfo.cookies.isNotBlank()) {
                put("Cookie", streamInfo.cookies)
            }
        }

        val userAgent = streamInfo.headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(30_000)
            .setReadTimeoutMs(30_000)

        val errorPolicy = DefaultLoadErrorHandlingPolicy(6)

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(streamInfo.streamUrl)

        when (streamInfo.streamType.lowercase()) {
            "dash" -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            "hls" -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = mediaItemBuilder.build()

        val baseMediaSource: MediaSource = when (streamInfo.streamType.lowercase()) {
            "hls" -> HlsMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
            "dash" -> DashMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
        }

        val finalMediaSource: MediaSource = if (validSubIndex >= 0) {
            val subtitle = streamInfo.subtitles[validSubIndex]
            val subMimeType = detectSubtitleMimeType(subtitle.url)
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                .setMimeType(subMimeType)
                .setLanguage(subtitle.lang)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            val subtitleSource = SingleSampleMediaSource.Factory(dataSourceFactory)
                .setTreatLoadErrorsAsEndOfStream(true)
                .createMediaSource(subConfig, C.TIME_UNSET)
            MergingMediaSource(baseMediaSource, subtitleSource)
        } else {
            baseMediaSource
        }

        Log.d(TAG, "Playing URL: ${streamInfo.streamUrl} (startPos=${startPositionMs}ms, target=${desiredTargetHeight}p)")

        player.setMediaSource(finalMediaSource)
        if (startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.setPlaybackSpeed(_playbackSpeed.value)
        player.prepare()
        player.play()
    }

    fun selectVideoQualityTrack(option: VideoQualityOption?) {
        val selector = trackSelector ?: return
        if (option == null) {
            // Auto Best HD
            desiredTargetHeight = 1080
            selector.setParameters(
                selector.buildUponParameters()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setForceHighestSupportedBitrate(true)
                    .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    .setMinVideoSize(0, 0)
            )
            return
        }

        val group = lastTracks.groups.getOrNull(option.groupIndex) ?: return
        desiredTargetHeight = option.height
        selector.setParameters(
            selector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .setForceHighestSupportedBitrate(false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        )
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val selector = trackSelector ?: return
        val group = lastTracks.groups.getOrNull(option.groupIndex) ?: return
        selector.setParameters(
            selector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        )
    }

    fun selectSubtitle(index: Int) {
        val stream = activeStreamInfo ?: return
        val resumePos = currentPositionMs()
        play(
            streamInfo = stream,
            startPositionMs = resumePos,
            subtitleIndex = index,
            preferredQuality = "${desiredTargetHeight}p"
        )
    }

    fun reportUnrecoverableError(message: String) {
        _isBuffering.value = false
        _errorMessage.value = message
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val player = exoPlayer ?: return
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (player.currentPosition + deltaMs).coerceIn(0L, dur)
        lastKnownPositionMs = target
        player.seekTo(target)
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, dur)
        lastKnownPositionMs = clamped
        player.seekTo(clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        exoPlayer?.setPlaybackSpeed(clamped)
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun currentPositionMs(): Long {
        val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
        if (pos > 0L) {
            lastKnownPositionMs = pos
        }
        return if (pos > 0L) pos else lastKnownPositionMs
    }

    fun bufferedPositionMs(): Long = exoPlayer?.bufferedPosition?.coerceAtLeast(0L) ?: 0L

    fun durationMs(): Long = exoPlayer?.duration?.coerceAtLeast(0L) ?: 0L

    fun release() {
        exoPlayer?.let { player ->
            player.removeListener(playerListener)
            player.release()
        }
        exoPlayer = null
        trackSelector = null
        activeStreamInfo = null
        lastTracks = Tracks.EMPTY
        lastKnownPositionMs = 0L
        hasAutoLockedInitialHd = false
        lastPreviewCheckedUrl = null
        _isPlaying.value = false
        _isBuffering.value = false
        _errorMessage.value = null
        _playbackSpeed.value = 1.0f
        _availableSubtitles.value = emptyList()
        _selectedSubtitleIndex.value = -1
        _availableAudioTracks.value = emptyList()
        _availableVideoQualities.value = emptyList()
        _activeResolutionLabel.value = ""
        _streamType.value = ""
        _streamExpiryEpochMs.value = 0L
    }

    private fun updateLastKnownPosition() {
        val pos = exoPlayer?.currentPosition ?: 0L
        if (pos > 0L) {
            lastKnownPositionMs = pos
        }
    }

    private fun applyTrackSelectorBaseline(targetHeight: Int) {
        val selector = trackSelector ?: return
        val builder = selector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (targetHeight >= 1080) {
            builder
                .setForceHighestSupportedBitrate(true)
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
        } else {
            builder
                .setForceHighestSupportedBitrate(true)
                .setMaxVideoSize(Int.MAX_VALUE, targetHeight)
        }
        selector.setParameters(builder)
    }

    private fun applyPreferredHdTrack(targetHeight: Int) {
        val options = _availableVideoQualities.value
        if (options.isEmpty()) return
        val exactOrBest = options.firstOrNull { it.height == targetHeight }
            ?: options.firstOrNull { it.height <= targetHeight }
            ?: options.first()
        selectVideoQualityTrack(exactOrBest)
    }

    private fun parseVideoTracks(tracks: Tracks) {
        val bestByTier = linkedMapOf<Int, VideoQualityOption>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type != C.TRACK_TYPE_VIDEO) return@forEachIndexed
            for (trackIdx in 0 until group.length) {
                if (!group.isTrackSupported(trackIdx)) continue
                val format = group.getTrackFormat(trackIdx)
                val height = format.height
                val width = format.width
                if (height <= 0 && width <= 0) continue
                val tier = normalizeResolutionTier(width, height)
                val bitrate = format.bitrate.coerceAtLeast(0)
                val selected = group.isTrackSelected(trackIdx)
                val existing = bestByTier[tier]
                if (existing == null || selected || (!existing.isSelected && bitrate > existing.bitrate)) {
                    bestByTier[tier] = VideoQualityOption(
                        id = "${groupIdx}_$trackIdx",
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                        height = tier,
                        bitrate = bitrate,
                        label = formatResolutionBadge(width, height),
                        isSelected = selected
                    )
                }
            }
        }

        val sorted = bestByTier.values.sortedByDescending { it.height }
        _availableVideoQualities.value = sorted
        sorted.firstOrNull { it.isSelected }?.let { active ->
            _activeResolutionLabel.value = active.label
        }
    }

    private fun parseAudioTracks(tracks: Tracks) {
        val options = mutableListOf<AudioTrackOption>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (trackIdx in 0 until group.length) {
                if (!group.isTrackSupported(trackIdx)) continue
                val format = group.getTrackFormat(trackIdx)
                val langCode = format.language.orEmpty()
                val readableLang = resolveReadableLanguage(langCode, format.label)
                val channels = when (format.channelCount) {
                    6 -> "5.1"
                    8 -> "7.1"
                    2 -> "Stereo"
                    1 -> "Mono"
                    else -> ""
                }
                val displayLabel = if (channels.isNotEmpty()) "$readableLang • $channels" else readableLang
                options.add(
                    AudioTrackOption(
                        id = "${groupIdx}_$trackIdx",
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                        label = displayLabel,
                        languageCode = langCode,
                        channelsLabel = channels,
                        isSelected = group.isTrackSelected(trackIdx)
                    )
                )
            }
        }
        _availableAudioTracks.value = options
    }

    private fun resolveReadableLanguage(code: String, rawLabel: String?): String {
        val trimmedCode = code.trim()
        if (trimmedCode.isNotEmpty() && !trimmedCode.equals("und", ignoreCase = true)) {
            val locale = Locale.forLanguageTag(trimmedCode)
            val display = locale.getDisplayLanguage(Locale.ENGLISH)
            if (display.isNotBlank() && !display.equals(trimmedCode, ignoreCase = true)) {
                return display.replaceFirstChar { it.uppercase() }
            }
        }
        if (!rawLabel.isNullOrBlank() && !rawLabel.equals("und", ignoreCase = true)) {
            return rawLabel.trim()
        }
        return "Original Audio"
    }

    private fun isRecoverableStreamExpiryOrIoError(error: PlaybackException): Boolean {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode in setOf(401, 403, 404, 410, 429, 500, 502, 503, 504)
        }
        return error.errorCode in setOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
        )
    }

    private fun parseStreamExpiryEpochMs(streamInfo: StreamInfo): Long {
        if (streamInfo.expiresAt > 0L) {
            return if (streamInfo.expiresAt < 10_000_000_000L) streamInfo.expiresAt * 1000L else streamInfo.expiresAt
        }
        val combined = "${streamInfo.cookies};${streamInfo.streamUrl}"
        // Check urlprefix=...:Expires=173... or Expires=173...
        Regex("""(?i)Expires=(\d{9,12})""").find(combined)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { sec ->
            return sec * 1000L
        }
        // Check CloudFront-Policy JSON DateLessThan.AWS:EpochTime
        Regex("""CloudFront-Policy=([^;,\s]+)""").find(streamInfo.cookies)?.groupValues?.getOrNull(1)?.let { raw ->
            runCatching {
                val normalized = raw.replace('-', '+').replace('_', '=').replace('~', '/')
                val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
                val decoded = String(Base64.decode(padded, Base64.DEFAULT))
                val root = JSONObject(decoded)
                val stmt = root.optJSONArray("Statement")?.optJSONObject(0)
                val epochSec = stmt
                    ?.optJSONObject("Condition")
                    ?.optJSONObject("DateLessThan")
                    ?.optLong("AWS:EpochTime", 0L) ?: 0L
                if (epochSec > 0L) return epochSec * 1000L
            }
        }
        return 0L
    }

    private fun parseQualityHeight(quality: String): Int {
        val digits = quality.filter { it.isDigit() }.toIntOrNull()
        return when {
            digits == null || digits >= 1080 -> 1080
            digits >= 720 -> 720
            digits >= 480 -> 480
            else -> digits.coerceAtLeast(360)
        }
    }

    private fun normalizeResolutionTier(width: Int, height: Int): Int = when {
        width >= 3800 || height >= 2160 -> 2160
        width >= 2500 || height >= 1440 -> 1440
        width >= 1800 || height >= 1000 -> 1080
        width >= 1200 || height >= 700 -> 720
        width >= 800 || height >= 460 -> 480
        else -> height.coerceAtLeast(360)
    }

    private fun formatResolutionBadge(width: Int, height: Int): String = when {
        width >= 3800 || height >= 2160 -> "4K UHD"
        width >= 2500 || height >= 1440 -> "1440p QHD"
        width >= 1800 || height >= 1000 -> "1080p HD"
        width >= 1200 || height >= 700 -> "720p HD"
        width >= 800 || height >= 460 -> "480p"
        height > 0 -> "${height}p"
        else -> "HD"
    }

    private fun detectSubtitleMimeType(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains(".srt") -> MimeTypes.APPLICATION_SUBRIP
            lower.contains(".ass") || lower.contains(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.TEXT_VTT
        }
    }

    companion object {
        private const val TAG = "MovieVaultPlayer"
    }
}
