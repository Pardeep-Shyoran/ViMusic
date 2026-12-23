package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SynchronizedLyricsTest {
    private val sampleSentences = listOf(
        1000L to "First line",
        2500L to "Second line",
        5000L to "Third line",
        8000L to "Fourth line"
    )

    @Test
    fun `empty sentences returns index 0 and null seek position`() {
        val empty = emptyList<Pair<Long, String>>()
        for (pos in listOf(-500L, 0L, 1000L, Long.MAX_VALUE)) {
            assertEquals("position=$pos", 0, findLyricsIndex(empty, pos))
        }
        for (index in listOf(-1, 0, 1)) {
            assertNull("index=$index", seekPositionForSentence(empty, index))
        }
    }

    @Test
    fun `findLyricsIndex handles before first, exact, between, and after last timestamps`() {
        assertEquals(0, findLyricsIndex(sampleSentences, -100L))
        assertEquals(0, findLyricsIndex(sampleSentences, 0L))
        assertEquals(0, findLyricsIndex(sampleSentences, 999L))

        assertEquals(0, findLyricsIndex(sampleSentences, 1000L))
        assertEquals(0, findLyricsIndex(sampleSentences, 2499L))

        assertEquals(1, findLyricsIndex(sampleSentences, 2500L))
        assertEquals(1, findLyricsIndex(sampleSentences, 3750L))
        assertEquals(1, findLyricsIndex(sampleSentences, 4999L))

        assertEquals(2, findLyricsIndex(sampleSentences, 5000L))
        assertEquals(2, findLyricsIndex(sampleSentences, 7999L))

        assertEquals(3, findLyricsIndex(sampleSentences, 8000L))
        assertEquals(3, findLyricsIndex(sampleSentences, 60_000L))
    }

    @Test
    fun `tap to seek round-trip invariant holds for all strictly increasing sentences`() {
        for (i in sampleSentences.indices) {
            val seekPos = seekPositionForSentence(sampleSentences, i)
            assertEquals(sampleSentences[i].first, seekPos)
            assertEquals(i, findLyricsIndex(sampleSentences, seekPos!!))
        }
    }

    @Test
    fun `duplicate timestamps resolve to last entry at that timestamp`() {
        val duplicated = listOf(
            0L to "Intro",
            2000L to "Chorus A",
            2000L to "Chorus B",
            4000L to "Verse"
        )
        assertEquals(0, findLyricsIndex(duplicated, 1999L))
        assertEquals(2, findLyricsIndex(duplicated, 2000L))
        assertEquals(2, findLyricsIndex(duplicated, 3000L))
        assertEquals(3, findLyricsIndex(duplicated, 4000L))
    }

    @Test
    fun `seekPositionForSentence clamps negative timestamps to zero and returns null out of bounds`() {
        val withNegative = listOf(
            -250L to "Pre-roll",
            0L to "Start",
            1500L to "Next"
        )
        assertEquals(0L, seekPositionForSentence(withNegative, 0))
        assertEquals(0L, seekPositionForSentence(withNegative, 1))
        assertEquals(1500L, seekPositionForSentence(withNegative, 2))

        assertNull(seekPositionForSentence(withNegative, -1))
        assertNull(seekPositionForSentence(withNegative, withNegative.size))
        assertNull(seekPositionForSentence(withNegative, 99))
    }

    @Test
    fun `SynchronizedLyrics tracks index and update returns true only on changes`() {
        var positionMs = 500L
        val lyrics = SynchronizedLyrics(sampleSentences) { positionMs }

        assertEquals(0, lyrics.index)
        assertFalse(lyrics.update())

        positionMs = 2500L
        assertTrue(lyrics.update())
        assertEquals(1, lyrics.index)
        assertFalse(lyrics.update())

        positionMs = 9000L
        assertTrue(lyrics.update())
        assertEquals(3, lyrics.index)

        // Seeking backward updates index back to the earlier sentence
        positionMs = seekPositionForSentence(sampleSentences, 0)!!
        assertTrue(lyrics.update())
        assertEquals(0, lyrics.index)
    }

    @Test
    fun `offsetMs shifts lyrics lookup and seek round-trip accurately`() {
        // Positive offset shifts lyrics earlier (shown sooner)
        assertEquals(1, findLyricsIndex(sampleSentences, positionMs = 2000L, offsetMs = 500L))
        assertEquals(2000L, seekPositionForSentence(sampleSentences, index = 1, offsetMs = 500L))

        // Negative offset shifts lyrics later (shown later)
        assertEquals(0, findLyricsIndex(sampleSentences, positionMs = 2500L, offsetMs = -500L))
        assertEquals(3000L, seekPositionForSentence(sampleSentences, index = 1, offsetMs = -500L))

        // Large positive offset clamps seek position to zero
        assertEquals(0L, seekPositionForSentence(sampleSentences, index = 0, offsetMs = 5000L))

        // Dynamic offset provider updates index cleanly
        var offsetMs = 0L
        val dynamic = SynchronizedLyrics(
            sentences = sampleSentences,
            offsetMsProvider = { offsetMs },
            positionProvider = { 2100L }
        )
        assertEquals(0, dynamic.index)
        offsetMs = 500L
        assertTrue(dynamic.update())
        assertEquals(1, dynamic.index)
    }
}
