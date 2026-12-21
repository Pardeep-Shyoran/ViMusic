package com.pardeepshyoran.innertube.utils

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.MusicTwoRowItemRenderer
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.maxResolutionOrNull

private fun resolveBrowseInfo(
    renderer: MusicTwoRowItemRenderer,
): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? {
    val firstRun = renderer.title?.runs?.firstOrNull()
    val runInfo = firstRun?.let(Innertube.Info.Companion::fromBrowse)
    if (!runInfo?.endpoint?.browseId.isNullOrBlank()) {
        return runInfo
    }

    val topLevelBrowseEndpoint = renderer.navigationEndpoint?.browseEndpoint ?: return runInfo
    if (topLevelBrowseEndpoint.browseId.isNullOrBlank()) {
        return runInfo
    }

    return Innertube.Info(
        name = firstRun?.text ?: renderer.title?.text,
        endpoint = topLevelBrowseEndpoint,
    )
}

fun Innertube.AlbumItem.Companion.from(renderer: MusicTwoRowItemRenderer): Innertube.AlbumItem? {
    return Innertube.AlbumItem(
        info = resolveBrowseInfo(renderer),
        authors = null,
        year = renderer
            .subtitle
            ?.runs
            ?.lastOrNull()
            ?.text,
        thumbnail = renderer
            .thumbnailRenderer
            ?.maxResolutionOrNull()
    ).takeIf { !it.info?.endpoint?.browseId.isNullOrBlank() }
}

fun Innertube.ArtistItem.Companion.from(renderer: MusicTwoRowItemRenderer): Innertube.ArtistItem? {
    return Innertube.ArtistItem(
        info = resolveBrowseInfo(renderer),
        subscribersCountText = renderer
            .subtitle
            ?.runs
            ?.firstOrNull()
            ?.text,
        thumbnail = renderer
            .thumbnailRenderer
            ?.maxResolutionOrNull()
    ).takeIf { !it.info?.endpoint?.browseId.isNullOrBlank() }
}

fun Innertube.PlaylistItem.Companion.from(renderer: MusicTwoRowItemRenderer): Innertube.PlaylistItem? {
    val subtitleParts = renderer.subtitle?.splitBySeparator().orEmpty()
    val channel = subtitleParts
        .getOrNull(1)
        ?.firstOrNull()
        ?.let(Innertube.Info.Companion::fromBrowse)
    val songCountText = subtitleParts
        .getOrNull(2)
        ?.firstOrNull()
        ?.text
    val songCount = songCountText
        ?.takeIf {
            it.contains("song", ignoreCase = true) ||
                it.contains("track", ignoreCase = true)
        }
        ?.split(' ')
        ?.firstOrNull()
        ?.toIntOrNull()

    return Innertube.PlaylistItem(
        info = resolveBrowseInfo(renderer),
        channel = channel,
        songCount = songCount,
        thumbnail = renderer
            .thumbnailRenderer
            ?.maxResolutionOrNull()
    ).takeIf { !it.info?.endpoint?.browseId.isNullOrBlank() }
}
