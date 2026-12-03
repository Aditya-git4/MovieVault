package com.cinevault.app.nativebridge

import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.model.Subtitle
import uniffi.movievault_core.StreamInfo as NativeStreamInfo

fun NativeStreamInfo.toDomain(): StreamInfo = StreamInfo(
    streamUrl = streamUrl,
    streamType = streamType,
    cookies = cookies,
    headers = headers,
    subtitles = subtitles.map { Subtitle(lang = it.lang, url = it.url) },
    expiresAt = expiresAt
)
