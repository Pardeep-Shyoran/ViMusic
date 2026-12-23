package com.pardeepshyoran.innertube.models

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class MusicResponsiveListItemRenderer(
    val fixedColumns: List<FlexColumn>? = null,
    val flexColumns: List<FlexColumn> = emptyList(),
    val thumbnail: ThumbnailRenderer? = null,
    val navigationEndpoint: NavigationEndpoint? = null,
    val customIndexColumn: CustomIndexColumn? = null,
) {
    @Serializable
    data class FlexColumn(
        @JsonNames("musicResponsiveListItemFixedColumnRenderer")
        val musicResponsiveListItemFlexColumnRenderer: MusicResponsiveListItemFlexColumnRenderer? = null
    ) {
        @Serializable
        data class MusicResponsiveListItemFlexColumnRenderer(
            val text: Runs? = null
        )
    }

    @Serializable
    data class CustomIndexColumn(
        val musicCustomIndexColumnRenderer: MusicCustomIndexColumnRenderer? = null,
    ) {
        @Serializable
        data class MusicCustomIndexColumnRenderer(
            val text: Runs? = null,
            val icon: Icon? = null,
            val iconColorStyle: String? = null,
        ) {
            @Serializable
            data class Icon(
                val iconType: String? = null,
            )
        }
    }
}
