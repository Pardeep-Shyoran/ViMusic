package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.ContinuationResponse
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.SearchResponse
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.models.bodies.SearchBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

internal val searchPageFieldMask =
    "contents.tabbedSearchResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents.musicShelfRenderer(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"

internal val searchContinuationFieldMask =
    "continuationContents.musicShelfContinuation(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})"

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
