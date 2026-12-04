package com.cinevault.app.player

import com.cinevault.app.domain.model.AudioDubOption
import com.cinevault.app.domain.model.SeasonInfo
import com.cinevault.app.domain.model.StreamInfo
import javax.inject.Inject
import javax.inject.Singleton

data class PendingPlaybackSession(
    val streamInfo: StreamInfo,
    val title: String = "",
    val quality: String = "1080p",
    val episode: String? = null,
    val activeSubjectId: String = "",
    val availableDubs: List<AudioDubOption> = emptyList(),
    val seasons: List<SeasonInfo> = emptyList(),
    val expectedDurationMinutes: Int = 0
)

/**
 * Holds the most recently resolved [StreamInfo] and playback metadata
 * (including active dub subjectId, available localized dubs, and real seasons)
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
        episode: String? = null,
        activeSubjectId: String = "",
        availableDubs: List<AudioDubOption> = emptyList(),
        seasons: List<SeasonInfo> = emptyList(),
        expectedDurationMinutes: Int = 0
    ) {
        pendingSession = PendingPlaybackSession(
            streamInfo = streamInfo,
            title = title,
            quality = quality,
            episode = episode,
            activeSubjectId = activeSubjectId,
            availableDubs = availableDubs,
            seasons = seasons,
            expectedDurationMinutes = expectedDurationMinutes
        )
    }

    fun consumePendingSession(): PendingPlaybackSession? {
        val current = pendingSession
        pendingSession = null
        return current
    }

    fun consumePendingStream(): StreamInfo? = consumePendingSession()?.streamInfo
}
