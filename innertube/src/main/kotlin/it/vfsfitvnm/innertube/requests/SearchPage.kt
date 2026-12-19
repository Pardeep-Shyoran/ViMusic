package it.vfsfitvnm.innertube.requests

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.ContinuationResponse
import it.vfsfitvnm.innertube.models.MusicShelfRenderer
import it.vfsfitvnm.innertube.models.SearchResponse
import it.vfsfitvnm.innertube.models.bodies.ContinuationBody
import it.vfsfitvnm.innertube.models.bodies.SearchBody
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable

internal val searchPageFieldMask =
    "contents.tabbedSearchResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents.musicShelfRenderer(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))"

internal val searchContinuationFieldMask =
    "continuationContents.musicShelfContinuation(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))"

suspend fun <T : Innertube.Item> Innertube.searchPage(
    body: SearchBody,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
) = runCatchingNonCancellable {
    val response = post<SearchBody, SearchResponse>(
        pathOrUrl = search,
        body = body,
        mask = searchPageFieldMask,
    )

    response.toItemsPage(fromMusicShelfRendererContent)
}

suspend fun <T : Innertube.Item> Innertube.searchPage(
    body: ContinuationBody,
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
) = runCatchingNonCancellable {
    val response = post<ContinuationBody, ContinuationResponse>(
        pathOrUrl = search,
        body = body,
        mask = searchContinuationFieldMask,
    )

    response.toSearchItemsPage(fromMusicShelfRendererContent)
}

internal fun <T : Innertube.Item> SearchResponse.toItemsPage(
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
): Innertube.ItemsPage<T>? =
    contents
        ?.tabbedSearchResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        ?.firstNotNullOfOrNull { it.musicShelfRenderer }
        ?.toItemsPage(fromMusicShelfRendererContent)

internal fun <T : Innertube.Item> ContinuationResponse.toSearchItemsPage(
    fromMusicShelfRendererContent: (MusicShelfRenderer.Content) -> T?
): Innertube.ItemsPage<T>? =
    continuationContents
        ?.musicShelfContinuation
        ?.toItemsPage(fromMusicShelfRendererContent)

private fun <T : Innertube.Item> MusicShelfRenderer?.toItemsPage(mapper: (MusicShelfRenderer.Content) -> T?) =
    Innertube.ItemsPage(
        items = this
            ?.contents
            ?.mapNotNull(mapper),
        continuation = this?.continuationToken,
    )
