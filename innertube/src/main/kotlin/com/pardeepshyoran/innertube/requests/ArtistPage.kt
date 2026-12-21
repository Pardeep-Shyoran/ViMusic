package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.MusicCarouselShelfRenderer
import com.pardeepshyoran.innertube.models.MusicShelfRenderer
import com.pardeepshyoran.innertube.models.SectionListRenderer
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.maxResolutionOrNull
import com.pardeepshyoran.innertube.utils.findSectionByTitle
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.artistPage(body: BrowseBody): Result<Innertube.ArtistPage>? =
    runCatchingNonCancellable {
        val response = post<BrowseBody, BrowseResponse>(
            pathOrUrl = browse,
            body = body,
            mask = "contents,header",
        )

        response.toArtistPage()
    }

internal fun BrowseResponse.toArtistPage(): Innertube.ArtistPage {
    val sectionListRenderer = contents
        ?.singleColumnBrowseResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?: contents
            ?.twoColumnBrowseResultsRenderer
            ?.secondaryContents
            ?.sectionListRenderer

    fun findSectionByTitle(text: String): SectionListRenderer.Content? =
        sectionListRenderer?.findSectionByTitle(text)

    val songsSection = (findSectionByTitle("Top songs") ?: findSectionByTitle("Songs"))
        ?.musicShelfRenderer
    val albumsSection = findSectionByTitle("Albums")?.musicCarouselShelfRenderer
    val singlesSection = (findSectionByTitle("Singles & EPs") ?: findSectionByTitle("Singles"))
        ?.musicCarouselShelfRenderer

    val immersiveHeader = header?.musicImmersiveHeaderRenderer
    val responsiveHeader = header?.musicResponsiveHeaderRenderer
        ?: contents
            ?.twoColumnBrowseResultsRenderer
            ?.tabs
            ?.firstOrNull()
            ?.tabRenderer
            ?.content
            ?.sectionListRenderer
            ?.contents
            ?.firstOrNull()
            ?.musicResponsiveHeaderRenderer

    return Innertube.ArtistPage(
        name = immersiveHeader?.title?.text ?: responsiveHeader?.title?.text,
        description = immersiveHeader?.description?.text,
        thumbnail = (immersiveHeader?.foregroundThumbnail
            ?: immersiveHeader?.thumbnail
            ?: responsiveHeader?.thumbnail)
            ?.maxResolutionOrNull(),
        shuffleEndpoint = immersiveHeader
            ?.playButton
            ?.buttonRenderer
            ?.navigationEndpoint
            ?.watchEndpoint,
        radioEndpoint = immersiveHeader
            ?.startRadioButton
            ?.buttonRenderer
            ?.navigationEndpoint
            ?.watchEndpoint,
        songs = songsSection
            ?.contents
            ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
            ?.mapNotNull(Innertube.SongItem::from),
        songsEndpoint = songsSection
            ?.bottomEndpoint
            ?.browseEndpoint,
        albums = albumsSection
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.AlbumItem::from),
        albumsEndpoint = albumsSection
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.moreContentButton
            ?.buttonRenderer
            ?.navigationEndpoint
            ?.browseEndpoint,
        singles = singlesSection
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.AlbumItem::from),
        singlesEndpoint = singlesSection
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.moreContentButton
            ?.buttonRenderer
            ?.navigationEndpoint
            ?.browseEndpoint,
    )
}
