package com.pardeepshyoran.vimusic.utils

import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.PlaylistPreview
import com.pardeepshyoran.vimusic.models.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistUtilsTest {

    private fun song(
        id: String,
        title: String,
        artistsText: String? = null,
        durationText: String? = "3:30"
    ) = Song(
        id = id,
        title = title,
        artistsText = artistsText,
        durationText = durationText,
        thumbnailUrl = null
    )

    private fun playlistPreview(id: Long, name: String, songCount: Int = 0) = PlaylistPreview(
        playlist = Playlist(id = id, name = name),
        songCount = songCount
    )

    @Test
    fun `filterSongs returns original list for blank query`() {
        val songs = listOf(
            song("1", "Get Lucky", "Daft Punk"),
            song("2", "Starlight", "Muse")
        )
        assertEquals(songs, PlaylistUtils.filterSongs(songs, ""))
        assertEquals(songs, PlaylistUtils.filterSongs(songs, "   \t  "))
    }

    @Test
    fun `filterSongs matches title and artist case-insensitively across tokens`() {
        val s1 = song("1", "Get Lucky", "Daft Punk")
        val s2 = song("2", "Starlight", "Muse")
        val s3 = song("3", "Midnight City", null)
        val songs = listOf(s1, s2, s3)

        assertEquals(listOf(s1), PlaylistUtils.filterSongs(songs, "daft"))
        assertEquals(listOf(s1), PlaylistUtils.filterSongs(songs, "GET"))
        assertEquals(listOf(s1), PlaylistUtils.filterSongs(songs, "punk lucky"))
        assertEquals(listOf(s3), PlaylistUtils.filterSongs(songs, "midnight"))
        assertTrue(PlaylistUtils.filterSongs(songs, "nonexistent").isEmpty())
    }

    @Test
    fun `filterPlaylists matches names case-insensitively`() {
        val p1 = playlistPreview(1L, "Workout Mix", 12)
        val p2 = playlistPreview(2L, "Late Night Jazz", 8)
        val playlists = listOf(p1, p2)

        assertEquals(playlists, PlaylistUtils.filterPlaylists(playlists, "  "))
        assertEquals(listOf(p2), PlaylistUtils.filterPlaylists(playlists, "jazz"))
        assertEquals(listOf(p1), PlaylistUtils.filterPlaylists(playlists, "WORK"))
        assertTrue(PlaylistUtils.filterPlaylists(playlists, "metal").isEmpty())
    }

    @Test
    fun `extractYouTubePlaylistId accepts valid YouTube and YT Music URLs`() {
        assertEquals(
            "PL1234567890_abc-XYZ",
            PlaylistUtils.extractYouTubePlaylistId("https://music.youtube.com/playlist?list=PL1234567890_abc-XYZ")
        )
        assertEquals(
            "PLabc123",
            PlaylistUtils.extractYouTubePlaylistId("  https://www.youtube.com/playlist/?list=PLabc123&si=foo  ")
        )
        assertEquals(
            "OLAK5uy_test123",
            PlaylistUtils.extractYouTubePlaylistId("https://youtube.com/watch?v=dQw4w9WgXcQ&list=OLAK5uy_test123")
        )
        assertEquals(
            "PLmobile99",
            PlaylistUtils.extractYouTubePlaylistId("http://m.youtube.com/playlist?list=PLmobile99")
        )
        assertEquals(
            "VLPLabc123",
            PlaylistUtils.toPlaylistBrowseId("https://music.youtube.com/playlist?list=PLabc123")
        )
        assertEquals(
            "VLPLabc123",
            PlaylistUtils.toPlaylistBrowseId("https://music.youtube.com/playlist?list=VLPLabc123")
        )
    }

    @Test
    fun `extractYouTubePlaylistId rejects invalid and spoofed URLs`() {
        val invalid = listOf(
            "",
            "   ",
            "not a url",
            "https://evil.com/playlist?list=PLabc123",
            "https://youtube.com.evil.com/playlist?list=PLabc123",
            "https://user@youtube.com/playlist?list=PLabc123",
            "ftp://youtube.com/playlist?list=PLabc123",
            "javascript:alert(1)",
            "https://music.youtube.com/channel/UC12345",
            "https://music.youtube.com/playlist",
            "https://music.youtube.com/playlist?list=",
            "https://music.youtube.com/playlist?list=a",
            "https://music.youtube.com/playlist?list=bad!id",
            "https://music.youtube.com/playlist?list=%ZZ"
        )
        for (url in invalid) {
            assertNull("Expected null for: $url", PlaylistUtils.extractYouTubePlaylistId(url))
            assertFalse("Expected invalid for: $url", PlaylistUtils.isValidYouTubePlaylistUrl(url))
        }
    }

    @Test
    fun `mergeSyncedSongs keeps remote order, preserves local additions, and deduplicates`() {
        val merged = PlaylistUtils.mergeSyncedSongs(
            localSongIds = listOf("local1", "a", "a", "local2", " "),
            remoteSongIds = listOf("b", "a", "c", "b", "")
        )
        assertEquals(listOf("b", "a", "c", "local1", "local2"), merged)
    }

    @Test
    fun `mergeSyncedSongs handles empty local and empty remote lists`() {
        assertEquals(
            listOf("a", "b"),
            PlaylistUtils.mergeSyncedSongs(emptyList(), listOf("a", "b"))
        )
        assertEquals(
            listOf("x", "y"),
            PlaylistUtils.mergeSyncedSongs(listOf("x", "y"), emptyList())
        )
        assertTrue(PlaylistUtils.mergeSyncedSongs(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `parseDurationSeconds handles mm-ss, hh-mm-ss, ss, and invalid values`() {
        assertEquals(225, PlaylistUtils.parseDurationSeconds("3:45"))
        assertEquals(3723, PlaylistUtils.parseDurationSeconds("1:02:03"))
        assertEquals(42, PlaylistUtils.parseDurationSeconds("42"))
        assertEquals(-1, PlaylistUtils.parseDurationSeconds(null))
        assertEquals(-1, PlaylistUtils.parseDurationSeconds(""))
        assertEquals(-1, PlaylistUtils.parseDurationSeconds("invalid"))
        assertEquals(-1, PlaylistUtils.parseDurationSeconds("-1:30"))
        assertEquals(-1, PlaylistUtils.parseDurationSeconds("1:2:3:4"))
    }

    @Test
    fun `formatM3u emits valid EXTM3U and strips newlines`() {
        val songs = listOf(
            song("abc123", "Track\nOne", "Artist\rName", "3:45"),
            song("xyz789", "Instrumental", null, null),
            song("   ", "Skipped", "Nobody", "1:00")
        )
        val expected = """
            #EXTM3U
            #PLAYLIST:My Mix
            #EXTINF:225,Artist Name - Track One
            https://music.youtube.com/watch?v=abc123
            #EXTINF:-1,Instrumental
            https://music.youtube.com/watch?v=xyz789
            
        """.trimIndent()
        assertEquals(expected, PlaylistUtils.formatM3u("My\nMix", songs))
    }

    @Test
    fun `sanitizeFileName removes invalid characters and falls back when empty`() {
        assertEquals("Road Trip Mix", PlaylistUtils.sanitizeFileName("  Road/Trip: Mix?*  "))
        assertEquals("playlist", PlaylistUtils.sanitizeFileName("///...  "))
        assertEquals("custom", PlaylistUtils.sanitizeFileName("", fallback = "custom"))
        assertEquals(80, PlaylistUtils.sanitizeFileName("a".repeat(120)).length)
    }
}
