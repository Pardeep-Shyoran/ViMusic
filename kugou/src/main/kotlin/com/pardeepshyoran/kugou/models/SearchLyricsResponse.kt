package com.pardeepshyoran.kugou.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class SearchLyricsResponse(
    val candidates: List<Candidate>? = null,
) {
    @Serializable
    internal data class Candidate(
        val id: Long? = null,
        @SerialName("accesskey") val accessKey: String? = null,
        val duration: Long? = null,
    )
}
