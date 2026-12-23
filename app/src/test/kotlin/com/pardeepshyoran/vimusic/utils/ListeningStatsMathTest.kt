package com.pardeepshyoran.vimusic.utils

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsMathTest {
    private val utc: ZoneId = ZoneId.of("UTC")

    private fun epochAt(date: LocalDate, hour: Int = 12, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(utc).toInstant().toEpochMilli()

    private val baseDate: LocalDate = LocalDate.of(2026, 12, 21)
    private val nowMs: Long = epochAt(baseDate, hour = 18, minute = 0)

    private val sampleSongs = listOf(
        SongListeningRecord("s1", "Midnight City", "M83", 600_000L),
        SongListeningRecord("s2", "Starlight", "Muse", 420_000L),
        SongListeningRecord("s3", "Instant Crush", "Daft Punk, Julian Casablancas", 300_000L),
        SongListeningRecord("s4", "Nightcall", "Kavinsky & Lovefoxxx", 240_000L),
        SongListeningRecord("s5", "Zero Play", "Nobody", 0L)
    )

    @Test
    fun `filterEventsByPeriod respects week, month, and all-time windows and drops invalid entries`() {
        val events = listOf(
            ListeningEvent("s1", nowMs - 1_000L, 120_000L),
            ListeningEvent("s1", nowMs - 7L * ListeningStatsMath.MILLIS_PER_DAY, 60_000L), // exact boundary
            ListeningEvent("s2", nowMs - 7L * ListeningStatsMath.MILLIS_PER_DAY - 1L, 60_000L), // just outside week
            ListeningEvent("s3", nowMs - 30L * ListeningStatsMath.MILLIS_PER_DAY, 90_000L), // exact month boundary
            ListeningEvent("s4", nowMs - 45L * ListeningStatsMath.MILLIS_PER_DAY, 150_000L), // all-time only
            ListeningEvent("s1", nowMs + 60_000L, 100_000L), // future timestamp dropped
            ListeningEvent("s1", nowMs - 10_000L, 0L), // zero playTime dropped
            ListeningEvent("s1", nowMs - 10_000L, -5_000L), // negative playTime dropped
            ListeningEvent("   ", nowMs - 10_000L, 50_000L) // blank songId dropped
        )

        val week = ListeningStatsMath.filterEventsByPeriod(events, StatsPeriod.WEEK, nowMs)
        assertEquals(2, week.size)

        val month = ListeningStatsMath.filterEventsByPeriod(events, StatsPeriod.MONTH, nowMs)
        assertEquals(4, month.size)

        val allTime = ListeningStatsMath.filterEventsByPeriod(events, StatsPeriod.ALL_TIME, nowMs)
        assertEquals(5, allTime.size)
    }

    @Test
    fun `totalListeningMs sums only positive durations`() {
        val events = listOf(
            ListeningEvent("s1", nowMs, 120_000L),
            ListeningEvent("s2", nowMs, -30_000L),
            ListeningEvent("s3", nowMs, 0L),
            ListeningEvent("s4", nowMs, 180_000L)
        )
        assertEquals(300_000L, ListeningStatsMath.totalListeningMs(events))
        assertEquals(0L, ListeningStatsMath.totalListeningMs(emptyList()))
    }

    @Test
    fun `topSongsFromEvents aggregates plays, attaches metadata, tie-breaks deterministically, and respects limit`() {
        val songsById = listOf(
            SongListeningRecord("a", "Beta", "Artist A", 0L),
            SongListeningRecord("b", "alpha", "Artist B", 0L),
            SongListeningRecord("c", "Gamma", "Artist C", 0L)
        ).associateBy { it.songId }

        val events = listOf(
            ListeningEvent("a", nowMs - 1000L, 100_000L),
            ListeningEvent("b", nowMs - 2000L, 60_000L),
            ListeningEvent("b", nowMs - 3000L, 40_000L), // same total 100_000L, higher playCount (2 vs 1)
            ListeningEvent("c", nowMs - 4000L, 250_000L),
            ListeningEvent("missing", nowMs - 5000L, 50_000L)
        )

        val top = ListeningStatsMath.topSongsFromEvents(events, songsById, limit = 3)
        assertEquals(listOf("c", "b", "a"), top.map { it.songId })
        assertEquals(250_000L, top[0].totalPlayTimeMs)
        assertEquals(1, top[0].playCount)
        assertEquals(2, top[1].playCount)

        val topAll = ListeningStatsMath.topSongsFromEvents(events, songsById, limit = 10)
        assertEquals("missing", topAll.last().songId)
        assertEquals("missing", topAll.last().title)

        assertTrue(ListeningStatsMath.topSongsFromEvents(events, songsById, limit = 0).isEmpty())
    }

    @Test
    fun `topSongsFromRecords filters zero playTime and sorts descending`() {
        val top = ListeningStatsMath.topSongsFromRecords(sampleSongs, limit = 2)
        assertEquals(listOf("s1", "s2"), top.map { it.songId })
        assertEquals(0, top[0].playCount)
        assertTrue(ListeningStatsMath.topSongsFromRecords(sampleSongs, limit = -1).isEmpty())
    }

    @Test
    fun `parseArtistNames handles separators and deduplicates case-insensitively`() {
        assertEquals(
            listOf("Daft Punk", "Julian Casablancas"),
            ListeningStatsMath.parseArtistNames("Daft Punk, Julian Casablancas")
        )
        assertEquals(
            listOf("Artist A", "Artist B", "Artist C"),
            ListeningStatsMath.parseArtistNames("Artist A & Artist B feat. Artist C")
        )
        assertEquals(
            listOf("M83"),
            ListeningStatsMath.parseArtistNames("M83, m83")
        )
        assertTrue(ListeningStatsMath.parseArtistNames(null).isEmpty())
        assertTrue(ListeningStatsMath.parseArtistNames("   ").isEmpty())
    }

    @Test
    fun `topArtists prefers mapped artists and falls back to parsed artistsText`() {
        val rankedSongs = listOf(
            RankedSongStat("s1", "Track 1", "Simon & Garfunkel", 300_000L, 3),
            RankedSongStat("s2", "Track 2", "Daft Punk, Pharrell", 200_000L, 2),
            RankedSongStat("s3", "Track 3", "daft punk feat. Nile Rodgers", 100_000L, 1)
        )
        val artistsBySongId = mapOf(
            "s1" to listOf("Simon & Garfunkel")
        )

        val top = ListeningStatsMath.topArtists(rankedSongs, artistsBySongId, limit = 10)
        // Simon & Garfunkel: 300k (1 song), Daft Punk: 300k (2 songs) -> Daft Punk wins tie on songCount
        assertEquals("Daft Punk", top[0].artistName)
        assertEquals(300_000L, top[0].totalPlayTimeMs)
        assertEquals(2, top[0].songCount)
        assertEquals(3, top[0].playCount)

        assertEquals("Simon & Garfunkel", top[1].artistName)
        assertEquals(300_000L, top[1].totalPlayTimeMs)
        assertEquals(1, top[1].songCount)
    }

    @Test
    fun `computeActiveStreakDays handles today, yesterday grace, gaps, duplicates, and DST`() {
        assertEquals(0, ListeningStatsMath.computeActiveStreakDays(emptyList(), nowMs, utc))

        // Consecutive days ending today with duplicate events on same day
        val endingToday = listOf(
            ListeningEvent("s1", epochAt(baseDate, 9), 60_000L),
            ListeningEvent("s2", epochAt(baseDate, 14), 60_000L),
            ListeningEvent("s1", epochAt(baseDate.minusDays(1), 22), 60_000L),
            ListeningEvent("s1", epochAt(baseDate.minusDays(2), 8), 60_000L),
            ListeningEvent("s1", epochAt(baseDate.minusDays(4), 12), 60_000L) // gap on -3
        )
        assertEquals(3, ListeningStatsMath.computeActiveStreakDays(endingToday, nowMs, utc))

        // Ended yesterday still counts as active streak
        val endingYesterday = listOf(
            ListeningEvent("s1", epochAt(baseDate.minusDays(1), 20), 60_000L),
            ListeningEvent("s1", epochAt(baseDate.minusDays(2), 12), 60_000L)
        )
        assertEquals(2, ListeningStatsMath.computeActiveStreakDays(endingYesterday, nowMs, utc))

        // Ended two days ago -> streak broken
        val broken = listOf(
            ListeningEvent("s1", epochAt(baseDate.minusDays(2), 20), 60_000L),
            ListeningEvent("s1", epochAt(baseDate.minusDays(3), 12), 60_000L)
        )
        assertEquals(0, ListeningStatsMath.computeActiveStreakDays(broken, nowMs, utc))

        // DST spring-forward boundary in America/New_York (2026-03-08)
        val ny = ZoneId.of("America/New_York")
        val dstDay = LocalDate.of(2026, 3, 9)
        val dstNow = dstDay.atTime(12, 0).atZone(ny).toInstant().toEpochMilli()
        val dstEvents = listOf(
            ListeningEvent("s1", dstDay.atTime(1, 0).atZone(ny).toInstant().toEpochMilli(), 60_000L),
            ListeningEvent("s1", dstDay.minusDays(1).atTime(23, 0).atZone(ny).toInstant().toEpochMilli(), 60_000L),
            ListeningEvent("s1", dstDay.minusDays(2).atTime(23, 0).atZone(ny).toInstant().toEpochMilli(), 60_000L)
        )
        assertEquals(3, ListeningStatsMath.computeActiveStreakDays(dstEvents, dstNow, ny))
    }

    @Test
    fun `formatDuration formats edge cases and multi-unit durations`() {
        assertEquals("0m", ListeningStatsMath.formatDuration(-5_000L))
        assertEquals("0m", ListeningStatsMath.formatDuration(0L))
        assertEquals("45s", ListeningStatsMath.formatDuration(45_000L))
        assertEquals("1m", ListeningStatsMath.formatDuration(60_000L))
        assertEquals("23m", ListeningStatsMath.formatDuration(23 * 60_000L))
        assertEquals("1h", ListeningStatsMath.formatDuration(60 * 60_000L))
        assertEquals("2h 15m", ListeningStatsMath.formatDuration((2 * 60 + 15) * 60_000L))
        assertEquals("1d", ListeningStatsMath.formatDuration(24 * 60 * 60_000L))
        assertEquals("1d 4h", ListeningStatsMath.formatDuration(28 * 60 * 60_000L))
    }

    @Test
    fun `computeSummary uses legacy Song records on ALL_TIME when no events exist and keeps streak across periods`() {
        val allTimeFallback = ListeningStatsMath.computeSummary(
            events = emptyList(),
            songs = sampleSongs,
            period = StatsPeriod.ALL_TIME,
            nowMs = nowMs,
            zoneId = utc
        )
        assertEquals(1_560_000L, allTimeFallback.totalPlayTimeMs)
        assertEquals(4, allTimeFallback.uniqueSongsPlayed)
        assertEquals(0, allTimeFallback.totalPlays)
        assertEquals(0, allTimeFallback.activeStreakDays)
        assertEquals("s1", allTimeFallback.topSongs.first().songId)

        val weekEmpty = ListeningStatsMath.computeSummary(
            events = emptyList(),
            songs = sampleSongs,
            period = StatsPeriod.WEEK,
            nowMs = nowMs,
            zoneId = utc
        )
        assertEquals(0L, weekEmpty.totalPlayTimeMs)
        assertEquals(0, weekEmpty.uniqueSongsPlayed)
        assertTrue(weekEmpty.topSongs.isEmpty())

        // Streak spans 10 days even when period is WEEK
        val events = (0L..9L).map { daysAgo ->
            ListeningEvent("s1", epochAt(baseDate.minusDays(daysAgo), 12), 100_000L)
        }
        val weekWithLongStreak = ListeningStatsMath.computeSummary(
            events = events,
            songs = sampleSongs,
            period = StatsPeriod.WEEK,
            nowMs = nowMs,
            zoneId = utc
        )
        assertEquals(10, weekWithLongStreak.activeStreakDays)
        assertEquals(7, weekWithLongStreak.totalPlays) // daysAgo 0..6 (daysAgo 7 at 12:00 is 7d6h before 18:00)
        assertEquals(700_000L, weekWithLongStreak.totalPlayTimeMs)
    }

    @Test
    fun `computeSummary aggregates topArtists from songs beyond topLimit`() {
        val songs = (1..12).map { index ->
            val artist = if (index <= 10) "Artist $index" else "Shared Artist"
            SongListeningRecord("s$index", "Song $index", artist, 100_000L)
        }
        val events = (1..12).map { index ->
            val playTime = if (index <= 10) 100_000L else 95_000L
            ListeningEvent("s$index", nowMs - index * 1000L, playTime)
        }

        val summary = ListeningStatsMath.computeSummary(
            events = events,
            songs = songs,
            period = StatsPeriod.WEEK,
            nowMs = nowMs,
            zoneId = utc,
            topLimit = 10
        )
        // Shared Artist has s11 (95k) + s12 (95k) = 190k, even though neither song is in top 10
        assertEquals(10, summary.topSongs.size)
        assertEquals("Shared Artist", summary.topArtists.first().artistName)
        assertEquals(190_000L, summary.topArtists.first().totalPlayTimeMs)
        assertEquals(2, summary.topArtists.first().songCount)
    }
}
