package com.cinevault.app.domain.model

data class AudioDubOption(
    val subjectId: String,
    val language: String,
    val label: String,
    val isOriginal: Boolean = false
)

data class EpisodeDetail(
    val episodeNumber: Int,
    val title: String = "",
    val durationSeconds: Int = 0
)

data class SeasonInfo(
    val seasonNumber: Int,
    val episodeCount: Int,
    val episodes: List<EpisodeDetail> = emptyList()
)

data class SubjectDetail(
    val subjectId: String,
    val title: String,
    val year: Int,
    val posterUrl: String,
    val overview: String,
    val genre: String,
    val durationMinutes: Int,
    val rating: Double,
    val isSeries: Boolean,
    val seasons: List<SeasonInfo>,
    val dubs: List<AudioDubOption>
)
