package it.vfsfitvnm.innertube.requests

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.ContinuationResponse
import it.vfsfitvnm.innertube.models.NavigationEndpoint
import it.vfsfitvnm.innertube.models.NextResponse
import it.vfsfitvnm.innertube.models.bodies.ContinuationBody
import it.vfsfitvnm.innertube.models.bodies.NextBody
import it.vfsfitvnm.innertube.utils.from
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.nextPage(body: NextBody): Result<Innertube.NextPage>? =
    runCatchingNonCancellable {
        val response = post<NextBody, NextResponse>(
            pathOrUrl = next,
            body = body,
            mask = "contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer.watchNextTabbedResultsRenderer.tabs.tabRenderer.content.musicQueueRenderer.content.playlistPanelRenderer(continuations,contents(automixPreviewVideoRenderer,$playlistPanelVideoRendererMask))",
        )

        val playlistPanelRenderer = response.extractPlaylistPanelRenderer()

        if (body.playlistId == null) {
            val endpoint = playlistPanelRenderer.extractAutomixEndpoint()
            if (endpoint != null && !endpoint.playlistId.isNullOrBlank()) {
                return nextPage(
                    body.copy(
                        playlistId = endpoint.playlistId,
                        params = endpoint.params
                    )
                )
            }
        }

        response.toNextPage(body)
    }

internal fun NextResponse.extractPlaylistPanelRenderer(): NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer? =
    contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs
        ?.getOrNull(0)
        ?.tabRenderer
        ?.content
        ?.musicQueueRenderer
        ?.content
        ?.playlistPanelRenderer

internal fun NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer?.extractAutomixEndpoint():
    NavigationEndpoint.Endpoint.WatchPlaylist? =
    this?.contents
        ?.lastOrNull()
        ?.automixPreviewVideoRenderer
        ?.content
        ?.automixPlaylistVideoRenderer
        ?.navigationEndpoint
        ?.watchPlaylistEndpoint
        ?.takeIf { !it.playlistId.isNullOrBlank() }

internal fun NextResponse.toNextPage(body: NextBody): Innertube.NextPage =
    Innertube.NextPage(
        playlistId = body.playlistId,
        playlistSetVideoId = body.playlistSetVideoId,
        params = body.params,
        itemsPage = extractPlaylistPanelRenderer()?.toSongsPage()
    )

suspend fun Innertube.nextPage(body: ContinuationBody) = runCatchingNonCancellable {
    val response = post<ContinuationBody, ContinuationResponse>(
        pathOrUrl = next,
        body = body,
        mask = "continuationContents.playlistPanelContinuation(continuations,contents.$playlistPanelVideoRendererMask)",
    )

    response
        .continuationContents
        ?.playlistPanelContinuation
        ?.toSongsPage()
}

private fun NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer?.toSongsPage() =
    Innertube.ItemsPage(
        items = this
            ?.contents
            ?.mapNotNull(NextResponse.MusicQueueRenderer.Content.PlaylistPanelRenderer.Content::playlistPanelVideoRenderer)
            ?.mapNotNull(Innertube.SongItem::from),
        continuation = this
            ?.continuations
            ?.firstOrNull()
            ?.nextContinuationData
            ?.continuation
    )
