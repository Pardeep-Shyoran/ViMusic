package it.vfsfitvnm.innertube.requests

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.BrowseResponse
import it.vfsfitvnm.innertube.models.NextResponse
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.models.bodies.NextBody
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable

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
