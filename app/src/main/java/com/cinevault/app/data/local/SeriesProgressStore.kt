package com.cinevault.app.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class SeriesProgressState(
    val isSeries: Boolean = false,
    val currentSeason: Int = 1,
    val currentEpisode: Int = 1,
    val watchedEpisodes: Set<String> = emptySet()
) {
    val currentEpisodeCode: String get() = "${currentSeason}x${currentEpisode}"
    val nextEpisodeSeason: Int get() = currentSeason
    val nextEpisodeNumber: Int get() = currentEpisode + 1
    val nextEpisodeCode: String get() = "${nextEpisodeSeason}x${nextEpisodeNumber}"

    fun isWatched(season: Int, episode: Int): Boolean = "${season}x${episode}" in watchedEpisodes
}

/**
 * Lightweight SharedPreferences-backed store for Series/Anime episode tracking,
 * watched checkmarks, and per-episode resume positions (zero Room schema changes).
 */
@Singleton
class SeriesProgressStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("movievault_series_progress", Context.MODE_PRIVATE)

    fun getState(movieId: String): SeriesProgressState {
        if (movieId.isBlank()) return SeriesProgressState()
        val isSeries = prefs.getBoolean("is_series_$movieId", false)
        val season = prefs.getInt("season_$movieId", 1).coerceAtLeast(1)
        val episode = prefs.getInt("episode_$movieId", 1).coerceAtLeast(1)
        val watched = prefs.getStringSet("watched_$movieId", emptySet())?.toSet() ?: emptySet()
        return SeriesProgressState(
            isSeries = isSeries,
            currentSeason = season,
            currentEpisode = episode,
            watchedEpisodes = watched
        )
    }

    fun markAsSeries(movieId: String, isSeries: Boolean) {
        if (movieId.isBlank()) return
        prefs.edit().putBoolean("is_series_$movieId", isSeries).apply()
    }

    fun setCurrentEpisode(movieId: String, season: Int, episode: Int) {
        if (movieId.isBlank()) return
        prefs.edit()
            .putBoolean("is_series_$movieId", true)
            .putInt("season_$movieId", season.coerceAtLeast(1))
            .putInt("episode_$movieId", episode.coerceAtLeast(1))
            .apply()
    }

    fun markEpisodeWatched(movieId: String, season: Int, episode: Int) {
        if (movieId.isBlank()) return
        val existing = prefs.getStringSet("watched_$movieId", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add("${season}x${episode}")
        prefs.edit()
            .putBoolean("is_series_$movieId", true)
            .putStringSet("watched_$movieId", existing)
            .apply()
    }

    fun saveEpisodeProgress(
        movieId: String,
        season: Int,
        episode: Int,
        positionMs: Long,
        durationMs: Long
    ) {
        if (movieId.isBlank() || positionMs <= 0L) return
        val key = "${movieId}_${season}x${episode}"
        val editor = prefs.edit()
            .putBoolean("is_series_$movieId", true)
            .putInt("season_$movieId", season.coerceAtLeast(1))
            .putInt("episode_$movieId", episode.coerceAtLeast(1))
            .putLong("pos_$key", positionMs)
            .putLong("dur_$key", durationMs.coerceAtLeast(0L))

        if (durationMs > 0L && positionMs >= (durationMs * 0.85).toLong()) {
            val existing = prefs.getStringSet("watched_$movieId", emptySet())?.toMutableSet() ?: mutableSetOf()
            existing.add("${season}x${episode}")
            editor.putStringSet("watched_$movieId", existing)
        }
        editor.apply()
    }

    fun getEpisodePositionMs(movieId: String, season: Int, episode: Int): Long {
        if (movieId.isBlank()) return 0L
        return prefs.getLong("pos_${movieId}_${season}x${episode}", 0L)
    }

    fun getEpisodeDurationMs(movieId: String, season: Int, episode: Int): Long {
        if (movieId.isBlank()) return 0L
        return prefs.getLong("dur_${movieId}_${season}x${episode}", 0L)
    }

    companion object {
        fun parseEpisodeCode(code: String?): Pair<Int, Int>? {
            val raw = code?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val parts = raw.split('x', ':', 'X')
            if (parts.size == 2) {
                val s = parts[0].trim().toIntOrNull()
                val e = parts[1].trim().toIntOrNull()
                if (s != null && e != null && s > 0 && e > 0) return s to e
            }
            val epOnly = raw.toIntOrNull()
            if (epOnly != null && epOnly > 0) return 1 to epOnly
            return null
        }
    }
}
