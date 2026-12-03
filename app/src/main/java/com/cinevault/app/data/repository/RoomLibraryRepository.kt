package com.cinevault.app.data.repository

import com.cinevault.app.data.local.dao.HistoryDao
import com.cinevault.app.data.local.dao.WatchlistDao
import com.cinevault.app.data.local.entity.HistoryEntity
import com.cinevault.app.data.local.entity.WatchlistEntity
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.WatchHistoryItem
import com.cinevault.app.domain.repository.WatchlistItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomLibraryRepository @Inject constructor(
    private val watchlistDao: WatchlistDao,
    private val historyDao: HistoryDao
) : LibraryRepository {

    override fun observeWatchlist(): Flow<List<WatchlistItem>> =
        watchlistDao.observeAll().map { list ->
            list.map { entity ->
                WatchlistItem(
                    movieId = entity.movieId,
                    title = entity.title,
                    posterUrl = entity.posterUrl,
                    addedAt = entity.addedAt
                )
            }
        }

    override fun observeHistory(): Flow<List<WatchHistoryItem>> =
        historyDao.observeAll().map { list ->
            list.map { entity ->
                WatchHistoryItem(
                    movieId = entity.movieId,
                    title = entity.title,
                    positionMs = entity.positionMs,
                    durationMs = entity.durationMs,
                    watchedAt = entity.watchedAt
                )
            }
        }

    override fun isInWatchlist(movieId: String): Flow<Boolean> =
        watchlistDao.observeIsInWatchlist(movieId)

    override suspend fun toggleWatchlist(movieId: String, title: String, posterUrl: String) {
        if (watchlistDao.isInWatchlist(movieId)) {
            watchlistDao.deleteById(movieId)
        } else {
            watchlistDao.insert(
                WatchlistEntity(
                    movieId = movieId,
                    title = title,
                    posterUrl = posterUrl
                )
            )
        }
    }

    override suspend fun recordWatchHistory(
        movieId: String,
        title: String,
        positionMs: Long,
        durationMs: Long
    ) {
        historyDao.upsert(
            HistoryEntity(
                movieId = movieId,
                title = title,
                positionMs = positionMs,
                durationMs = durationMs
            )
        )
    }

    override suspend fun getLastPositionMs(movieId: String): Long =
        historyDao.getById(movieId)?.positionMs ?: 0L
}
