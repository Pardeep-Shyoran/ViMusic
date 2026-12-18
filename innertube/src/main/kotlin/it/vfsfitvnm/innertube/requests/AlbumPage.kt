package it.vfsfitvnm.innertube.requests

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.NavigationEndpoint
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable
import okhttp3.HttpUrl.Companion.toHttpUrl

private val ALBUM_BASE_URL = "https://music.youtube.com".toHttpUrl()

suspend fun Innertube.albumPage(body: BrowseBody): Result<Innertube.PlaylistOrAlbumPage>? {
    val baseResult = playlistPage(body) ?: return null
    return runCatchingNonCancellable {
        val initialAlbum = baseResult.getOrThrow()
        val playlistId = extractPlaylistIdFromAlbumUrl(initialAlbum.url)
        val album = playlistId?.let { id ->
            playlistPage(BrowseBody(browseId = "VL$id"))
                ?.getOrNull()
                ?.takeIf { !it.songsPage?.items.isNullOrEmpty() }
                ?.let { playlist ->
                    initialAlbum.copy(songsPage = playlist.songsPage)
                }
        } ?: initialAlbum

        val albumInfo = Innertube.Info(
            name = album.title,
            endpoint = NavigationEndpoint.Endpoint.Browse(
                browseId = body.browseId,
                params = body.params
            )
        )

        album.copy(
            songsPage = album.songsPage?.copy(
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
