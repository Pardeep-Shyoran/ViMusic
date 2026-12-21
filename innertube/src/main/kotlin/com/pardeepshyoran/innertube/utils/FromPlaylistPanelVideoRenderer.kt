package com.pardeepshyoran.innertube.utils

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.PlaylistPanelVideoRenderer
import com.pardeepshyoran.innertube.models.maxResolutionOrNull

fun Innertube.SongItem.Companion.from(renderer: PlaylistPanelVideoRenderer): Innertube.SongItem? {
    return Innertube.SongItem(
        info = Innertube.Info(
            name = renderer
                .title
                ?.text,
            endpoint = renderer
                .navigationEndpoint
                ?.watchEndpoint
        ),
        authors = renderer
            .longBylineText
            ?.splitBySeparator()
            ?.getOrNull(0)
            ?.map(Innertube.Info.Companion::fromBrowse),
        album = renderer
            .longBylineText
            ?.splitBySeparator()
            ?.getOrNull(1)
            ?.getOrNull(0)
            ?.let(Innertube.Info.Companion::fromBrowse),
        thumbnail = renderer
            .thumbnail
            ?.thumbnails
            ?.maxResolutionOrNull(),
        durationText = renderer
            .lengthText
            ?.text
    ).takeIf { it.info?.endpoint?.videoId != null }
}
