package com.pardeepshyoran.kugou.models

import kotlinx.serialization.Serializable

@Serializable
internal data class DownloadLyricsResponse(
    val content: String? = null,
)
