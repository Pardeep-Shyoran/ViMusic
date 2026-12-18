package it.vfsfitvnm.vimusic.utils

import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.bodies.ContinuationBody
import it.vfsfitvnm.innertube.requests.playlistPage
import it.vfsfitvnm.innertube.utils.alignedArtistNamesAndIds
import it.vfsfitvnm.innertube.utils.plus
import it.vfsfitvnm.vimusic.models.Song

@get:OptIn(UnstableApi::class)
val Innertube.SongItem.asMediaItem: MediaItem
    get() {
        val (artistNames, artistIds) = authors.alignedArtistNamesAndIds() ?: (null to null)
        return MediaItem.Builder()
            .setMediaId(key)
            .setUri(key)
            .setCustomCacheKey(key)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(info?.name)
                    .setArtist(authors?.joinToString("") { it.name ?: "" })
                    .setAlbumTitle(album?.name)
                    .setArtworkUri(thumbnail?.url?.toUri())
                    .setExtras(
                        Bundle().apply {
                            putString("albumId", album?.endpoint?.browseId)
                            putString("durationText", durationText)
                            putStringArrayList("artistNames", artistNames?.let { it as? ArrayList<String> ?: ArrayList(it) })
                            putStringArrayList("artistIds", artistIds?.let { it as? ArrayList<String> ?: ArrayList(it) })
                        }
                    )
                    .build()
            )
            .build()
    }

@get:OptIn(UnstableApi::class)
val Innertube.VideoItem.asMediaItem: MediaItem
    get() {
        val (artistNames, artistIds) = if (isOfficialMusicVideo) {
            authors.alignedArtistNamesAndIds() ?: (null to null)
        } else {
            null to null
        }
        return MediaItem.Builder()
            .setMediaId(key)
            .setUri(key)
            .setCustomCacheKey(key)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(info?.name)
                    .setArtist(authors?.joinToString("") { it.name ?: "" })
                    .setArtworkUri(thumbnail?.url?.toUri())
                    .setExtras(
                        Bundle().apply {
                            putString("durationText", durationText)
                            putStringArrayList("artistNames", artistNames?.let { it as? ArrayList<String> ?: ArrayList(it) })
                            putStringArrayList("artistIds", artistIds?.let { it as? ArrayList<String> ?: ArrayList(it) })
                        }
                    )
                    .build()
            )
            .build()
    }

@get:OptIn(UnstableApi::class)
val Song.asMediaItem: MediaItem
    get() = MediaItem.Builder()
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistsText)
                .setArtworkUri(thumbnailUrl?.toUri())
                .setExtras(
                    Bundle().apply {
                        putString("durationText", durationText)
                    }
                )
                .build()
        )
        .setMediaId(id)
        .setUri(id)
        .setCustomCacheKey(id)
        .build()

fun String?.thumbnail(size: Int): String? {
    return when {
        this == null -> null
        startsWith("https://lh3.googleusercontent.com") ||
            startsWith("https://yt3.ggpht.com") ||
            startsWith("https://yt3.googleusercontent.com") ->
            "${substringBefore('=')}=w$size-h$size-l90-rj"
        startsWith("https://i.ytimg.com/") ||
            startsWith("https://i9.ytimg.com/") ->
            substringBefore('?')
                .replace("/default.jpg", "/hqdefault.jpg")
                .replace("/mqdefault.jpg", "/hqdefault.jpg")
        else -> this
    }
}

fun Uri?.thumbnail(size: Int): Uri? {
    return this?.toString()?.thumbnail(size)?.toUri()
}

fun formatAsDuration(millis: Long) = DateUtils.formatElapsedTime(millis / 1000).removePrefix("0")

suspend fun Result<Innertube.PlaylistOrAlbumPage>.completed(): Result<Innertube.PlaylistOrAlbumPage>? {
    var playlistPage = getOrNull() ?: return null

    while (playlistPage.songsPage?.continuation != null) {
        val continuation = playlistPage.songsPage?.continuation!!
        val otherPlaylistPageResult = Innertube.playlistPage(ContinuationBody(continuation = continuation)) ?: break

        if (otherPlaylistPageResult.isFailure) break

        otherPlaylistPageResult.getOrNull()?.let { otherSongsPage ->
            playlistPage = playlistPage.copy(songsPage = playlistPage.songsPage + otherSongsPage)
        }
    }

    return Result.success(playlistPage)
}

inline val isAtLeastAndroid6
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

inline val isAtLeastAndroid8
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

inline val isAtLeastAndroid12
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

inline val isAtLeastAndroid13
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
