package com.pardeepshyoran.vimusic.ui.screens.home

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.requests.ChartsPage
import com.pardeepshyoran.innertube.requests.chartsPage
import com.pardeepshyoran.innertube.requests.isComplete
import com.pardeepshyoran.innertube.requests.mergeMissingFrom
import com.pardeepshyoran.innertube.requests.relatedPage
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.ShimmerHost
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.PullToRefreshContainer
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextPlaceholder
import com.pardeepshyoran.vimusic.ui.items.AlbumItem
import com.pardeepshyoran.vimusic.ui.items.AlbumItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.ArtistItem
import com.pardeepshyoran.vimusic.ui.items.ArtistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.PlaylistItem
import com.pardeepshyoran.vimusic.ui.items.PlaylistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.SnapLayoutInfoProvider
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.toast
import com.pardeepshyoran.vimusic.utils.trendingRegionKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun QuickPicks(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onStatsClick: () -> Unit,
    onTrendingClick: () -> Unit = {},
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val windowInsets = LocalPlayerAwareWindowInsets.current

    var trending by persist<Song?>("home/trending")
    var recentlyPlayed by persist<List<Song>>("home/recentlyPlayed", emptyList())

    var relatedPageResult by persist<Result<Innertube.RelatedPage?>?>(tag = "home/relatedPageResult")
    var trendingChartsResult by persist<Result<ChartsPage?>?>(tag = "home/trendingCharts")
    var lastTrendingRegion by persist<String?>("home/trendingChartsRegion")

    val trendingRegion by rememberPreference(trendingRegionKey, "AUTO")

    var retryCount by remember {
        mutableStateOf(0)
    }
    var isRefreshingRelated by remember {
        mutableStateOf(false)
    }
    var isRefreshingTrending by remember {
        mutableStateOf(false)
    }
    var refreshFailed by remember {
        mutableStateOf(false)
    }
    val isRefreshing = isRefreshingRelated || isRefreshingTrending

    LaunchedEffect(isRefreshing) {
        if (!isRefreshing && refreshFailed) {
            refreshFailed = false
            context.toast("Couldn't refresh")
        }
    }

    LaunchedEffect(trendingRegion, retryCount) {
        val isManualRefresh = isRefreshingTrending
        if (!isManualRefresh && retryCount == 0 && lastTrendingRegion == trendingRegion &&
            trendingChartsResult?.getOrNull()?.isEmpty() == false
        ) {
            return@LaunchedEffect
        }
        try {
            val gl = resolveTrendingCountryCode(trendingRegion)
            val freshCharts = withContext(Dispatchers.IO) {
                Innertube.chartsPage(countryCode = gl)
            }
            if (freshCharts?.getOrNull()?.isEmpty() == false) {
                trendingChartsResult = freshCharts
                lastTrendingRegion = trendingRegion
            } else if (trendingChartsResult?.getOrNull()?.isEmpty() != false) {
                trendingChartsResult = freshCharts
                lastTrendingRegion = trendingRegion
            } else if (isManualRefresh) {
                refreshFailed = true
            }
        } finally {
            isRefreshingTrending = false
        }
    }

    LaunchedEffect(Unit) {
        Database.songsByRowIdDesc()
            .distinctUntilChanged()
            .collect { songs ->
                recentlyPlayed = songs
                    .distinctBy(Song::id)
                    .take(MAX_RECENTLY_PLAYED_ITEMS)
            }
    }

    LaunchedEffect(retryCount) {
        Database.trendingSongs(limit = 5).distinctUntilChanged().collect { songs ->
            val primarySong = songs.firstOrNull()
            val isManualRefresh = isRefreshingRelated
            val hasCachedRelated = relatedPageResult?.getOrNull()?.takeUnless(Innertube.RelatedPage::isEmpty) != null
            try {
                if (!hasCachedRelated || trending?.id != primarySong?.id || isManualRefresh) {
                    val freshResult = withContext(Dispatchers.IO) {
                        val candidateIds = (songs.map(Song::id) + DEFAULT_RELATED_SEED_VIDEO_ID)
                            .filter(String::isNotBlank)
                            .distinct()

                        var merged: Innertube.RelatedPage? = null
                        var lastFailure: Throwable? = null

                        for (videoId in candidateIds) {
                            currentCoroutineContext().ensureActive()
                            val result = Innertube.relatedPage(NextBody(videoId = videoId)) ?: run {
                                currentCoroutineContext().ensureActive()
                                continue
                            }
                            result.onSuccess { page ->
                                if (page != null && !page.isEmpty()) {
                                    merged = merged?.mergeMissingFrom(page) ?: page
                                }
                            }.onFailure { error ->
                                lastFailure = error
                            }

                            if (merged?.isComplete() == true) {
                                break
                            }
                        }

                        val failure = lastFailure
                        when {
                            merged != null -> Result.success(merged)
                            failure != null -> Result.failure(failure)
                            else -> Result.success(null)
                        }
                    }

                    if (freshResult.getOrNull()?.takeUnless(Innertube.RelatedPage::isEmpty) != null) {
                        relatedPageResult = freshResult
                    } else if (!hasCachedRelated) {
                        relatedPageResult = freshResult
                    } else if (isManualRefresh) {
                        refreshFailed = true
                    }
                }
                trending = primarySong
            } finally {
                isRefreshingRelated = false
            }
        }
    }

    val songThumbnailSizeDp = Dimensions.thumbnails.song
    val songThumbnailSizePx = songThumbnailSizeDp.px
    val albumThumbnailSizeDp = 108.dp
    val albumThumbnailSizePx = albumThumbnailSizeDp.px
    val artistThumbnailSizeDp = 92.dp
    val artistThumbnailSizePx = artistThumbnailSizeDp.px
    val playlistThumbnailSizeDp = 108.dp
    val playlistThumbnailSizePx = playlistThumbnailSizeDp.px

    val scrollState = rememberScrollState()
    val quickPicksLazyGridState = rememberLazyGridState()

    val endPaddingValues = windowInsets.only(WindowInsetsSides.End).asPaddingValues()

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)
        .padding(endPaddingValues)

    BoxWithConstraints {
        val quickPicksLazyGridItemWidthFactor = if (isLandscape && maxWidth * 0.475f >= 320.dp) {
            0.475f
        } else {
            0.9f
        }

        val snapLayoutInfoProvider = remember(quickPicksLazyGridState) {
            SnapLayoutInfoProvider(
                lazyGridState = quickPicksLazyGridState,
                positionInLayout = { layoutSize, itemSize ->
                    (layoutSize * quickPicksLazyGridItemWidthFactor / 2f - itemSize / 2f)
                }
            )
        }

        val itemInHorizontalGridWidth = maxWidth * quickPicksLazyGridItemWidthFactor

        PullToRefreshContainer(
            isRefreshing = isRefreshing,
            onRefresh = {
                refreshFailed = false
                isRefreshingRelated = true
                isRefreshingTrending = true
                retryCount++
            },
            indicatorPaddingTop = windowInsets.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
        ) {
        Column(
            modifier = Modifier
                .background(colorPalette.background0)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    windowInsets
                        .only(WindowInsetsSides.Vertical)
                        .asPaddingValues()
                )
        ) {
            Header(
                title = "Quick picks",
                modifier = Modifier
                    .padding(endPaddingValues)
            ) {
                HeaderIconButton(
                    onClick = onStatsClick,
                    icon = R.drawable.bar_chart,
                    color = colorPalette.text,
                    contentDescription = "Listening stats"
                )
            }

            relatedPageResult?.getOrNull()?.takeUnless(Innertube.RelatedPage::isEmpty)?.let { related ->
                val deduplicatedSongs = remember(related.songs, trending) {
                    related.songs
                        ?.dropLast(if (trending == null) 0 else 1)
                        ?.filter { it.key.isNotBlank() }
                        ?.distinctBy(Innertube.Item::key)
                        .orEmpty()
                }

                LazyHorizontalGrid(
                    state = quickPicksLazyGridState,
                    rows = GridCells.Fixed(4),
                    flingBehavior = rememberSnapFlingBehavior(snapLayoutInfoProvider),
                    contentPadding = endPaddingValues,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((songThumbnailSizeDp + Dimensions.itemsVerticalPadding * 2) * 4)
                ) {
                    trending?.let { song ->
                        item {
                            SongItem(
                                song = song,
                                thumbnailSizePx = songThumbnailSizePx,
                                thumbnailSizeDp = songThumbnailSizeDp,
                                trailingContent = {
                                    Image(
                                        painter = painterResource(R.drawable.star),
                                        contentDescription = null,
                                        colorFilter = ColorFilter.tint(colorPalette.accent),
                                        modifier = Modifier
                                            .size(16.dp)
                                    )
                                },
                                modifier = Modifier
                                    .combinedClickable(
                                        onLongClick = {
                                            menuState.display {
                                                NonQueuedMediaItemMenu(
                                                    onDismiss = menuState::hide,
                                                    mediaItem = song.asMediaItem,
                                                    onRemoveFromQuickPicks = {
                                                        query {
                                                            Database.clearEventsFor(song.id)
                                                        }
                                                    }
                                                )
                                            }
                                        },
                                        onClick = {
                                            val mediaItem = song.asMediaItem
                                            binder?.stopRadio()
                                            binder?.player?.forcePlay(mediaItem)
                                            binder?.setupRadio(
                                                NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                                            )
                                        }
                                    )
                                    .animateItem()
                                    .width(itemInHorizontalGridWidth)
                            )
                        }
                    }

                    items(
                        items = deduplicatedSongs,
                        key = Innertube.SongItem::key
                    ) { song ->
                        SongItem(
                            song = song,
                            thumbnailSizePx = songThumbnailSizePx,
                            thumbnailSizeDp = songThumbnailSizeDp,
                            modifier = Modifier
                                .combinedClickable(
                                    onLongClick = {
                                        menuState.display {
                                            NonQueuedMediaItemMenu(
                                                onDismiss = menuState::hide,
                                                mediaItem = song.asMediaItem
                                            )
                                        }
                                    },
                                    onClick = {
                                        val mediaItem = song.asMediaItem
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(mediaItem)
                                        binder?.setupRadio(
                                            NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                                        )
                                    }
                                )
                                .animateItem()
                                .width(itemInHorizontalGridWidth)
                        )
                    }
                }

                RecentlyPlayedSection(
                    songs = recentlyPlayed,
                    songThumbnailSizePx = songThumbnailSizePx,
                    songThumbnailSizeDp = songThumbnailSizeDp,
                    itemWidth = itemInHorizontalGridWidth.coerceAtMost(280.dp),
                    sectionTextModifier = sectionTextModifier,
                    contentPadding = endPaddingValues,
                    onSongClick = { song ->
                        val mediaItem = song.asMediaItem
                        binder?.stopRadio()
                        binder?.player?.forcePlay(mediaItem)
                        binder?.setupRadio(
                            NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                        )
                    },
                    onSongLongClick = { song ->
                        menuState.display {
                            NonQueuedMediaItemMenu(
                                onDismiss = menuState::hide,
                                mediaItem = song.asMediaItem
                            )
                        }
                    }
                )

                val deduplicatedAlbums = remember(related.albums) {
                    related.albums
                        ?.filter { it.key.isNotBlank() }
                        ?.distinctBy(Innertube.Item::key)
                }
                deduplicatedAlbums?.takeIf { it.isNotEmpty() }?.let { albums ->
                    BasicText(
                        text = "Related albums",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = albums,
                            key = Innertube.AlbumItem::key
                        ) { album ->
                            AlbumItem(
                                album = album,
                                thumbnailSizePx = albumThumbnailSizePx,
                                thumbnailSizeDp = albumThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier
                                    .clickable(onClick = { onAlbumClick(album.key) })
                            )
                        }
                    }
                }

                val deduplicatedArtists = remember(related.artists) {
                    related.artists
                        ?.filter { it.key.isNotBlank() }
                        ?.distinctBy(Innertube.Item::key)
                }
                deduplicatedArtists?.takeIf { it.isNotEmpty() }?.let { artists ->
                    BasicText(
                        text = "Similar artists",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = artists,
                            key = Innertube.ArtistItem::key,
                        ) { artist ->
                            ArtistItem(
                                artist = artist,
                                thumbnailSizePx = artistThumbnailSizePx,
                                thumbnailSizeDp = artistThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier
                                    .clickable(onClick = { onArtistClick(artist.key) })
                            )
                        }
                    }
                }

                val deduplicatedPlaylists = remember(related.playlists) {
                    related.playlists
                        ?.filter { it.key.isNotBlank() }
                        ?.distinctBy(Innertube.Item::key)
                }
                deduplicatedPlaylists?.takeIf { it.isNotEmpty() }?.let { playlists ->
                    BasicText(
                        text = "Playlists you might like",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(contentPadding = endPaddingValues) {
                        items(
                            items = playlists,
                            key = Innertube.PlaylistItem::key,
                        ) { playlist ->
                            PlaylistItem(
                                playlist = playlist,
                                thumbnailSizePx = playlistThumbnailSizePx,
                                thumbnailSizeDp = playlistThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier
                                    .clickable(onClick = { onPlaylistClick(playlist.key) })
                            )
                        }
                    }
                }

                Unit
            } ?: relatedPageResult?.let {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(all = 16.dp)
                ) {
                    BasicText(
                        text = "An error has occurred",
                        style = typography.s.secondary.center,
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                    )

                    SecondaryTextButton(
                        text = "Retry",
                        onClick = {
                            relatedPageResult = null
                            retryCount++
                        }
                    )
                }

                RecentlyPlayedSection(
                    songs = recentlyPlayed,
                    songThumbnailSizePx = songThumbnailSizePx,
                    songThumbnailSizeDp = songThumbnailSizeDp,
                    itemWidth = itemInHorizontalGridWidth.coerceAtMost(280.dp),
                    sectionTextModifier = sectionTextModifier,
                    contentPadding = endPaddingValues,
                    onSongClick = { song ->
                        val mediaItem = song.asMediaItem
                        binder?.stopRadio()
                        binder?.player?.forcePlay(mediaItem)
                        binder?.setupRadio(
                            NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                        )
                    },
                    onSongLongClick = { song ->
                        menuState.display {
                            NonQueuedMediaItemMenu(
                                onDismiss = menuState::hide,
                                mediaItem = song.asMediaItem
                            )
                        }
                    }
                )

                Unit
            } ?: ShimmerHost {
                repeat(4) {
                    SongItemPlaceholder(
                        thumbnailSizeDp = songThumbnailSizeDp,
                    )
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        AlbumItemPlaceholder(
                            thumbnailSizeDp = albumThumbnailSizeDp,
                            alternative = true
                        )
                    }
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        ArtistItemPlaceholder(
                            thumbnailSizeDp = artistThumbnailSizeDp,
                            alternative = true
                        )
                    }
                }

                TextPlaceholder(modifier = sectionTextModifier)

                Row {
                    repeat(2) {
                        PlaylistItemPlaceholder(
                            thumbnailSizeDp = playlistThumbnailSizeDp,
                            alternative = true
                        )
                    }
                }
            }

            // Keep the YouTube Music trending preview visible regardless of Quick Picks state.
            TrendingPreviewSection(
                chartsPage = trendingChartsResult?.getOrNull(),
                songThumbnailSizePx = songThumbnailSizePx,
                songThumbnailSizeDp = songThumbnailSizeDp,
                itemWidth = itemInHorizontalGridWidth.coerceAtMost(280.dp),
                contentPadding = endPaddingValues,
                onSeeAllClick = onTrendingClick,
                onSongClick = { song ->
                    val mediaItem = song.asMediaItem
                    binder?.stopRadio()
                    binder?.player?.forcePlay(mediaItem)
                    binder?.setupRadio(
                        NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId)
                    )
                },
                onSongLongClick = { song ->
                    menuState.display {
                        NonQueuedMediaItemMenu(
                            onDismiss = menuState::hide,
                            mediaItem = song.asMediaItem
                        )
                    }
                }
            )
        }
        }

        FloatingActionsContainerWithScrollToTop(
            scrollState = scrollState,
            iconId = R.drawable.search,
            onClick = onSearchClick
        )
    }
}

@ExperimentalFoundationApi
@Composable
private fun RecentlyPlayedSection(
    songs: List<Song>,
    songThumbnailSizePx: Int,
    songThumbnailSizeDp: androidx.compose.ui.unit.Dp,
    itemWidth: androidx.compose.ui.unit.Dp,
    sectionTextModifier: Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
    onSongClick: (Song) -> Unit,
    onSongLongClick: (Song) -> Unit
) {
    if (songs.isEmpty()) return

    val (_, typography) = LocalAppearance.current

    BasicText(
        text = "Recently played",
        style = typography.m.semiBold,
        modifier = sectionTextModifier
    )

    LazyRow(contentPadding = contentPadding) {
        items(
            items = songs,
            key = { "recent_${it.id}" }
        ) { song ->
            SongItem(
                song = song,
                thumbnailSizePx = songThumbnailSizePx,
                thumbnailSizeDp = songThumbnailSizeDp,
                modifier = Modifier
                    .combinedClickable(
                        onLongClick = { onSongLongClick(song) },
                        onClick = { onSongClick(song) }
                    )
                    .width(itemWidth)
            )
        }
    }
}

@ExperimentalFoundationApi
@Composable
private fun TrendingPreviewSection(
    chartsPage: ChartsPage?,
    songThumbnailSizePx: Int,
    songThumbnailSizeDp: androidx.compose.ui.unit.Dp,
    itemWidth: androidx.compose.ui.unit.Dp,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
    onSeeAllClick: () -> Unit,
    onSongClick: (Innertube.SongItem) -> Unit,
    onSongLongClick: (Innertube.SongItem) -> Unit,
) {
    val previewSongs = remember(chartsPage) {
        chartsPage?.trendingSongs?.take(10).orEmpty()
    }
    if (previewSongs.isEmpty()) return

    val (_, typography) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 24.dp, bottom = 8.dp)
            .padding(contentPadding)
    ) {
        BasicText(
            text = "Trending on YouTube Music",
            style = typography.m.semiBold,
            modifier = Modifier.weight(1f)
        )
        SecondaryTextButton(
            text = "See all",
            onClick = onSeeAllClick
        )
    }

    LazyRow(contentPadding = contentPadding) {
        items(
            items = previewSongs,
            key = { "yt_trending_${it.key}" }
        ) { song ->
            val rank = chartsPage?.songRanks?.get(song.key)
            SongItem(
                song = song,
                thumbnailSizePx = songThumbnailSizePx,
                thumbnailSizeDp = songThumbnailSizeDp,
                leadingContent = rank?.let { itemRank ->
                    {
                        ChartRankColumn(
                            rank = itemRank,
                            modifier = Modifier.width(26.dp)
                        )
                    }
                },
                modifier = Modifier
                    .combinedClickable(
                        onLongClick = { onSongLongClick(song) },
                        onClick = { onSongClick(song) }
                    )
                    .width(itemWidth)
            )
        }
    }
}

private const val DEFAULT_RELATED_SEED_VIDEO_ID = "J7p4bzqLvCw"
private const val MAX_RECENTLY_PLAYED_ITEMS = 20

private fun Innertube.RelatedPage.isEmpty(): Boolean =
    songs.isNullOrEmpty() &&
        playlists.isNullOrEmpty() &&
        albums.isNullOrEmpty() &&
        artists.isNullOrEmpty()
