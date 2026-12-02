package com.cinevault.app.domain.model

data class StreamInfo(
    val streamUrl: String,
    val streamType: String, // "hls" | "dash" | "mp4"
    val cookies: String,
    val headers: Map<String, String>,
    val subtitles: List<Subtitle> = emptyList(),
    val expiresAt: Long = 0L
)

data class Subtitle(val lang: String, val url: String)
