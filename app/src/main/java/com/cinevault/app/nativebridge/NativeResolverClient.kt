package com.cinevault.app.nativebridge

import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.SubjectDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.movievault_core.Resolver

/**
 * Coordinates MovieBox resolution:
 * - Search & SubjectDetail (real seasons/episodes + Hindi/regional dubs) run via the cancellable
 *   Kotlin [MovieBoxApiClient] so rapid search typing never blocks or crashes.
 * - Stream playback resolution uses the proven native Rust [Resolver] first (guaranteeing working
 *   signed DASH playback for movies, series, anime, and Hindi dub subjectIds), then upgrades to a
 *   verified full-length MP4/DASH stream ONLY if the DASH manifest is a 15-min preview AND the
 *   alternate stream passes an HTTP 200/206 Range verification check.
 */
class NativeResolverClient {

    private val apiClient = MovieBoxApiClient()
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
            val movies = apiClient.search(query).distinctBy { it.id }
            Result.success(movies)
        } catch (ce: CancellationException) {
            throw ce
        } catch (primaryErr: Throwable) {
            try {
                val instance = getOrCreateResolver()
                val fallback = instance.search(query).map { it.toDomain() }.distinctBy { it.id }
                Result.success(fallback)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                Result.failure(primaryErr)
            }
        }
    }

    suspend fun getSubjectDetail(
        subjectId: String,
        fallbackTitle: String = ""
    ): Result<SubjectDetail> = withContext(Dispatchers.IO) {
        try {
            val detail = apiClient.getSubjectDetail(subjectId, fallbackTitle)
            Result.success(detail)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun getAvailableQualities(subjectId: String, episode: String?): List<String> =
        apiClient.getCachedAvailableQualities(subjectId, episode)

    suspend fun resolve(
        subjectId: String,
        quality: String,
        episode: String?,
        expectedDurationMinutes: Int = 0
    ): Result<StreamInfo> = withContext(Dispatchers.IO) {
        try {
            // 0. Fast path: if we already resolved verified full-length qualities for this title/episode,
            //    serve the requested quality immediately (instant quality switching & fast re-open).
            val cachedQuality = runCatching {
                apiClient.getCachedStreamForQuality(subjectId, episode, quality)
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                null
            }
            if (cachedQuality != null) {
                return@withContext Result.success(cachedQuality)
            }

            // 1. Primary: proven native Rust resolver (works reliably for movies, series, anime & dub subjectIds)
            val instance = getOrCreateResolver()
            val primaryStream = instance.resolve(subjectId, quality, episode.orEmpty()).toDomain()

            // 2. If DASH manifest is capped at 15 min, upgrade ONLY to a verified playable full-length stream
            val finalStream = runCatching {
                apiClient.upgradeIfPreviewStream(
                    primaryStream = primaryStream,
                    subjectId = subjectId,
                    quality = quality,
                    episode = episode,
                    expectedDurationMinutes = expectedDurationMinutes
                )
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                primaryStream
            }
            Result.success(finalStream)
        } catch (ce: CancellationException) {
            throw ce
        } catch (nativeErr: Throwable) {
            // Fallback to Kotlin DASH-first resolver if native resolver fails
            try {
                val fallbackStream = apiClient.resolveStream(
                    subjectId = subjectId,
                    quality = quality,
                    episode = episode,
                    expectedDurationMinutes = expectedDurationMinutes
                )
                Result.success(fallbackStream)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                Result.failure(nativeErr)
            }
        }
    }

    /**
     * Guaranteed proven DASH baseline fallback: never attempts MP4 upgrades so if an upgraded MP4
     * ever fails at runtime in ExoPlayer, playback immediately recovers on the working DASH stream.
     */
    suspend fun resolveDashOnly(
        subjectId: String,
        quality: String,
        episode: String?
    ): Result<StreamInfo> = withContext(Dispatchers.IO) {
        try {
            val instance = getOrCreateResolver()
            Result.success(instance.resolve(subjectId, quality, episode.orEmpty()).toDomain())
        } catch (ce: CancellationException) {
            throw ce
        } catch (nativeErr: Throwable) {
            try {
                Result.success(apiClient.resolveDashOnly(subjectId, quality, episode))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                Result.failure(nativeErr)
            }
        }
    }

    /**
     * Triggered if ExoPlayer itself reports a 15-min preview duration (~14:59) at runtime.
     * Returns an upgraded full-length stream ONLY if it differs from [currentStream] and passes
     * strict HTTP + duration verification.
     */
    suspend fun upgradePreviewStream(
        currentStream: StreamInfo,
        subjectId: String,
        quality: String,
        episode: String?,
        expectedDurationMinutes: Int = 0
    ): StreamInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val upgraded = apiClient.upgradeIfPreviewStream(
                primaryStream = currentStream,
                subjectId = subjectId,
                quality = quality,
                episode = episode,
                expectedDurationMinutes = expectedDurationMinutes,
                forcePreviewDetected = true
            )
            if (upgraded.streamUrl != currentStream.streamUrl) upgraded else null
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            null
        }
    }
}
