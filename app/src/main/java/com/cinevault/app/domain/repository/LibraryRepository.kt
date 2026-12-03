package com.cinevault.app.domain.repository

import kotlinx.coroutines.flow.Flow

data class WatchlistItem(
    val movieId: String,
    val title: String,
    val posterUrl: String,
    val addedAt: Long
)

data class WatchHistoryItem(
    val movieId: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val watchedAt: Long
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

interface LibraryRepository {
    fun observeWatchlist(): Flow<List<WatchlistItem>>
    fun observeHistory(): Flow<List<WatchHistoryItem>>
    fun isInWatchlist(movieId: String): Flow<Boolean>
    suspend fun toggleWatchlist(movieId: String, title: String, posterUrl: String)
    suspend fun recordWatchHistory(movieId: String, title: String, positionMs: Long, durationMs: Long)
    suspend fun getLastPositionMs(movieId: String): Long
}
