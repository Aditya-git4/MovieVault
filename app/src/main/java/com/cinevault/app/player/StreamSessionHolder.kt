package com.cinevault.app.player

import com.cinevault.app.domain.model.StreamInfo
import javax.inject.Inject
import javax.inject.Singleton

data class PendingPlaybackSession(
    val streamInfo: StreamInfo,
    val title: String = "",
    val quality: String = "1080p",
    val episode: String? = null
)

/**
 * Holds the most recently resolved [StreamInfo] and playback metadata
 * across navigation transitions from DetailScreen to PlayerScreen.
 */
@Singleton
class StreamSessionHolder @Inject constructor() {
    @Volatile
    private var pendingSession: PendingPlaybackSession? = null

    fun setPendingStream(
        streamInfo: StreamInfo,
        title: String = "",
        quality: String = "1080p",
        episode: String? = null
    ) {
        pendingSession = PendingPlaybackSession(
            streamInfo = streamInfo,
            title = title,
            quality = quality,
            episode = episode
        )
    }

    fun consumePendingSession(): PendingPlaybackSession? {
        val current = pendingSession
        pendingSession = null
        return current
    }

    fun consumePendingStream(): StreamInfo? = consumePendingSession()?.streamInfo
}
