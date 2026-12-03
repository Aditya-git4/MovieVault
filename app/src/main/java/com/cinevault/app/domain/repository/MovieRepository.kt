package com.cinevault.app.domain.repository

import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import kotlinx.coroutines.flow.Flow

interface MovieRepository {
    fun getMovies(): Flow<List<Movie>>
    fun searchMovies(query: String): Flow<List<Movie>>
    fun cacheMovies(movies: List<Movie>)
    suspend fun loadCategory(query: String): Result<List<Movie>>
    suspend fun fetchRail(query: String): Result<List<Movie>>
    suspend fun getMovieById(id: String): Movie?
    suspend fun getStreamInfo(movieId: String): StreamInfo
}
