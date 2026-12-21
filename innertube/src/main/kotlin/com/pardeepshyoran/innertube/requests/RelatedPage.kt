package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.MusicCarouselShelfRenderer
import com.pardeepshyoran.innertube.models.NextResponse
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.utils.findSectionByTitle
import com.pardeepshyoran.innertube.utils.findSectionsByStrapline
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.relatedPage(body: NextBody) = runCatchingNonCancellable {
    val nextResponse = post<NextBody, NextResponse>(
        pathOrUrl = next,
        body = body,
        mask = "contents.singleColumnMusicWatchNextResultsRenderer.tabbedRenderer.watchNextTabbedResultsRenderer.tabs.tabRenderer(endpoint,title)",
    )

    val browseId = nextResponse.findTabBrowseId(
        pageType = "MUSIC_PAGE_TYPE_TRACK_RELATED",
        fallbackTitle = "Related",
        fallbackBrowseIdPrefix = "MPTR",
    ) ?: return@runCatchingNonCancellable null

    val response = post<BrowseBody, BrowseResponse>(
        pathOrUrl = browse,
        body = BrowseBody(browseId = browseId),
        mask = "contents.sectionListRenderer.contents.musicCarouselShelfRenderer(header.musicCarouselShelfBasicHeaderRenderer(title,strapline),contents($musicResponsiveListItemRendererMask,$musicTwoRowItemRendererMask))",
    )

    response.toRelatedPage()
}

/**
 * Selects a watch-next tab browseId semantically by page type first, falling back to title and
 * browseId prefix when endpoint metadata is omitted.
 */
internal fun NextResponse.findTabBrowseId(
    pageType: String,
    fallbackTitle: String,
    fallbackBrowseIdPrefix: String,
): String? {
    val tabRenderers = contents
        ?.singleColumnMusicWatchNextResultsRenderer
        ?.tabbedRenderer
        ?.watchNextTabbedResultsRenderer
        ?.tabs
        ?.mapNotNull { it.tabRenderer }
        ?.filter { !it.endpoint?.browseEndpoint?.browseId.isNullOrBlank() }
        ?: return null

    val matchedTab = tabRenderers.firstOrNull {
        it.endpoint?.browseEndpoint?.type == pageType
    } ?: tabRenderers.firstOrNull {
        it.title.equals(fallbackTitle, ignoreCase = true)
    } ?: tabRenderers.firstOrNull {
        it.endpoint?.browseEndpoint?.browseId?.startsWith(fallbackBrowseIdPrefix) == true
    }

    return matchedTab?.endpoint?.browseEndpoint?.browseId
}

internal fun BrowseResponse.toRelatedPage(): Innertube.RelatedPage {
    val sectionListRenderer = contents?.sectionListRenderer

    val songs = (sectionListRenderer
        ?.findSectionByTitle("You might also like")
        ?.takeIf { !it.musicCarouselShelfRenderer?.contents.isNullOrEmpty() }
        ?: sectionListRenderer?.findSectionByTitle("Other performances"))
        ?.musicCarouselShelfRenderer
        ?.contents
        ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicResponsiveListItemRenderer)
        ?.mapNotNull(Innertube.SongItem::from)

    val albums = sectionListRenderer
        ?.findSectionsByStrapline("MORE FROM")
        ?.flatMap { section ->
            section.musicCarouselShelfRenderer
                ?.contents
                ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
                ?.mapNotNull(Innertube.AlbumItem::from)
                .orEmpty()
        }
        ?.distinctBy(Innertube.Item::key)
        ?.takeIf { it.isNotEmpty() }

    return Innertube.RelatedPage(
        songs = songs,
        playlists = sectionListRenderer
            ?.findSectionByTitle("Recommended playlists")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.PlaylistItem::from)
            ?.sortedByDescending { it.channel?.name == "YouTube Music" },
        albums = albums,
        artists = sectionListRenderer
            ?.findSectionByTitle("Similar artists")
            ?.musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.ArtistItem::from),
    )
}

fun Innertube.RelatedPage.isComplete(): Boolean =
    !songs.isNullOrEmpty() &&
        !playlists.isNullOrEmpty() &&
        !albums.isNullOrEmpty() &&
        !artists.isNullOrEmpty()

fun Innertube.RelatedPage.mergeMissingFrom(fallback: Innertube.RelatedPage): Innertube.RelatedPage =
    Innertube.RelatedPage(
        songs = songs?.takeIf { it.isNotEmpty() } ?: fallback.songs,
        playlists = playlists?.takeIf { it.isNotEmpty() } ?: fallback.playlists,
        albums = albums?.takeIf { it.isNotEmpty() } ?: fallback.albums,
        artists = artists?.takeIf { it.isNotEmpty() } ?: fallback.artists,
    )
