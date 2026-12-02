package com.cinevault.app.domain.repository

import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun isInWatchlist(movieId: String): Flow<Boolean>
    suspend fun toggleWatchlist(movieId: String, title: String, posterUrl: String)
    suspend fun recordWatchHistory(movieId: String, title: String, positionMs: Long, durationMs: Long)
    suspend fun getLastPositionMs(movieId: String): Long
}
