package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.BrowseResponse
import com.pardeepshyoran.innertube.models.Context
import com.pardeepshyoran.innertube.models.MusicResponsiveListItemRenderer
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.models.maxResolutionOrNull
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

enum class ChartTrend {
    UP,
    DOWN,
    NEUTRAL,
    NONE,
}

data class ChartRank(
    val position: Int,
    val trend: ChartTrend = ChartTrend.NONE,
)

data class ChartsPage(
    val trendingSongs: List<Innertube.SongItem> = emptyList(),
    val playlists: List<Innertube.PlaylistItem> = emptyList(),
    val languagePlaylists: List<Innertube.PlaylistItem> = emptyList(),
    val artists: List<Innertube.ArtistItem> = emptyList(),
    val songRanks: Map<String, ChartRank> = emptyMap(),
    val artistRanks: Map<String, ChartRank> = emptyMap(),
    val trendingSongsSourceTitle: String? = null,
    val trendingSongsPlaylistId: String? = null,
) {
    fun isEmpty(): Boolean =
        trendingSongs.isEmpty() &&
            playlists.isEmpty() &&
            languagePlaylists.isEmpty() &&
            artists.isEmpty()
}

internal val chartsFieldMask =
    "contents(" +
        "singleColumnBrowseResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents.musicCarouselShelfRenderer(" +
        "header.musicCarouselShelfBasicHeaderRenderer(title,strapline)," +
        "contents(${Innertube.musicResponsiveListItemRendererMask},${Innertube.musicTwoRowItemRendererMask})" +
        ")," +
        "sectionListRenderer.contents.musicCarouselShelfRenderer(" +
        "header.musicCarouselShelfBasicHeaderRenderer(title,strapline)," +
        "contents(${Innertube.musicResponsiveListItemRendererMask},${Innertube.musicTwoRowItemRendererMask})" +
        ")" +
        ")"

internal fun buildChartsBrowseBody(countryCode: String?): BrowseBody {
    val normalizedRegion = countryCode
        ?.trim()
        ?.uppercase()
        ?.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }

    val baseContext = Context.DefaultWeb
    val context = if (normalizedRegion != null && normalizedRegion != "ZZ") {
        baseContext.copy(client = baseContext.client.copy(gl = normalizedRegion))
    } else {
        // YouTube Music rejects gl="ZZ" with HTTP 400 INVALID_ARGUMENT; Global charts
        // must keep a valid ISO country code in context.client.gl and select "ZZ" via formData.
        baseContext
    }
    val formData = normalizedRegion?.let { region ->
        BrowseBody.FormData(selectedValues = listOf(region))
    }

    return BrowseBody(
        context = context,
        browseId = "FEmusic_charts",
        formData = formData,
    )
}

suspend fun Innertube.chartsPage(countryCode: String? = null) = runCatchingNonCancellable {
    val body = buildChartsBrowseBody(countryCode)
    val response = post<BrowseBody, BrowseResponse>(
        pathOrUrl = browse,
        body = body,
        mask = chartsFieldMask,
    )

    val parsed = response.toChartsPage()
    if (parsed.trendingSongs.isNotEmpty()) {
        return@runCatchingNonCancellable parsed
    }

    // Some regions (e.g. India) only return chart playlists instead of an inline songs shelf.
    // Populate trendingSongs from the primary trending chart playlist so users get playable tracks.
    val primaryPlaylist = selectPrimaryChartPlaylist(parsed.playlists)
        ?: return@runCatchingNonCancellable parsed
    val playlistResponse = runCatchingNonCancellable {
        post<BrowseBody, BrowseResponse>(
            pathOrUrl = browse,
            body = BrowseBody(
                context = body.context,
                browseId = primaryPlaylist.key,
            ),
            mask = playlistBrowseFieldMask,
        )
    }?.getOrNull() ?: return@runCatchingNonCancellable parsed

    val (playlistSongs, playlistSongRanks) = playlistResponse.toChartPlaylistSongsAndRanks()
    if (playlistSongs.isEmpty()) {
        parsed
    } else {
        parsed.copy(
            trendingSongs = playlistSongs,
            songRanks = playlistSongRanks,
            trendingSongsSourceTitle = primaryPlaylist.info?.name,
            trendingSongsPlaylistId = primaryPlaylist.key,
        )
    }
}

private fun selectPrimaryChartPlaylist(
    playlists: List<Innertube.PlaylistItem>,
): Innertube.PlaylistItem? {
    val candidates = playlists.filter { it.key.isNotBlank() }
    return candidates.firstOrNull { it.info?.name?.contains("trending", ignoreCase = true) == true }
        ?: candidates.firstOrNull { it.info?.name?.contains("daily", ignoreCase = true) == true }
        ?: candidates.firstOrNull { it.info?.name?.contains("top", ignoreCase = true) == true }
        ?: candidates.firstOrNull()
}

internal fun BrowseResponse.toChartPlaylistSongsAndRanks(): Pair<List<Innertube.SongItem>, Map<String, ChartRank>> {
    val sectionContents = contents
        ?.twoColumnBrowseResultsRenderer
        ?.secondaryContents
        ?.sectionListRenderer
        ?.contents
        ?: contents
            ?.singleColumnBrowseResultsRenderer
            ?.tabs
            ?.firstOrNull()
            ?.tabRenderer
            ?.content
            ?.sectionListRenderer
            ?.contents
        ?: return emptyList<Innertube.SongItem>() to emptyMap()

    val shelfContents = sectionContents
        .firstNotNullOfOrNull { it.musicShelfRenderer }
        ?.contents
        .orEmpty()

    val songs = mutableListOf<Innertube.SongItem>()
    val ranks = mutableMapOf<String, ChartRank>()
    val seenKeys = mutableSetOf<String>()

    for (content in shelfContents) {
        val renderer = content.musicResponsiveListItemRenderer ?: continue
        val song = Innertube.SongItem.from(renderer) ?: continue
        if (song.key.isBlank() || !seenKeys.add(song.key)) continue
        songs += song
        val parsedRank = renderer.toChartRank()
        ranks[song.key] = parsedRank ?: ChartRank(position = songs.size, trend = ChartTrend.NONE)
    }

    return songs to ranks
}

internal fun MusicResponsiveListItemRenderer.toChartRank(): ChartRank? {
    val indexRenderer = customIndexColumn?.musicCustomIndexColumnRenderer ?: return null
    val position = indexRenderer.text
        ?.runs
        ?.firstOrNull()
        ?.text
        ?.trim()
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
        ?: return null
    val trend = when (indexRenderer.icon?.iconType) {
        "ARROW_DROP_UP" -> ChartTrend.UP
        "ARROW_DROP_DOWN" -> ChartTrend.DOWN
        "ARROW_CHART_NEUTRAL" -> ChartTrend.NEUTRAL
        else -> ChartTrend.NONE
    }
    return ChartRank(position = position, trend = trend)
}

internal fun BrowseResponse.toChartsPage(): ChartsPage {
    val sections = contents
        ?.singleColumnBrowseResultsRenderer
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        ?: contents?.sectionListRenderer?.contents
        ?: return ChartsPage()

    val songs = mutableListOf<Innertube.SongItem>()
    val songRanks = mutableMapOf<String, ChartRank>()
    val playlists = mutableListOf<Innertube.PlaylistItem>()
    val languagePlaylists = mutableListOf<Innertube.PlaylistItem>()
    val artists = mutableListOf<Innertube.ArtistItem>()
    val artistRanks = mutableMapOf<String, ChartRank>()

    for (section in sections) {
        val carousel = section.musicCarouselShelfRenderer ?: continue
        val title = carousel.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.title
            ?.text
            ?.lowercase()
            .orEmpty()
        val contentsList = carousel.contents.orEmpty()

        val looksLikeArtists = "artist" in title
        val looksLikeLanguages = "language" in title || "regional" in title
        val looksLikePlaylists =
            "chart" in title || "playlist" in title || "top 100" in title || "daily" in title || "weekly" in title

        val targetPlaylists = if (looksLikeLanguages) languagePlaylists else playlists

        for (item in contentsList) {
            item.musicResponsiveListItemRenderer?.let { renderer ->
                val browseEndpoint = renderer.navigationEndpoint?.browseEndpoint
                val isArtist = browseEndpoint?.type == "MUSIC_PAGE_TYPE_ARTIST" ||
                    (looksLikeArtists && browseEndpoint?.browseId?.startsWith("UC") == true)
                when {
                    isArtist -> Innertube.ArtistItem.from(renderer)?.let { artist ->
                        artists += artist
                        if (artist.key.isNotBlank() && artist.key !in artistRanks) {
                            renderer.toChartRank()?.let { artistRanks[artist.key] = it }
                        }
                    }
                    else -> Innertube.SongItem.from(renderer)?.let { song ->
                        songs += song
                        if (song.key.isNotBlank() && song.key !in songRanks) {
                            renderer.toChartRank()?.let { songRanks[song.key] = it }
                        }
                    }
                }
            }
            item.musicTwoRowItemRenderer?.let { renderer ->
                val endpoint = renderer.navigationEndpoint
                when {
                    endpoint?.watchEndpoint != null -> {
                        // Playable song/video card (e.g., Trending / Daily top music videos)
                        Innertube.SongItem.from(renderer)?.let(songs::add)
                    }
                    endpoint?.browseEndpoint?.type == "MUSIC_PAGE_TYPE_ARTIST" || looksLikeArtists -> {
                        Innertube.ArtistItem.from(renderer)?.let(artists::add)
                    }
                    endpoint?.browseEndpoint?.type == "MUSIC_PAGE_TYPE_PLAYLIST" ||
                        looksLikeLanguages || looksLikePlaylists -> {
                        Innertube.PlaylistItem.from(renderer)?.let(targetPlaylists::add)
                    }
                    else -> {
                        Innertube.ArtistItem.from(renderer)?.let(artists::add)
                            ?: Innertube.PlaylistItem.from(renderer)?.let(targetPlaylists::add)
                    }
                }
            }
        }
    }

    val uniqueSongs = songs.filter { it.key.isNotBlank() }.distinctBy(Innertube.Item::key)
    val uniqueArtists = artists.filter { it.key.isNotBlank() }.distinctBy(Innertube.Item::key)

    uniqueSongs.forEachIndexed { index, song ->
        songRanks.putIfAbsent(song.key, ChartRank(position = index + 1, trend = ChartTrend.NONE))
    }
    uniqueArtists.forEachIndexed { index, artist ->
        artistRanks.putIfAbsent(artist.key, ChartRank(position = index + 1, trend = ChartTrend.NONE))
    }

    return ChartsPage(
        trendingSongs = uniqueSongs,
        playlists = playlists.filter { it.key.isNotBlank() }.distinctBy(Innertube.Item::key),
        languagePlaylists = languagePlaylists.filter { it.key.isNotBlank() }.distinctBy(Innertube.Item::key),
        artists = uniqueArtists,
        songRanks = songRanks,
        artistRanks = artistRanks,
    )
}

private fun Innertube.ArtistItem.Companion.from(
    renderer: MusicResponsiveListItemRenderer,
): Innertube.ArtistItem? {
    val browseEndpoint = renderer.navigationEndpoint?.browseEndpoint ?: return null
    val browseId = browseEndpoint.browseId?.takeIf { it.isNotBlank() } ?: return null
    val name = renderer.flexColumns
        .getOrNull(0)
        ?.musicResponsiveListItemFlexColumnRenderer
        ?.text
        ?.runs
        ?.firstOrNull()
        ?.text
        ?.takeIf { it.isNotBlank() }
        ?: return null
    val subscribersText = renderer.flexColumns
        .getOrNull(1)
        ?.musicResponsiveListItemFlexColumnRenderer
        ?.text
        ?.text
        ?.takeIf { it.isNotBlank() }

    return Innertube.ArtistItem(
        info = Innertube.Info(
            name = name,
            endpoint = browseEndpoint.copy(browseId = browseId),
        ),
        subscribersCountText = subscribersText,
        thumbnail = renderer.thumbnail?.maxResolutionOrNull(),
    )
}

private fun Innertube.SongItem.Companion.from(
    renderer: com.pardeepshyoran.innertube.models.MusicTwoRowItemRenderer,
): Innertube.SongItem? {
    val watchEndpoint = renderer.navigationEndpoint?.watchEndpoint ?: return null
    if (watchEndpoint.videoId.isNullOrBlank()) return null
    val titleRun = renderer.title?.runs?.firstOrNull() ?: return null
    val titleText = titleRun.text?.takeIf { it.isNotBlank() } ?: return null
    val authors = renderer.subtitle?.splitBySeparator()?.firstOrNull()
        ?.map(Innertube.Info.Companion::fromBrowse)
        ?.takeIf { it.isNotEmpty() }

    return Innertube.SongItem(
        info = Innertube.Info(name = titleText, endpoint = watchEndpoint),
        authors = authors,
        album = null,
        durationText = null,
        thumbnail = renderer.thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.maxByOrNull {
            (it.width ?: 0) * (it.height ?: 0)
        },
    )
}
