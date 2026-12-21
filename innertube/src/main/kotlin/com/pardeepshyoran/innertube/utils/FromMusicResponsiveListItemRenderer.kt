package com.pardeepshyoran.innertube.utils

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.MusicResponsiveListItemRenderer
import com.pardeepshyoran.innertube.models.maxResolutionOrNull

fun Innertube.SongItem.Companion.from(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem? {
    return Innertube.SongItem(
        info = renderer
            .flexColumns
            .getOrNull(0)
            ?.musicResponsiveListItemFlexColumnRenderer
            ?.text
            ?.runs
            ?.getOrNull(0)
            ?.let(Innertube.Info.Companion::fromWatch),
        authors = renderer
            .flexColumns
            .getOrNull(1)
            ?.musicResponsiveListItemFlexColumnRenderer
            ?.text
            ?.runs
            ?.map(Innertube.Info.Companion::fromBrowse)
            ?.takeIf(List<Any>::isNotEmpty),
        durationText = renderer
            .fixedColumns
            ?.getOrNull(0)
            ?.musicResponsiveListItemFlexColumnRenderer
            ?.text
            ?.runs
            ?.getOrNull(0)
            ?.text,
        album = renderer
            .flexColumns
            .getOrNull(2)
            ?.musicResponsiveListItemFlexColumnRenderer
            ?.text
            ?.runs
            ?.firstOrNull()
            ?.let(Innertube.Info.Companion::fromBrowse),
        thumbnail = renderer
            .thumbnail
            ?.maxResolutionOrNull()
    ).takeIf { it.info?.endpoint?.videoId != null }
}
