package com.cinevault.app.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
            _errorMessage.value = error.localizedMessage ?: "Playback error"
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        return exoPlayer ?: ExoPlayer.Builder(context).build().apply {
            addListener(playerListener)
            playWhenReady = true
            exoPlayer = this
        }
    }

    fun play(streamInfo: StreamInfo) {
        _errorMessage.value = null
        val player = getOrCreatePlayer()
        val mediaItem = MediaItem.fromUri(streamInfo.streamUrl)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
    }

    fun playUrl(url: String) {
        play(
            StreamInfo(
                streamUrl = url,
                streamType = "mp4",
                cookies = "",
                headers = emptyMap()
            )
        )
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
}
