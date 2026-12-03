package com.cinevault.app.nativebridge

import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.movievault_core.Resolver

/**
 * Lazily instantiates the UniFFI [Resolver] on [Dispatchers.IO] and wraps all
 * native calls in `try/catch (Throwable)` so missing/broken `.so` libraries
 * never crash the UI thread.
 */
class NativeResolverClient {

    private val mutex = Mutex()

    @Volatile
    private var resolver: Resolver? = null

    private suspend fun getOrCreateResolver(): Resolver = withContext(Dispatchers.IO) {
        resolver ?: mutex.withLock {
            resolver ?: Resolver().also { resolver = it }
        }
    }

    suspend fun search(query: String): Result<List<Movie>> = withContext(Dispatchers.IO) {
        try {
            val instance = getOrCreateResolver()
            val results = instance.search(query).map { it.toDomain() }
            Result.success(results)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun resolve(
        subjectId: String,
        quality: String,
        episode: String?
    ): Result<StreamInfo> = withContext(Dispatchers.IO) {
        try {
            val instance = getOrCreateResolver()
            val nativeInfo = instance.resolve(subjectId, quality, episode.orEmpty())
            Result.success(nativeInfo.toDomain())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
