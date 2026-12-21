package com.pardeepshyoran.kugou.models

import kotlinx.serialization.Serializable

@Serializable
internal data class SearchSongResponse(
    val data: Data? = null,
) {
    @Serializable
    internal data class Data(
        val info: List<Info>? = null,
    ) {
        @Serializable
        internal data class Info(
            val duration: Long? = null,
            val hash: String? = null,
        )
    }
}
