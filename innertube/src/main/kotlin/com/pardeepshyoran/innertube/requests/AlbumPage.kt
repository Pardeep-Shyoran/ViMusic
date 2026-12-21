package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable
import okhttp3.HttpUrl.Companion.toHttpUrl

private val ALBUM_BASE_URL = "https://music.youtube.com".toHttpUrl()

suspend fun Innertube.albumPage(body: BrowseBody): Result<Innertube.PlaylistOrAlbumPage>? =
    albumPage(body = body, fetchPlaylistPage = ::playlistPage)

internal suspend fun albumPage(
    body: BrowseBody,
    fetchPlaylistPage: suspend (BrowseBody) -> Result<Innertube.PlaylistOrAlbumPage>?,
): Result<Innertube.PlaylistOrAlbumPage>? {
    val baseResult = fetchPlaylistPage(body) ?: return null
    return runCatchingNonCancellable {
        val initialAlbum = baseResult.getOrThrow()
        val playlistId = extractPlaylistIdFromAlbumUrl(initialAlbum.url)
        val album = if (playlistId != null) {
            val playlistResult = fetchPlaylistPage(BrowseBody(browseId = "VL$playlistId")) ?: return null
            if (playlistResult.isFailure) {
                if (initialAlbum.songsPage?.items.isNullOrEmpty()) {
                    playlistResult.exceptionOrNull()?.let { throw it }
                }
                initialAlbum
            } else {
                val playlist = playlistResult.getOrThrow()
                if (!playlist.songsPage?.items.isNullOrEmpty()) {
                    initialAlbum.copy(songsPage = playlist.songsPage)
                } else {
                    initialAlbum
                }
            }
        } else {
            initialAlbum
        }

        if (album.songsPage == null || (album.title == null && album.songsPage.items.isNullOrEmpty())) {
            throw IllegalStateException("Album ${body.browseId} returned unusable metadata and songs")
        }

        val albumInfo = Innertube.Info(
            name = album.title,
            endpoint = NavigationEndpoint.Endpoint.Browse(
                browseId = body.browseId,
                params = body.params
            )
        )

        album.copy(
            songsPage = album.songsPage.copy(
                items = album.songsPage.items?.map { song ->
                    song.copy(
                        authors = song.authors ?: album.authors,
                        album = albumInfo,
                        thumbnail = album.thumbnail ?: song.thumbnail
                    )
                }
            )
        )
    }
}

internal fun extractPlaylistIdFromAlbumUrl(url: String?): String? {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatchingNonCancellable {
        ALBUM_BASE_URL.resolve(raw)?.queryParameter("list")?.takeIf { it.isNotBlank() }
    }?.getOrNull()
}
