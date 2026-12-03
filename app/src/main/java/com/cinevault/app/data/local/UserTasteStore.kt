package com.cinevault.app.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight local preference store capturing user search queries, tapped titles,
 * and chosen moods to personalize the Home recommendation engine (no DB schema changes).
 */
@Singleton
class UserTasteStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("movievault_user_taste", Context.MODE_PRIVATE)

    fun recordSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.length < 2) return
        appendUnique("recent_searches", cleaned, maxItems = 12)
    }

    fun recordTitleInteraction(title: String) {
        val cleaned = title.trim()
        if (cleaned.length < 2 || cleaned.startsWith("Title #")) return
        appendUnique("recent_titles", cleaned, maxItems = 15)
    }

    fun getRecentSearches(): List<String> = readList("recent_searches")

    fun getRecentTitles(): List<String> = readList("recent_titles")

    private fun appendUnique(key: String, value: String, maxItems: Int) {
        val current = readList(key).toMutableList()
        current.removeAll { it.equals(value, ignoreCase = true) }
        current.add(0, value)
        val trimmed = current.take(maxItems)
        prefs.edit().putString(key, trimmed.joinToString(SEP)).apply()
    }

    private fun readList(key: String): List<String> {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(SEP).map { it.trim() }.filter { it.isNotEmpty() }
    }

    companion object {
        private const val SEP = "\u001F"
    }
}
