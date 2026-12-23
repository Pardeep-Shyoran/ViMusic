package com.pardeepshyoran.vimusic.utils

import com.pardeepshyoran.vimusic.models.PlaylistPreview
import com.pardeepshyoran.vimusic.models.Song
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.util.Locale

object PlaylistUtils {
    private val ALLOWED_YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com"
    )

    private val ALLOWED_PLAYLIST_PATHS = setOf(
        "/playlist",
        "/watch"
    )

    private val PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{2,}$")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val INVALID_FILE_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")

    /**
     * Filters [songs] by [query] using case-insensitive multi-token matching
     * across song title and artists text.
     */
    fun filterSongs(songs: List<Song>, query: String): List<Song> {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        if (normalizedQuery.isEmpty()) return songs

        val tokens = normalizedQuery.split(WHITESPACE_REGEX).filter(String::isNotEmpty)
        return songs.filter { song ->
            val title = song.title.lowercase(Locale.ROOT)
            val artists = song.artistsText.orEmpty().lowercase(Locale.ROOT)
            tokens.all { token -> title.contains(token) || artists.contains(token) }
        }
    }

    /**
     * Filters [playlists] by [query] using case-insensitive substring matching
     * on the playlist name.
     */
    fun filterPlaylists(playlists: List<PlaylistPreview>, query: String): List<PlaylistPreview> {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        if (normalizedQuery.isEmpty()) return playlists

        return playlists.filter { preview ->
            preview.playlist.name.lowercase(Locale.ROOT).contains(normalizedQuery)
        }
    }

    /**
     * Extracts and validates the `list` query parameter from a YouTube or YouTube Music
     * playlist or watch URL. Returns null for invalid, malformed, or non-YouTube URLs.
     */
    fun extractYouTubePlaylistId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return null
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.userInfo != null) return null

        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host !in ALLOWED_YOUTUBE_HOSTS) return null

        val path = uri.rawPath?.trimEnd('/').orEmpty()
        if (path !in ALLOWED_PLAYLIST_PATHS) return null

        val rawQuery = uri.rawQuery ?: return null
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val parts = pair.split('=', limit = 2)
            if (parts.size != 2) continue

            val key = decodeQueryComponent(parts[0]) ?: continue
            if (key != "list") continue

            val value = decodeQueryComponent(parts[1])?.trim() ?: return null
            return value.takeIf { PLAYLIST_ID_REGEX.matches(it) }
        }

        return null
    }

    /**
     * Returns true if [input] is a valid YouTube or YouTube Music URL containing a playlist ID.
     */
    fun isValidYouTubePlaylistUrl(input: String): Boolean =
        extractYouTubePlaylistId(input) != null

    /**
     * Converts a YouTube playlist URL into an Innertube browseId prefixed with `VL`.
     */
    fun toPlaylistBrowseId(input: String): String? {
        val playlistId = extractYouTubePlaylistId(input) ?: return null
        return if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
    }

    /**
     * Merges [remoteSongIds] and [localSongIds] so remote order is kept first,
     * duplicates are removed, and local-only additions are preserved at the end.
     */
    fun mergeSyncedSongs(
        localSongIds: List<String>,
        remoteSongIds: List<String>
    ): List<String> {
        val merged = ArrayList<String>(remoteSongIds.size + localSongIds.size)
        val seen = HashSet<String>(remoteSongIds.size + localSongIds.size)

        for (id in remoteSongIds) {
            if (id.isNotBlank() && seen.add(id)) {
                merged.add(id)
            }
        }

        for (id in localSongIds) {
            if (id.isNotBlank() && seen.add(id)) {
                merged.add(id)
            }
        }

        return merged
    }

    /**
     * Parses a duration string like `"3:45"` or `"1:02:03"` into whole seconds.
     * Returns `-1` when missing or unparseable.
     */
    fun parseDurationSeconds(durationText: String?): Int {
        val cleaned = durationText?.trim()?.takeIf { it.isNotEmpty() } ?: return -1
        val parts = cleaned.split(':').map { it.toIntOrNull() ?: return -1 }
        if (parts.any { it < 0 }) return -1

        return when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> -1
        }
    }

    /**
     * Formats [songs] into an extended M3U (`#EXTM3U`) playlist string.
     */
    fun formatM3u(playlistName: String, songs: List<Song>): String {
        val builder = StringBuilder()
        builder.append("#EXTM3U\n")

        val safePlaylistName = sanitizeSingleLine(playlistName)
        if (safePlaylistName.isNotEmpty()) {
            builder.append("#PLAYLIST:").append(safePlaylistName).append('\n')
        }

        for (song in songs) {
            val safeId = sanitizeSingleLine(song.id)
            if (safeId.isEmpty()) continue

            val durationSeconds = parseDurationSeconds(song.durationText)
            val safeTitle = sanitizeSingleLine(song.title).ifEmpty { safeId }
            val safeArtist = sanitizeSingleLine(song.artistsText.orEmpty())
            val displayTitle = if (safeArtist.isNotEmpty()) "$safeArtist - $safeTitle" else safeTitle

            builder.append("#EXTINF:")
                .append(durationSeconds)
                .append(',')
                .append(displayTitle)
                .append('\n')
                .append("https://music.youtube.com/watch?v=")
                .append(safeId)
                .append('\n')
        }

        return builder.toString()
    }

    /**
     * Sanitizes a playlist title into a safe base filename for document export.
     */
    fun sanitizeFileName(name: String, fallback: String = "playlist"): String {
        val sanitized = INVALID_FILE_CHARS_REGEX
            .replace(name, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim(' ', '.', '_')
            .take(80)
            .trim(' ', '.', '_')
        return sanitized.ifEmpty { fallback }
    }

    private fun sanitizeSingleLine(value: String): String =
        value.replace("\r", " ").replace("\n", " ").trim()

    private fun decodeQueryComponent(value: String): String? = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        null
    }
}
