package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.NextResponse
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.lyrics(body: NextBody): Result<String?>? = runCatchingNonCancellable {
    val nextResponse = post<NextBody, NextResponse>(
        pathOrUrl = next,
        body = body,
        mask = "contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer.watchNextTabbedResultsRenderer.tabs.tabRenderer(endpoint,title)",
    )

    val browseId = nextResponse.findTabBrowseId(
        pageType = "MUSIC_PAGE_TYPE_TRACK_LYRICS",
        fallbackTitle = "Lyrics",
        fallbackBrowseIdPrefix = "MPLY",
    ) ?: return@runCatchingNonCancellable null

    val response = post<BrowseBody, BrowseResponse>(
        pathOrUrl = browse,
        body = BrowseBody(browseId = browseId),
        mask = "contents.sectionListRenderer.contents.musicDescriptionShelfRenderer.description",
    )

    response.toLyricsText()
}

internal fun BrowseResponse.toLyricsText(): String? =
    contents
        ?.sectionListRenderer
        ?.contents
        ?.firstOrNull()
        ?.musicDescriptionShelfRenderer
        ?.description
        ?.text
