package com.pardeepshyoran.vimusic.utils

import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.requests.playlistPage
import com.pardeepshyoran.innertube.utils.alignedArtistNamesAndIds
import com.pardeepshyoran.innertube.utils.plus
import com.pardeepshyoran.vimusic.models.Song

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
    if (this == null) return null

    val normalized = when {
        startsWith("//") -> "https:$this"
        startsWith("http://", ignoreCase = true) -> "https://${substring(7)}"
        else -> this
    }

    val queryIndex = normalized.indexOf('?')
    val base = if (queryIndex >= 0) normalized.substring(0, queryIndex) else normalized
    val query = if (queryIndex >= 0) normalized.substring(queryIndex) else ""

    return when {
        normalized.startsWith("https://lh3.googleusercontent.com/") ||
            normalized.startsWith("https://yt3.ggpht.com/") ||
            normalized.startsWith("https://yt3.googleusercontent.com/") -> {
            val lastSlash = base.lastIndexOf('/')
            if (lastSlash > "https://".length) {
                val segment = base.substring(lastSlash + 1)
                val resizedBase = "${base.substring(0, lastSlash + 1)}${segment.substringBefore('=')}=w$size-h$size-l90-rj"
                "$resizedBase$query"
            } else {
                normalized
            }
        }
        normalized.startsWith("https://i.ytimg.com/") ||
            normalized.startsWith("https://i9.ytimg.com/") ->
            base
                .replace("/default.jpg", "/hqdefault.jpg")
                .replace("/mqdefault.jpg", "/hqdefault.jpg")
        else -> normalized
    }
}

fun Uri?.thumbnail(size: Int): Uri? {
    return this?.toString()?.thumbnail(size)?.toUri()
}

fun formatAsDuration(millis: Long) = DateUtils.formatElapsedTime(millis / 1000).removePrefix("0")

private const val MAX_PLAYLIST_CONTINUATION_PAGES = 50

suspend fun Result<Innertube.PlaylistOrAlbumPage>.completed(): Result<Innertube.PlaylistOrAlbumPage>? =
    completed(maxPages = MAX_PLAYLIST_CONTINUATION_PAGES) { continuation ->
        Innertube.playlistPage(ContinuationBody(continuation = continuation))
    }

internal suspend fun Result<Innertube.PlaylistOrAlbumPage>.completed(
    maxPages: Int = MAX_PLAYLIST_CONTINUATION_PAGES,
    fetchContinuation: suspend (String) -> Result<Innertube.ItemsPage<Innertube.SongItem>?>?
): Result<Innertube.PlaylistOrAlbumPage>? {
    var playlistPage = getOrNull() ?: return null
    val seenContinuations = HashSet<String>()
    var pagesFetched = 0

    while (pagesFetched < maxPages) {
        val continuation = playlistPage.songsPage?.continuation ?: break
        if (!seenContinuations.add(continuation)) break

        val otherPlaylistPageResult = fetchContinuation(continuation) ?: break
        if (otherPlaylistPageResult.isFailure) break

        val otherSongsPage = otherPlaylistPageResult.getOrNull() ?: break
        pagesFetched++

        val nextContinuation = otherSongsPage.continuation
        val isDuplicateContinuation = nextContinuation == continuation ||
            (nextContinuation != null && nextContinuation in seenContinuations)

        playlistPage = playlistPage.copy(
            songsPage = (playlistPage.songsPage + otherSongsPage).let { merged ->
                if (isDuplicateContinuation) merged.copy(continuation = null) else merged
            }
        )

        if (isDuplicateContinuation) break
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
