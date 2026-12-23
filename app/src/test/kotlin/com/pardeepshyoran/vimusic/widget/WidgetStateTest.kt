package com.pardeepshyoran.vimusic.widget

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class WidgetStateTest {

    @Test
    fun `empty state exposes safe defaults and play action`() {
        val state = WidgetState.empty()

        assertFalse(state.hasTrack)
        assertFalse(state.isPlaying)
        assertNull(state.mediaId)
        assertEquals(WidgetState.DEFAULT_TITLE, state.displayTitle)
        assertEquals(WidgetState.DEFAULT_SUBTITLE, state.displayArtist)
        assertEquals(WidgetState.ACTION_PLAY, state.playPauseAction)
        assertEquals("Play", state.playPauseContentDescription)
        assertEquals(0L, state.updatedAtMs)
    }

    @Test
    fun `fromTrack produces consistent playing and paused states`() {
        val playing = WidgetState.fromTrack(
            mediaId = "dQw4w9WgXcQ",
            title = "  Never Gonna Give You Up  ",
            artist = "  Rick Astley  ",
            isPlaying = true,
            updatedAtMs = 1_700_000_000_000L
        )

        assertTrue(playing.hasTrack)
        assertTrue(playing.isPlaying)
        assertEquals("dQw4w9WgXcQ", playing.mediaId)
        assertEquals("Never Gonna Give You Up", playing.displayTitle)
        assertEquals("Rick Astley", playing.displayArtist)
        assertEquals(WidgetState.ACTION_PAUSE, playing.playPauseAction)
        assertEquals("Pause", playing.playPauseContentDescription)

        val paused = playing.copy(isPlaying = false)
        assertEquals(WidgetState.ACTION_PLAY, paused.playPauseAction)
        assertEquals("Play", paused.playPauseContentDescription)
    }

    @Test
    fun `fromTrack handles missing metadata and prevents playing without a track`() {
        val idle = WidgetState.fromTrack(
            mediaId = "   ",
            title = "",
            artist = null,
            isPlaying = true,
            updatedAtMs = 500L
        )
        assertFalse(idle.hasTrack)
        assertFalse(idle.isPlaying)
        assertNull(idle.mediaId)
        assertEquals(WidgetState.DEFAULT_TITLE, idle.displayTitle)
        assertEquals(WidgetState.DEFAULT_SUBTITLE, idle.displayArtist)

        val loadingTrack = WidgetState.fromTrack(
            mediaId = "abc123",
            title = "   ",
            artist = null,
            isPlaying = true,
            updatedAtMs = 100L
        )
        assertTrue(loadingTrack.hasTrack)
        assertTrue(loadingTrack.isPlaying)
        assertEquals(WidgetState.DEFAULT_TITLE, loadingTrack.displayTitle)
        assertEquals(WidgetState.UNKNOWN_ARTIST, loadingTrack.displayArtist)
    }

    @Test
    fun `normalized trims whitespace bounds text length and clamps negative timestamp`() {
        val longTitle = "A".repeat(WidgetState.MAX_TEXT_LENGTH + 50)
        val longArtist = "B".repeat(WidgetState.MAX_TEXT_LENGTH + 20)
        val longId = "C".repeat(WidgetState.MAX_MEDIA_ID_LENGTH + 15)

        val normalized = WidgetState(
            title = "  $longTitle  ",
            artist = "  $longArtist  ",
            isPlaying = true,
            hasTrack = false,
            mediaId = "  $longId  ",
            updatedAtMs = -42L
        ).normalized()

        assertEquals(WidgetState.MAX_TEXT_LENGTH, normalized.title.length)
        assertEquals(WidgetState.MAX_TEXT_LENGTH, normalized.artist.length)
        assertEquals(WidgetState.MAX_MEDIA_ID_LENGTH, normalized.mediaId?.length)
        assertTrue(normalized.hasTrack)
        assertTrue(normalized.isPlaying)
        assertEquals(0L, normalized.updatedAtMs)
    }

    @Test
    fun `snapshot map round-trip preserves fields and tolerates missing or mistyped values`() {
        val original = WidgetState.fromTrack(
            mediaId = "song-1",
            title = "Midnight City",
            artist = "M83",
            isPlaying = true,
            updatedAtMs = 123_456L
        )

        val restored = WidgetState.fromSnapshotMap(original.toSnapshotMap())
        assertEquals(original, restored)

        val fromIntTimestamp = WidgetState.fromSnapshotMap(
            mapOf(
                WidgetState.KEY_TITLE to "Track",
                WidgetState.KEY_ARTIST to "Artist",
                WidgetState.KEY_IS_PLAYING to "not-a-bool",
                WidgetState.KEY_HAS_TRACK to true,
                WidgetState.KEY_MEDIA_ID to 999,
                WidgetState.KEY_UPDATED_AT_MS to 42
            )
        )
        assertEquals("Track", fromIntTimestamp.title)
        assertEquals("Artist", fromIntTimestamp.artist)
        assertFalse(fromIntTimestamp.isPlaying)
        assertTrue(fromIntTimestamp.hasTrack)
        assertNull(fromIntTimestamp.mediaId)
        assertEquals(42L, fromIntTimestamp.updatedAtMs)

        assertEquals(WidgetState.empty(), WidgetState.fromSnapshotMap(emptyMap()))
    }

    @Test
    fun `saveTo and loadFrom round-trip with SharedPreferences and remove null mediaId`() {
        val fakePrefs = createInMemorySharedPreferences()

        val active = WidgetState.fromTrack(
            mediaId = "vid_42",
            title = "Blinding Lights",
            artist = "The Weeknd",
            isPlaying = true,
            updatedAtMs = 99_999L
        )
        active.saveTo(fakePrefs.preferences)

        assertTrue(fakePrefs.applyCount > 0)
        assertEquals(active, WidgetState.loadFrom(fakePrefs.preferences))

        val cleared = WidgetState.empty()
        cleared.saveTo(fakePrefs.preferences)

        assertFalse(fakePrefs.store.containsKey(WidgetState.KEY_MEDIA_ID))
        assertEquals(cleared, WidgetState.loadFrom(fakePrefs.preferences))
    }

    @Test
    fun `action and extra constants match PlayerService and MainActivity contracts`() {
        assertEquals("com.pardeepshyoran.vimusic.play", WidgetState.ACTION_PLAY)
        assertEquals("com.pardeepshyoran.vimusic.pause", WidgetState.ACTION_PAUSE)
        assertEquals("com.pardeepshyoran.vimusic.next", WidgetState.ACTION_NEXT)
        assertEquals("com.pardeepshyoran.vimusic.previous", WidgetState.ACTION_PREVIOUS)
        assertEquals("com.pardeepshyoran.vimusic.widget.ACTION_PLAYBACK", WidgetState.ACTION_WIDGET_PLAYBACK)
        assertEquals("widget_command", WidgetState.EXTRA_WIDGET_COMMAND)
        assertEquals("com.pardeepshyoran.vimusic.widget.ACTION_UPDATE", WidgetState.ACTION_WIDGET_UPDATE)
        assertEquals("expandPlayerBottomSheet", WidgetState.EXTRA_EXPAND_PLAYER)
        assertEquals("widget_artwork.png", WidgetState.ARTWORK_FILE_NAME)
        assertEquals(256, WidgetState.MAX_ARTWORK_PX)
    }

    @Test
    fun `isAllowedPlaybackCommand allows only canonical playback actions`() {
        assertTrue(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_PLAY))
        assertTrue(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_PAUSE))
        assertTrue(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_NEXT))
        assertTrue(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_PREVIOUS))

        assertFalse(WidgetState.isAllowedPlaybackCommand(null))
        assertFalse(WidgetState.isAllowedPlaybackCommand(""))
        assertFalse(WidgetState.isAllowedPlaybackCommand("   "))
        assertFalse(WidgetState.isAllowedPlaybackCommand("com.pardeepshyoran.vimusic.stop"))
        assertFalse(WidgetState.isAllowedPlaybackCommand("com.evil.play"))
        assertFalse(WidgetState.isAllowedPlaybackCommand("${WidgetState.ACTION_PLAY} "))
        assertFalse(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_PLAY.uppercase()))
        assertFalse(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_WIDGET_PLAYBACK))
        assertFalse(WidgetState.isAllowedPlaybackCommand(WidgetState.ACTION_WIDGET_UPDATE))
    }

    @Test
    fun `asPaused forces isPlaying false while preserving normalized track metadata`() {
        val playing = WidgetState(
            title = "  Starlight  ",
            artist = "  Muse  ",
            isPlaying = true,
            hasTrack = true,
            mediaId = "  track-77  ",
            updatedAtMs = 42_000L
        )

        val paused = playing.asPaused()

        assertFalse(paused.isPlaying)
        assertTrue(paused.hasTrack)
        assertEquals("Starlight", paused.title)
        assertEquals("Muse", paused.artist)
        assertEquals("track-77", paused.mediaId)
        assertEquals(42_000L, paused.updatedAtMs)
        assertEquals(WidgetState.ACTION_PLAY, paused.playPauseAction)
        assertEquals("Play", paused.playPauseContentDescription)
    }

    private class FakePrefsHandle(
        val preferences: SharedPreferences,
        val store: MutableMap<String, Any?>,
        var applyCount: Int = 0
    )

    private fun createInMemorySharedPreferences(): FakePrefsHandle {
        val store = LinkedHashMap<String, Any?>()
        lateinit var handle: FakePrefsHandle

        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "putString", "putBoolean", "putLong", "putInt", "putFloat" -> {
                    store[args!![0] as String] = args[1]
                    proxy
                }
                "remove" -> {
                    store.remove(args!![0] as String)
                    proxy
                }
                "clear" -> {
                    store.clear()
                    proxy
                }
                "apply" -> {
                    handle.applyCount++
                    Unit
                }
                "commit" -> {
                    handle.applyCount++
                    true
                }
                else -> proxy
            }
        } as SharedPreferences.Editor

        val prefs = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when (method.name) {
                "edit" -> editor
                "getString" -> store[args!![0] as String] as? String ?: args[1] as? String
                "getBoolean" -> store[args!![0] as String] as? Boolean ?: args[1] as Boolean
                "getLong" -> store[args!![0] as String] as? Long ?: args[1] as Long
                "contains" -> store.containsKey(args!![0] as String)
                "getAll" -> store.toMap()
                else -> null
            }
        } as SharedPreferences

        handle = FakePrefsHandle(preferences = prefs, store = store)
        return handle
    }
}
