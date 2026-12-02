package com.cinevault.app.nativebridge

import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.Subtitle
import com.sun.jna.Library
import com.sun.jna.Native
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manual JNA wrapper interface matching the expected Rust FFI signatures
 * from `libmovievault_core.so` until UniFFI-generated Kotlin bindings are added.
 */
interface MovieVaultCoreJna : Library {
    fun search_native(query: String): String?
    fun resolve_native(subjectId: String, quality: String, episode: String?): String?
}

@Singleton
class NativeBridge @Inject constructor() {

    private var nativeLib: MovieVaultCoreJna? = null
    private var isNativeLoaded: Boolean = false

    init {
        try {
            System.loadLibrary(LIB_NAME)
            nativeLib = Native.load(LIB_NAME, MovieVaultCoreJna::class.java)
            isNativeLoaded = true
        } catch (_: UnsatisfiedLinkError) {
            isNativeLoaded = false
        } catch (_: Throwable) {
            isNativeLoaded = false
        }
    }

    fun searchNative(query: String): List<Movie> {
        return try {
            if (!isNativeLoaded || nativeLib == null) {
                throw UnsatisfiedLinkError("Native library $LIB_NAME is not loaded")
            }
            // Placeholder until UniFFI bindings deserialize the native response.
            nativeLib?.search_native(query)
            dummySearchResults(query)
        } catch (_: Throwable) {
            dummySearchResults(query)
        }
    }

    fun resolveNative(subjectId: String, quality: String, episode: String?): StreamInfo {
        return try {
            if (!isNativeLoaded || nativeLib == null) {
                throw UnsatisfiedLinkError("Native library $LIB_NAME is not loaded")
            }
            // Placeholder until UniFFI bindings deserialize the native StreamInfo struct.
            nativeLib?.resolve_native(subjectId, quality, episode)
            dummyStreamInfo(subjectId, quality)
        } catch (_: Throwable) {
            dummyStreamInfo(subjectId, quality)
        }
    }

    private fun dummySearchResults(query: String): List<Movie> {
        val sample = listOf(
            Movie(
                id = "native_1",
                title = "Big Buck Bunny",
                year = 2008,
                posterUrl = "https://picsum.photos/seed/native1/400/600",
                overview = "Fallback entry when the native resolver library is not yet bundled.",
                genre = "Animation • Comedy",
                durationMinutes = 10,
                rating = 8.4
            )
        )
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) {
            sample
        } else {
            sample.filter { it.title.contains(trimmed, ignoreCase = true) }
        }
    }

    private fun dummyStreamInfo(subjectId: String, quality: String): StreamInfo {
        return StreamInfo(
            streamUrl = FALLBACK_STREAM_URL,
            streamType = "mp4",
            cookies = "mv_session=dummy_token",
            headers = mapOf(
                "User-Agent" to "MovieVault/1.0",
                "X-Resolver-Subject" to subjectId,
                "X-Resolver-Quality" to quality
            ),
            subtitles = emptyList<Subtitle>(),
            expiresAt = System.currentTimeMillis() + 3_600_000L
        )
    }

    companion object {
        private const val LIB_NAME = "movievault_core"
        private const val FALLBACK_STREAM_URL =
            "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    }
}
