package com.cinevault.app.player

import com.cinevault.app.domain.model.StreamInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the most recently resolved [StreamInfo] across navigation transitions
 * from DetailScreen to PlayerScreen.
 */
@Singleton
class StreamSessionHolder @Inject constructor() {
    @Volatile
    private var pendingStream: StreamInfo? = null

    fun setPendingStream(streamInfo: StreamInfo) {
        pendingStream = streamInfo
    }

    fun consumePendingStream(): StreamInfo? {
        val current = pendingStream
        pendingStream = null
        return current
    }
}
