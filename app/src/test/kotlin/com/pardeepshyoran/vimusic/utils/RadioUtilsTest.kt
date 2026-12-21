package com.pardeepshyoran.vimusic.utils

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioUtilsTest {
    private data class Candidate(val id: String?, val label: String)

    private fun songItem(videoId: String?, title: String = "Song $videoId"): Innertube.SongItem =
        Innertube.SongItem(
            info = Innertube.Info(
                name = title,
                endpoint = if (videoId == null) null else NavigationEndpoint.Endpoint.Watch(videoId = videoId)
            ),
            authors = null,
            album = null,
            durationText = null,
            thumbnail = null
        )

    @Test
    fun `filterUniqueSuggestions filters null, blank, currentId, queuedIds, and seenIds preserving order`() {
        val seen = mutableSetOf("already_seen")
        val batch1 = listOf(
            Candidate(null, "null"),
            Candidate("", "empty"),
            Candidate("   ", "blank"),
            Candidate("curr", "current"),
            Candidate("q1", "queued"),
            Candidate("already_seen", "seen"),
            Candidate("v1", "first v1"),
            Candidate("v2", "v2"),
            Candidate("v1", "duplicate v1"),
            Candidate("v3", "v3")
        )

        val result1 = filterUniqueSuggestions(
            candidates = batch1,
            currentId = "curr",
            queuedIds = setOf("q1", "q2"),
            seenIds = seen,
            idOf = { it.id }
        )
        assertEquals(
            listOf(
                Candidate("v1", "first v1"),
                Candidate("v2", "v2"),
                Candidate("v3", "v3")
            ),
            result1
        )

        val batch2 = listOf(
            Candidate("v2", "repeat v2"),
            Candidate("v4", "v4"),
            Candidate("v3", "repeat v3"),
            Candidate("v5", "v5")
        )
        val result2 = filterUniqueSuggestions(
            candidates = batch2,
            currentId = "curr",
            queuedIds = setOf("q1", "q2"),
            seenIds = seen,
            idOf = { it.id }
        )
        assertEquals(
            listOf(
                Candidate("v4", "v4"),
                Candidate("v5", "v5")
            ),
            result2
        )
    }

    @Test
    fun `filterUniqueSongItems handles null or empty lists and filters invalid or duplicate videoIds`() {
        assertEquals(emptyList<Innertube.SongItem>(), filterUniqueSongItems(null))
        assertEquals(emptyList<Innertube.SongItem>(), filterUniqueSongItems(emptyList()))

        val noWatchVideoId = Innertube.SongItem(
            info = Innertube.Info("NoVideoId", NavigationEndpoint.Endpoint.Watch(videoId = null)),
            authors = null,
            album = null,
            durationText = null,
            thumbnail = null
        )

        val seen = mutableSetOf("s_seen")
        val batch1 = listOf(
            songItem(null, "no endpoint"),
            noWatchVideoId,
            songItem("  ", "blank"),
            songItem("curr", "current"),
            songItem("queued", "queued"),
            songItem("s_seen", "already seen"),
            songItem("id1", "Track 1"),
            songItem("id2", "Track 2"),
            songItem("id1", "Track 1 dup")
        )

        val filtered1 = filterUniqueSongItems(
            items = batch1,
            currentId = "curr",
            queuedIds = setOf("queued"),
            seenIds = seen
        )
        assertEquals(listOf("id1", "id2"), filtered1.map { it.info?.endpoint?.videoId })
        assertEquals(listOf("Track 1", "Track 2"), filtered1.map { it.info?.name })

        val batch2 = listOf(
            songItem("id2", "Track 2 repeat"),
            songItem("id3", "Track 3")
        )
        val filtered2 = filterUniqueSongItems(
            items = batch2,
            currentId = "curr",
            queuedIds = setOf("queued"),
            seenIds = seen
        )
        assertEquals(listOf("id3"), filtered2.map { it.info?.endpoint?.videoId })
    }

    @Test
    fun `shouldTriggerAutoRadio evaluates all guards and remaining threshold`() {
        val cases = listOf(
            // autoQueueEnabled, hasActiveRadio, isRadioJobActive, count, index, expected
            listOf(false, false, false, 3, 2, false),
            listOf(true, true, false, 3, 2, false),
            listOf(true, false, true, 3, 2, false),
            listOf(true, false, false, 0, 0, false),
            listOf(true, false, false, 3, -1, false),
            listOf(true, false, false, 10, 6, false), // 10 - 6 = 4 > 3
            listOf(true, false, false, 10, 7, true),  // 10 - 7 = 3 <= 3
            listOf(true, false, false, 10, 9, true),  // 10 - 9 = 1 <= 3
            listOf(true, false, false, 1, 0, true)    // 1 - 0 = 1 <= 3
        )

        for (case in cases) {
            val enabled = case[0] as Boolean
            val hasRadio = case[1] as Boolean
            val jobActive = case[2] as Boolean
            val count = case[3] as Int
            val index = case[4] as Int
            val expected = case[5] as Boolean

            assertEquals(
                "case=$case",
                expected,
                shouldTriggerAutoRadio(
                    autoQueueEnabled = enabled,
                    hasActiveRadio = hasRadio,
                    isRadioJobActive = jobActive,
                    mediaItemCount = count,
                    currentMediaItemIndex = index
                )
            )
        }

        assertFalse(
            shouldTriggerAutoRadio(
                autoQueueEnabled = true,
                hasActiveRadio = false,
                isRadioJobActive = false,
                mediaItemCount = 5,
                currentMediaItemIndex = 2,
                thresholdRemaining = 2 // 5 - 2 = 3 > 2
            )
        )
        assertTrue(
            shouldTriggerAutoRadio(
                autoQueueEnabled = true,
                hasActiveRadio = false,
                isRadioJobActive = false,
                mediaItemCount = 5,
                currentMediaItemIndex = 3,
                thresholdRemaining = 2 // 5 - 3 = 2 <= 2
            )
        )
    }

    @Test
    fun `selectAutoRadioSeedId picks last non-blank id or falls back to current index`() {
        assertNull(selectAutoRadioSeedId(emptyList(), 0))
        assertNull(selectAutoRadioSeedId(listOf("", "   "), 0))
        assertNull(selectAutoRadioSeedId(listOf("a", ""), 1))
        assertNull(selectAutoRadioSeedId(listOf("a", ""), 5))

        assertEquals("c", selectAutoRadioSeedId(listOf("a", "b", "c"), 0))
        assertEquals("b", selectAutoRadioSeedId(listOf("a", "b", "  "), 1))
        assertEquals("a", selectAutoRadioSeedId(listOf("a", ""), 0))
    }
}
