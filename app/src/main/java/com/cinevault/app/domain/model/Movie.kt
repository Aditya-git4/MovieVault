package com.cinevault.app.domain.model

data class Movie(
    val id: String,
    val title: String,
    val year: Int,
    val posterUrl: String,
    val overview: String,
    val genre: String,
    val durationMinutes: Int,
    val rating: Double
)
