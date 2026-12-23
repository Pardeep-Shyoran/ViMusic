package com.pardeepshyoran.vimusic.utils

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

enum class StatsPeriod(val label: String, val days: Int?) {
    WEEK("Week", 7),
    MONTH("Month", 30),
    ALL_TIME("All-time", null)
}

data class ListeningEvent(
    val songId: String,
    val timestampMs: Long,
    val playTimeMs: Long
)

data class SongListeningRecord(
    val songId: String,
    val title: String,
    val artistsText: String?,
    val totalPlayTimeMs: Long
)

data class RankedSongStat(
    val songId: String,
    val title: String,
    val artistsText: String?,
    val totalPlayTimeMs: Long,
    val playCount: Int
)

data class RankedArtistStat(
    val artistName: String,
    val totalPlayTimeMs: Long,
    val songCount: Int,
    val playCount: Int
)

data class ListeningStatsSummary(
    val totalPlayTimeMs: Long,
    val uniqueSongsPlayed: Int,
    val totalPlays: Int,
    val activeStreakDays: Int,
    val topSongs: List<RankedSongStat>,
    val topArtists: List<RankedArtistStat>
)

object ListeningStatsMath {
    const val MILLIS_PER_SECOND = 1_000L
    const val MILLIS_PER_MINUTE = 60L * MILLIS_PER_SECOND
    const val MILLIS_PER_HOUR = 60L * MILLIS_PER_MINUTE
    const val MILLIS_PER_DAY = 24L * MILLIS_PER_HOUR

    private val artistSplitRegex = Regex("""\s*(?:,|;|&|\bfeat\.|\bft\.)\s*""", RegexOption.IGNORE_CASE)

    fun filterEventsByPeriod(
        events: List<ListeningEvent>,
        period: StatsPeriod,
        nowMs: Long
    ): List<ListeningEvent> {
        val validEvents = events.filter { event ->
            event.songId.isNotBlank() &&
                event.playTimeMs > 0L &&
                event.timestampMs <= nowMs
        }

        val days = period.days ?: return validEvents
        val windowMs = days.toLong() * MILLIS_PER_DAY
        val cutoffMs = if (nowMs < Long.MIN_VALUE + windowMs) Long.MIN_VALUE else nowMs - windowMs

        return validEvents.filter { it.timestampMs >= cutoffMs }
    }

    fun totalListeningMs(events: List<ListeningEvent>): Long {
        var total = 0L
        for (event in events) {
            if (event.playTimeMs > 0L) {
                total += event.playTimeMs
            }
        }
        return total
    }

    fun totalListeningMsFromRecords(songs: List<SongListeningRecord>): Long {
        var total = 0L
        for (song in songs) {
            if (song.totalPlayTimeMs > 0L) {
                total += song.totalPlayTimeMs
            }
        }
        return total
    }

    fun topSongsFromEvents(
        events: List<ListeningEvent>,
        songsById: Map<String, SongListeningRecord>,
        limit: Int = 10
    ): List<RankedSongStat> {
        if (limit <= 0 || events.isEmpty()) return emptyList()

        return rankAllSongsFromEvents(events, songsById).take(limit)
    }

    private fun rankAllSongsFromEvents(
        events: List<ListeningEvent>,
        songsById: Map<String, SongListeningRecord>
    ): List<RankedSongStat> {
        val grouped = LinkedHashMap<String, Pair<Long, Int>>()
        for (event in events) {
            if (event.songId.isBlank() || event.playTimeMs <= 0L) continue
            val current = grouped[event.songId]
            if (current == null) {
                grouped[event.songId] = event.playTimeMs to 1
            } else {
                grouped[event.songId] = (current.first + event.playTimeMs) to (current.second + 1)
            }
        }

        return grouped.entries
            .map { (songId, totals) ->
                val record = songsById[songId]
                RankedSongStat(
                    songId = songId,
                    title = record?.title?.takeIf(String::isNotBlank) ?: songId,
                    artistsText = record?.artistsText,
                    totalPlayTimeMs = totals.first,
                    playCount = totals.second
                )
            }
            .sortedWith(
                compareByDescending<RankedSongStat> { it.totalPlayTimeMs }
                    .thenByDescending { it.playCount }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
                    .thenBy { it.songId }
            )
    }

    fun topSongsFromRecords(
        songs: List<SongListeningRecord>,
        limit: Int = 10
    ): List<RankedSongStat> {
        if (limit <= 0 || songs.isEmpty()) return emptyList()

        return rankAllSongsFromRecords(songs).take(limit)
    }

    private fun rankAllSongsFromRecords(songs: List<SongListeningRecord>): List<RankedSongStat> =
        songs
            .filter { it.songId.isNotBlank() && it.totalPlayTimeMs > 0L }
            .map { song ->
                RankedSongStat(
                    songId = song.songId,
                    title = song.title.ifBlank { song.songId },
                    artistsText = song.artistsText,
                    totalPlayTimeMs = song.totalPlayTimeMs,
                    playCount = 0
                )
            }
            .sortedWith(
                compareByDescending<RankedSongStat> { it.totalPlayTimeMs }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
                    .thenBy { it.songId }
            )

    fun parseArtistNames(artistsText: String?): List<String> {
        if (artistsText.isNullOrBlank()) return emptyList()
        return artistsText
            .split(artistSplitRegex)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy { it.lowercase(Locale.ROOT) }
    }

    fun topArtists(
        rankedSongs: List<RankedSongStat>,
        artistsBySongId: Map<String, List<String>> = emptyMap(),
        limit: Int = 10
    ): List<RankedArtistStat> {
        if (limit <= 0 || rankedSongs.isEmpty()) return emptyList()

        data class MutableArtistAggregate(
            val displayName: String,
            var totalPlayTimeMs: Long = 0L,
            val songIds: MutableSet<String> = HashSet(),
            var playCount: Int = 0
        )

        val aggregates = LinkedHashMap<String, MutableArtistAggregate>()

        for (song in rankedSongs) {
            if (song.totalPlayTimeMs <= 0L) continue

            val resolvedArtists = artistsBySongId[song.songId]
                ?.map(String::trim)
                ?.filter(String::isNotEmpty)
                ?.distinctBy { it.lowercase(Locale.ROOT) }
                ?.takeIf { it.isNotEmpty() }
                ?: parseArtistNames(song.artistsText)

            for (artist in resolvedArtists) {
                val key = artist.lowercase(Locale.ROOT)
                val aggregate = aggregates.getOrPut(key) { MutableArtistAggregate(displayName = artist) }
                aggregate.totalPlayTimeMs += song.totalPlayTimeMs
                aggregate.songIds.add(song.songId)
                aggregate.playCount += song.playCount
            }
        }

        return aggregates.values
            .map {
                RankedArtistStat(
                    artistName = it.displayName,
                    totalPlayTimeMs = it.totalPlayTimeMs,
                    songCount = it.songIds.size,
                    playCount = it.playCount
                )
            }
            .sortedWith(
                compareByDescending<RankedArtistStat> { it.totalPlayTimeMs }
                    .thenByDescending { it.songCount }
                    .thenByDescending { it.playCount }
                    .thenBy { it.artistName.lowercase(Locale.ROOT) }
            )
            .take(limit)
    }

    fun computeActiveStreakDays(
        events: List<ListeningEvent>,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        if (events.isEmpty()) return 0

        val activeDays = events
            .asSequence()
            .filter { it.songId.isNotBlank() && it.playTimeMs > 0L && it.timestampMs <= nowMs }
            .map { Instant.ofEpochMilli(it.timestampMs).atZone(zoneId).toLocalDate() }
            .toHashSet()

        if (activeDays.isEmpty()) return 0

        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        var cursor = when {
            today in activeDays -> today
            today.minusDays(1) in activeDays -> today.minusDays(1)
            else -> return 0
        }

        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "0m"

        val totalSeconds = millis / MILLIS_PER_SECOND
        if (totalSeconds < 60L) return "${totalSeconds}s"

        val totalMinutes = totalSeconds / 60L
        if (totalMinutes < 60L) return "${totalMinutes}m"

        val totalHours = totalMinutes / 60L
        val remainingMinutes = totalMinutes % 60L
        if (totalHours < 24L) {
            return if (remainingMinutes == 0L) "${totalHours}h" else "${totalHours}h ${remainingMinutes}m"
        }

        val days = totalHours / 24L
        val remainingHours = totalHours % 24L
        return if (remainingHours == 0L) "${days}d" else "${days}d ${remainingHours}h"
    }

    fun computeSummary(
        events: List<ListeningEvent>,
        songs: List<SongListeningRecord>,
        period: StatsPeriod,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        artistsBySongId: Map<String, List<String>> = emptyMap(),
        topLimit: Int = 10
    ): ListeningStatsSummary {
        val activeStreak = computeActiveStreakDays(events, nowMs, zoneId)
        val filteredEvents = filterEventsByPeriod(events, period, nowMs)
        val songsById = songs.associateBy { it.songId }

        val useLegacyRecordsFallback = period == StatsPeriod.ALL_TIME && filteredEvents.isEmpty()

        val allRankedSongs = if (useLegacyRecordsFallback) {
            rankAllSongsFromRecords(songs)
        } else {
            rankAllSongsFromEvents(filteredEvents, songsById)
        }

        val totalMs = if (useLegacyRecordsFallback) {
            totalListeningMsFromRecords(songs)
        } else {
            totalListeningMs(filteredEvents)
        }

        val totalPlays = if (useLegacyRecordsFallback) 0 else filteredEvents.size

        return ListeningStatsSummary(
            totalPlayTimeMs = totalMs,
            uniqueSongsPlayed = allRankedSongs.size,
            totalPlays = totalPlays,
            activeStreakDays = activeStreak,
            topSongs = allRankedSongs.take(topLimit.coerceAtLeast(0)),
            topArtists = topArtists(
                rankedSongs = allRankedSongs,
                artistsBySongId = artistsBySongId,
                limit = topLimit
            )
        )
    }
}
