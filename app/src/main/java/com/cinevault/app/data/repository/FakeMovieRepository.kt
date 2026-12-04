package com.cinevault.app.data.repository

import com.cinevault.app.data.local.dao.HistoryDao
import com.cinevault.app.data.local.dao.WatchlistDao
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.nativebridge.NativeResolverClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeMovieRepository @Inject constructor(
    private val nativeResolverClient: NativeResolverClient,
    private val watchlistDao: WatchlistDao,
    private val historyDao: HistoryDao
) : MovieRepository {

    private val cachedMovies = ConcurrentHashMap<String, Movie>()
    private val categoryCache = ConcurrentHashMap<String, List<Movie>>()
    private val _catalog = MutableStateFlow<List<Movie>>(emptyList())

    override fun getMovies(): Flow<List<Movie>> = _catalog.asStateFlow()

    override fun searchMovies(query: String): Flow<List<Movie>> =
        getMovies().map { list ->
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                list
            } else {
                list.filter { movie ->
                    movie.title.contains(trimmed, ignoreCase = true) ||
                        movie.genre.contains(trimmed, ignoreCase = true) ||
                        movie.year.toString().contains(trimmed)
                }
            }
        }

    override fun cacheMovies(movies: List<Movie>) {
        movies.forEach { movie ->
            cachedMovies[movie.id] = movie
        }
    }

    override suspend fun loadCategory(query: String): Result<List<Movie>> {
        val result = fetchRail(query)
        result.onSuccess { movies ->
            _catalog.value = movies
        }
        return result
    }

    override suspend fun fetchRail(query: String): Result<List<Movie>> {
        val trimmed = query.trim()
        val key = trimmed.lowercase()
        categoryCache[key]?.takeIf { it.isNotEmpty() }?.let { cached ->
            return Result.success(cached)
        }

        val result = nativeResolverClient.search(trimmed).map { list -> list.distinctBy { it.id } }
        result.onSuccess { movies ->
            cacheMovies(movies)
            if (movies.isNotEmpty()) {
                categoryCache[key] = movies
            }
        }
        return result
    }

    override suspend fun getMovieById(id: String): Movie? {
        cachedMovies[id]?.let { return it }

        val watchlistMatch = watchlistDao.observeAll().first().firstOrNull { it.movieId == id }
        if (watchlistMatch != null) {
            return Movie(
                id = watchlistMatch.movieId,
                title = watchlistMatch.title,
                year = 0,
                posterUrl = watchlistMatch.posterUrl,
                overview = "",
                genre = "",
                durationMinutes = 0,
                rating = 0.0
            ).also { cachedMovies[id] = it }
        }

        val historyMatch = historyDao.getById(id)
        if (historyMatch != null) {
            return Movie(
                id = historyMatch.movieId,
                title = historyMatch.title,
                year = 0,
                posterUrl = "",
                overview = "",
                genre = "",
                durationMinutes = 0,
                rating = 0.0
            ).also { cachedMovies[id] = it }
        }

        return null
    }

    override suspend fun getStreamInfo(movieId: String): StreamInfo {
        return nativeResolverClient.resolve(movieId, "1080p", null).getOrThrow()
    }
}
