package com.cinevault.app.player

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.cinevault.app.domain.model.StreamInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var exoPlayer: ExoPlayer? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _isBuffering.value = playbackState == Player.STATE_BUFFERING
        }

        override fun onPlayerError(error: PlaybackException) {
            _isBuffering.value = false
            val causeMessage = error.cause?.localizedMessage
            val details = if (!causeMessage.isNullOrBlank()) {
                "${error.errorCodeName}: ${error.message} ($causeMessage)"
            } else {
                "${error.errorCodeName}: ${error.message ?: error.localizedMessage ?: "Playback error"}"
            }
            Log.e(TAG, "Player error: $details", error)
            _errorMessage.value = details
            Toast.makeText(context, details, Toast.LENGTH_LONG).show()
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        return exoPlayer ?: ExoPlayer.Builder(context).build().apply {
            addListener(playerListener)
            playWhenReady = true
            exoPlayer = this
        }
    }

    @OptIn(UnstableApi::class)
    fun play(streamInfo: StreamInfo) {
        _errorMessage.value = null
        val player = getOrCreatePlayer()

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
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        val subtitleConfigs = streamInfo.subtitles.map { subtitle ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(subtitle.lang)
                .build()
        }

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(streamInfo.streamUrl)
            .setSubtitleConfigurations(subtitleConfigs)

        when (streamInfo.streamType.lowercase()) {
            "dash" -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            "hls" -> mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val mediaItem = mediaItemBuilder.build()

        val mediaSource: MediaSource = when (streamInfo.streamType.lowercase()) {
            "hls" -> HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            "dash" -> DashMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }

        Log.d(TAG, "Playing URL: ${streamInfo.streamUrl}")
        Log.d(TAG, "Headers: $headers")

        player.setMediaSource(mediaSource)
        player.prepare()
        player.play()
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun currentPositionMs(): Long = exoPlayer?.currentPosition ?: 0L

    fun durationMs(): Long = exoPlayer?.duration?.coerceAtLeast(0L) ?: 0L

    fun release() {
        exoPlayer?.let { player ->
            player.removeListener(playerListener)
            player.release()
        }
        exoPlayer = null
        _isPlaying.value = false
        _isBuffering.value = false
        _errorMessage.value = null
    }

    companion object {
        private const val TAG = "MovieVaultPlayer"
    }
}
