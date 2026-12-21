package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.ContinuationResponse
import com.pardeepshyoran.innertube.models.GridRenderer
import com.pardeepshyoran.innertube.models.MusicResponsiveListItemRenderer
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.MusicTwoRowItemRenderer
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun <T : Innertube.Item> Innertube.itemsPage(
    body: BrowseBody,
    fromMusicResponsiveListItemRenderer: (MusicResponsiveListItemRenderer) -> T? = { null },
    fromMusicTwoRowItemRenderer: (MusicTwoRowItemRenderer) -> T? = { null },
) = runCatchingNonCancellable {
    val response = post<BrowseBody, BrowseResponse>(
        pathOrUrl = browse,
        body = body,
    )

    response.toItemsPage(
        fromMusicResponsiveListItemRenderer = fromMusicResponsiveListItemRenderer,
        fromMusicTwoRowItemRenderer = fromMusicTwoRowItemRenderer,
    )
}

suspend fun <T : Innertube.Item> Innertube.itemsPage(
    body: ContinuationBody,
    fromMusicResponsiveListItemRenderer: (MusicResponsiveListItemRenderer) -> T? = { null },
    fromMusicTwoRowItemRenderer: (MusicTwoRowItemRenderer) -> T? = { null },
) = runCatchingNonCancellable {
    val response = post<ContinuationBody, ContinuationResponse>(
        pathOrUrl = browse,
        body = body,
    )

    response.toItemsPage(
        fromMusicResponsiveListItemRenderer = fromMusicResponsiveListItemRenderer,
        fromMusicTwoRowItemRenderer = fromMusicTwoRowItemRenderer,
    )
}

internal fun <T : Innertube.Item> BrowseResponse.toItemsPage(
    fromMusicResponsiveListItemRenderer: (MusicResponsiveListItemRenderer) -> T? = { null },
    fromMusicTwoRowItemRenderer: (MusicTwoRowItemRenderer) -> T? = { null },
): Innertube.ItemsPage<T>? {
    val sectionContents = contents
        ?.singleColumnBrowseResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        ?: contents
            ?.twoColumnBrowseResultsRenderer
            ?.secondaryContents
            ?.sectionListRenderer
            ?.contents

    return itemsPageFromMusicShelRendererOrGridRenderer(
        musicShelfRenderer = sectionContents?.firstNotNullOfOrNull { it.musicShelfRenderer },
        gridRenderer = sectionContents?.firstNotNullOfOrNull { it.gridRenderer },
        fromMusicResponsiveListItemRenderer = fromMusicResponsiveListItemRenderer,
        fromMusicTwoRowItemRenderer = fromMusicTwoRowItemRenderer,
    )
}

internal fun <T : Innertube.Item> ContinuationResponse.toItemsPage(
    fromMusicResponsiveListItemRenderer: (MusicResponsiveListItemRenderer) -> T? = { null },
    fromMusicTwoRowItemRenderer: (MusicTwoRowItemRenderer) -> T? = { null },
): Innertube.ItemsPage<T>? {
    val musicShelfRenderer = continuationContents?.musicShelfContinuation
        ?: onResponseReceivedActions
            ?.flatMap { it.appendContinuationItemsAction?.continuationItems ?: emptyList() }
            ?.takeIf { it.isNotEmpty() }
            ?.let { continuationItems ->
                MusicShelfRenderer(
                    bottomEndpoint = null,
                    contents = continuationItems,
                    continuations = null,
                    title = null,
                )
            }

    return itemsPageFromMusicShelRendererOrGridRenderer(
        musicShelfRenderer = musicShelfRenderer,
        gridRenderer = null,
        fromMusicResponsiveListItemRenderer = fromMusicResponsiveListItemRenderer,
        fromMusicTwoRowItemRenderer = fromMusicTwoRowItemRenderer,
    )
}

private fun <T : Innertube.Item> itemsPageFromMusicShelRendererOrGridRenderer(
    musicShelfRenderer: MusicShelfRenderer?,
    gridRenderer: GridRenderer?,
    fromMusicResponsiveListItemRenderer: (MusicResponsiveListItemRenderer) -> T?,
    fromMusicTwoRowItemRenderer: (MusicTwoRowItemRenderer) -> T?,
): Innertube.ItemsPage<T>? {
    return if (musicShelfRenderer != null) {
        Innertube.ItemsPage(
            continuation = musicShelfRenderer.continuationToken,
            items = musicShelfRenderer
                .contents
                ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
                ?.mapNotNull(fromMusicResponsiveListItemRenderer)
        )
    } else if (gridRenderer != null) {
        Innertube.ItemsPage(
            continuation = null,
            items = gridRenderer
                .items
                ?.mapNotNull(GridRenderer.Item::musicTwoRowItemRenderer)
                ?.mapNotNull(fromMusicTwoRowItemRenderer)
        )
    } else {
        null
    }
}
