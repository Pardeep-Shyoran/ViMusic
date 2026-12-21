package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.ContinuationResponse
import com.pardeepshyoran.innertube.models.MusicCarouselShelfRenderer
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.Runs
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.models.maxResolutionOrNull
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

private val yearPattern = Regex("\\d{4}")

internal val playlistBrowseFieldMask =
    "contents(" +
        "singleColumnBrowseResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents(" +
        "musicPlaylistShelfRenderer(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))," +
        "musicShelfRenderer(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})," +
        "musicCarouselShelfRenderer.contents.${Innertube.musicTwoRowItemRendererMask}" +
        ")," +
        "twoColumnBrowseResultsRenderer(" +
        "tabs.tabRenderer.content.sectionListRenderer.contents(" +
        "musicResponsiveHeaderRenderer(title,subtitle,secondSubtitle,straplineTextOne,thumbnail)," +
        "musicEditablePlaylistDetailHeaderRenderer.header.musicResponsiveHeaderRenderer(title,subtitle,secondSubtitle,straplineTextOne,thumbnail)" +
        ")," +
        "secondaryContents.sectionListRenderer.contents(" +
        "musicPlaylistShelfRenderer(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))," +
        "musicShelfRenderer(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})," +
        "musicCarouselShelfRenderer.contents.${Innertube.musicTwoRowItemRendererMask}" +
        ")" +
        ")" +
        ")," +
        "header.musicDetailHeaderRenderer(title,subtitle,thumbnail)," +
        "microformat"

internal val playlistContinuationFieldMask =
    "continuationContents(" +
        "musicPlaylistShelfContinuation(continuations,contents(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer))," +
        "musicShelfContinuation(continuations,contents.${Innertube.musicResponsiveListItemRendererMask})" +
        ")," +
        "onResponseReceivedActions.appendContinuationItemsAction.continuationItems(${Innertube.musicResponsiveListItemRendererMask},continuationItemRenderer)"

suspend fun Innertube.playlistPage(body: BrowseBody) = runCatchingNonCancellable {
    val response = post<BrowseBody, BrowseResponse>(
        pathOrUrl = browse,
        body = body,
        mask = playlistBrowseFieldMask,
    )

    response.toPlaylistOrAlbumPage()
}

suspend fun Innertube.playlistPage(body: ContinuationBody) = runCatchingNonCancellable {
    val response = post<ContinuationBody, ContinuationResponse>(
        pathOrUrl = browse,
        body = body,
        mask = playlistContinuationFieldMask,
    )

    response.toPlaylistSongsPage()
}

internal fun BrowseResponse.toPlaylistOrAlbumPage(): Innertube.PlaylistOrAlbumPage {
    val twoColumnHeaderContent = contents
        ?.twoColumnBrowseResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        ?.firstOrNull()

    val musicResponsiveHeaderRenderer = twoColumnHeaderContent
        ?.musicResponsiveHeaderRenderer
        ?: twoColumnHeaderContent
            ?.musicEditablePlaylistDetailHeaderRenderer
            ?.header
            ?.musicResponsiveHeaderRenderer
        ?: header?.musicResponsiveHeaderRenderer

    val musicDetailHeaderRenderer = header
        ?.musicDetailHeaderRenderer
        ?: twoColumnHeaderContent?.musicDetailHeaderRenderer
        ?: twoColumnHeaderContent
            ?.musicEditablePlaylistDetailHeaderRenderer
            ?.header
            ?.musicDetailHeaderRenderer

    val sectionListRendererContents = contents
        ?.twoColumnBrowseResultsRenderer
        ?.secondaryContents
        ?.sectionListRenderer
        ?.contents
        ?: contents
            ?.singleColumnBrowseResultsRenderer
            ?.tabs
            ?.firstOrNull()
            ?.tabRenderer
            ?.content
            ?.sectionListRenderer
            ?.contents

    val musicShelfRenderer = sectionListRendererContents
        ?.firstNotNullOfOrNull { it.musicShelfRenderer }

    val musicCarouselShelfRenderer = sectionListRendererContents
        ?.firstNotNullOfOrNull { it.musicCarouselShelfRenderer }

    val (authors, year) = extractHeaderAuthorsAndYear(
        responsiveHeader = musicResponsiveHeaderRenderer,
        detailHeader = musicDetailHeaderRenderer,
    )

    return Innertube.PlaylistOrAlbumPage(
        title = musicResponsiveHeaderRenderer?.title?.text ?: musicDetailHeaderRenderer?.title?.text,
        thumbnail = (musicResponsiveHeaderRenderer?.thumbnail ?: musicDetailHeaderRenderer?.thumbnail)
            ?.maxResolutionOrNull(),
        authors = authors,
        year = year,
        url = microformat?.microformatDataRenderer?.urlCanonical,
        songsPage = musicShelfRenderer?.toSongsPage(),
        otherVersions = musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.AlbumItem::from)
    )
}

private fun List<Runs.Run>.toBrowseInfos(): List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>> =
    map(Innertube.Info.Companion::fromBrowse)

private fun extractHeaderAuthorsAndYear(
    responsiveHeader: BrowseResponse.Header.MusicResponsiveHeaderRenderer?,
    detailHeader: BrowseResponse.Header.MusicDetailHeaderRenderer?,
): Pair<List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>?, String?> {
    if (responsiveHeader != null) {
        val straplineRuns = responsiveHeader.straplineTextOne?.runs?.takeIf { it.isNotEmpty() }
        val subtitleParts = responsiveHeader.subtitle?.splitBySeparator()

        if (straplineRuns != null) {
            val authors = straplineRuns.toBrowseInfos()
            val year = subtitleParts?.takeIf { it.size > 1 }?.lastOrNull()?.firstOrNull()?.text
            return authors to year
        }

        if (subtitleParts != null) {
            return when {
                subtitleParts.size >= 3 -> {
                    val authors = subtitleParts[1].toBrowseInfos()
                    val year = subtitleParts.lastOrNull()?.firstOrNull()?.text
                    authors to year
                }
                subtitleParts.size == 2 -> {
                    val secondSegment = subtitleParts[1]
                    val secondText = secondSegment.firstOrNull()?.text
                    val hasEndpoint = secondSegment.any { it.navigationEndpoint != null }
                    if (!hasEndpoint && secondText != null && yearPattern.matches(secondText)) {
                        null to secondText
                    } else {
                        secondSegment.toBrowseInfos() to null
                    }
                }
                else -> null to null
            }
        }
    }

    val subtitleParts = detailHeader?.subtitle?.splitBySeparator()
    val authors = subtitleParts?.getOrNull(1)?.toBrowseInfos()
    val year = subtitleParts?.getOrNull(2)?.firstOrNull()?.text
    return authors to year
}

internal fun ContinuationResponse.toPlaylistSongsPage(): Innertube.ItemsPage<Innertube.SongItem>? {
    continuationContents?.musicShelfContinuation?.let {
        return it.toSongsPage()
    }

    val continuationItems = onResponseReceivedActions
        ?.flatMap { it.appendContinuationItemsAction?.continuationItems ?: emptyList() }
        ?.takeIf { it.isNotEmpty() }
        ?: return null

    return MusicShelfRenderer(
        bottomEndpoint = null,
        contents = continuationItems,
        continuations = null,
        title = null,
    ).toSongsPage()
}

internal fun MusicShelfRenderer?.toSongsPage() =
    Innertube.ItemsPage(
        items = this
            ?.contents
            ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
            ?.mapNotNull(Innertube.SongItem::from),
        continuation = this?.continuationToken
    )
