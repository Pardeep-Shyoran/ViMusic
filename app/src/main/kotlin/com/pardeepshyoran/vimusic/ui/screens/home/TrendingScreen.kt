package com.pardeepshyoran.vimusic.ui.screens.home

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.requests.ChartRank
import com.pardeepshyoran.innertube.requests.ChartTrend
import com.pardeepshyoran.innertube.requests.ChartsPage
import com.pardeepshyoran.innertube.requests.chartsPage
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.ShimmerHost
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.PullToRefreshContainer
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextPlaceholder
import com.pardeepshyoran.vimusic.ui.items.ArtistItem
import com.pardeepshyoran.vimusic.ui.items.ArtistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.PlaylistItem
import com.pardeepshyoran.vimusic.ui.items.PlaylistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.positive
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.SnapLayoutInfoProvider
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.toast
import com.pardeepshyoran.vimusic.utils.trendingRegionKey
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class TrendingRegion(val code: String, val label: String)

internal val TrendingRegions = listOf(
    TrendingRegion("AUTO", "Auto"),
    TrendingRegion("IN", "India"),
    TrendingRegion("ZZ", "Global"),
    TrendingRegion("US", "United States"),
    TrendingRegion("GB", "United Kingdom"),
    TrendingRegion("CA", "Canada"),
    TrendingRegion("AU", "Australia"),
    TrendingRegion("DE", "Germany"),
    TrendingRegion("FR", "France"),
    TrendingRegion("BR", "Brazil"),
    TrendingRegion("JP", "Japan"),
    TrendingRegion("KR", "South Korea"),
)

internal fun resolveTrendingCountryCode(regionCode: String): String? = when (regionCode) {
    "AUTO" -> Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
    else -> regionCode
}

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun TrendingScreen(
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onSearchClick: () -> Unit,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val windowInsets = LocalPlayerAwareWindowInsets.current

    var regionCode by rememberPreference(trendingRegionKey, "AUTO")

    var chartsResult by persist<Result<ChartsPage?>?>("home/trendingCharts")
    var lastLoadedRegion by persist<String?>("home/trendingChartsRegion")
    var retryCount by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(regionCode, retryCount) {
        val hasCachedForRegion = lastLoadedRegion == regionCode &&
            chartsResult?.getOrNull()?.isEmpty() == false
        val isManualRefresh = isRefreshing
        if (!isManualRefresh && retryCount == 0 && hasCachedForRegion) {
            isRefreshing = false
            return@LaunchedEffect
        }
        val preserveCached = isManualRefresh && hasCachedForRegion
        if (!preserveCached) {
            chartsResult = null
        }
        val gl = resolveTrendingCountryCode(regionCode)
        try {
            val result = withContext(Dispatchers.IO) {
                Innertube.chartsPage(countryCode = gl)
            }
            if (result?.getOrNull()?.isEmpty() == false) {
                chartsResult = result
                lastLoadedRegion = regionCode
            } else if (preserveCached) {
                context.toast("Couldn't refresh")
            } else {
                chartsResult = result
                lastLoadedRegion = regionCode
            }
        } finally {
            isRefreshing = false
        }
    }

    val songThumbnailSizeDp = Dimensions.thumbnails.song
    val songThumbnailSizePx = songThumbnailSizeDp.px
    val artistThumbnailSizeDp = 92.dp
    val artistThumbnailSizePx = artistThumbnailSizeDp.px
    val playlistThumbnailSizeDp = 128.dp
    val playlistThumbnailSizePx = playlistThumbnailSizeDp.px

    val scrollState = rememberScrollState()
    val trendingGridState = rememberLazyGridState()
    val regionListState = rememberLazyListState()
    val endPaddingValues = windowInsets.only(WindowInsetsSides.End).asPaddingValues()
    val endPaddingDp = endPaddingValues.calculateRightPadding(LocalLayoutDirection.current)

    LaunchedEffect(regionCode) {
        val selectedIndex = TrendingRegions.indexOfFirst { it.code == regionCode }
        if (selectedIndex < 0) return@LaunchedEffect
        val layoutInfo = regionListState.layoutInfo
        val isFullyVisible = layoutInfo.visibleItemsInfo.any { item ->
            item.index == selectedIndex &&
                item.offset >= 0 &&
                item.offset + item.size <= layoutInfo.viewportEndOffset
        }
        if (!isFullyVisible) {
            regionListState.animateScrollToItem(selectedIndex)
        }
    }

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)
        .padding(endPaddingValues)

    BoxWithConstraints {
        val gridWidthFactor = if (isLandscape && maxWidth * 0.475f >= 320.dp) 0.475f else 0.9f
        val snapLayoutInfoProvider = remember(trendingGridState) {
            SnapLayoutInfoProvider(
                lazyGridState = trendingGridState,
                positionInLayout = { layoutSize, itemSize ->
                    (layoutSize * gridWidthFactor / 2f - itemSize / 2f)
                }
            )
        }
        val itemWidth = maxWidth * gridWidthFactor

        PullToRefreshContainer(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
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
                title = "Trending",
                modifier = Modifier.padding(endPaddingValues)
            ) {}

            LazyRow(
                state = regionListState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp + endPaddingDp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(
                    items = TrendingRegions,
                    key = TrendingRegion::code
                ) { region ->
                    val isSelected = region.code == regionCode
                    BasicText(
                        text = region.label,
                        style = typography.xxs.medium.color(
                            if (isSelected) colorPalette.onAccent else colorPalette.text
                        ),
                        modifier = Modifier
                            .glassSurface(
                                shape = RoundedCornerShape(16.dp),
                                elevation = if (isSelected) GlassElevation.Accent else GlassElevation.Subtle,
                                solidColor = if (isSelected) colorPalette.accent else colorPalette.background2
                            )
                            .clickable {
                                if (!isSelected) {
                                    regionCode = region.code
                                    retryCount = 0
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            chartsResult?.getOrNull()?.takeUnless(ChartsPage::isEmpty)?.let { charts ->
                if (charts.trendingSongs.isNotEmpty()) {
                    val sourcePlaylistId = charts.trendingSongsPlaylistId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(top = 16.dp, bottom = 8.dp)
                            .padding(endPaddingValues)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = "Top trending songs",
                                style = typography.m.semiBold,
                            )
                            charts.trendingSongsSourceTitle?.let { sourceTitle ->
                                BasicText(
                                    text = sourceTitle,
                                    style = typography.xs.secondary,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }

                        if (!sourcePlaylistId.isNullOrBlank()) {
                            SecondaryTextButton(
                                text = "Open chart",
                                onClick = { onPlaylistClick(sourcePlaylistId) }
                            )
                        }
                    }

                    LazyHorizontalGrid(
                        state = trendingGridState,
                        rows = GridCells.Fixed(4),
                        flingBehavior = rememberSnapFlingBehavior(snapLayoutInfoProvider),
                        contentPadding = endPaddingValues,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((songThumbnailSizeDp + Dimensions.itemsVerticalPadding * 2) * 4)
                    ) {
                        items(
                            items = charts.trendingSongs,
                            key = Innertube.SongItem::key
                        ) { song ->
                            val rank = charts.songRanks[song.key]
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
                                    .width(itemWidth)
                            )
                        }
                    }
                }

                if (charts.artists.isNotEmpty()) {
                    BasicText(
                        text = "Top artists",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(
                        contentPadding = PaddingValues(start = 4.dp, end = endPaddingDp)
                    ) {
                        itemsIndexed(
                            items = charts.artists,
                            key = { _, artist -> artist.key }
                        ) { index, artist ->
                            val rank = charts.artistRanks[artist.key] ?: ChartRank(position = index + 1)
                            Box {
                                ArtistItem(
                                    artist = artist,
                                    thumbnailSizePx = artistThumbnailSizePx,
                                    thumbnailSizeDp = artistThumbnailSizeDp,
                                    alternative = true,
                                    modifier = Modifier.clickable { onArtistClick(artist.key) }
                                )

                                ChartRankBadge(
                                    rank = rank,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(start = 10.dp, top = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (charts.playlists.isNotEmpty()) {
                    BasicText(
                        text = "Charts & top playlists",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(
                        contentPadding = PaddingValues(start = 4.dp, end = endPaddingDp)
                    ) {
                        items(
                            items = charts.playlists,
                            key = Innertube.PlaylistItem::key
                        ) { playlist ->
                            PlaylistItem(
                                playlist = playlist,
                                thumbnailSizePx = playlistThumbnailSizePx,
                                thumbnailSizeDp = playlistThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier.clickable { onPlaylistClick(playlist.key) }
                            )
                        }
                    }
                }

                if (charts.languagePlaylists.isNotEmpty()) {
                    BasicText(
                        text = "Regional & language charts",
                        style = typography.m.semiBold,
                        modifier = sectionTextModifier
                    )

                    LazyRow(
                        contentPadding = PaddingValues(start = 4.dp, end = endPaddingDp)
                    ) {
                        items(
                            items = charts.languagePlaylists,
                            key = { "lang_${it.key}" }
                        ) { playlist ->
                            PlaylistItem(
                                playlist = playlist,
                                thumbnailSizePx = playlistThumbnailSizePx,
                                thumbnailSizeDp = playlistThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier.clickable { onPlaylistClick(playlist.key) }
                            )
                        }
                    }
                }

                Unit
            } ?: chartsResult?.let {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(all = 16.dp)
                ) {
                    BasicText(
                        text = "Couldn't load YouTube Music trending charts",
                        style = typography.s.secondary.center,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    SecondaryTextButton(
                        text = "Retry",
                        onClick = {
                            chartsResult = null
                            retryCount++
                        }
                    )
                }
            } ?: ShimmerHost {
                repeat(4) {
                    SongItemPlaceholder(thumbnailSizeDp = songThumbnailSizeDp)
                }
                TextPlaceholder(modifier = sectionTextModifier)
                Row {
                    repeat(3) {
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
        }
        }

        FloatingActionsContainerWithScrollToTop(
            scrollState = scrollState,
            iconId = R.drawable.search,
            onClick = onSearchClick
        )
    }
}

@Composable
internal fun ChartRankColumn(
    rank: ChartRank,
    modifier: Modifier = Modifier,
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
    ) {
        BasicText(
            text = "#${rank.position}",
            style = typography.xs.semiBold.center.color(
                if (rank.position <= 3) colorPalette.accent else colorPalette.textSecondary
            ),
            maxLines = 1
        )

        val trendIcon = when (rank.trend) {
            ChartTrend.UP -> Triple(R.drawable.arrow_drop_up, colorPalette.positive, "Up")
            ChartTrend.DOWN -> Triple(R.drawable.arrow_drop_down, colorPalette.red, "Down")
            ChartTrend.NEUTRAL -> Triple(R.drawable.horizontal_rule, colorPalette.textDisabled, "Unchanged")
            ChartTrend.NONE -> null
        }
        if (trendIcon != null) {
            Image(
                painter = painterResource(trendIcon.first),
                contentDescription = trendIcon.third,
                colorFilter = ColorFilter.tint(trendIcon.second),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ChartRankBadge(
    rank: ChartRank,
    modifier: Modifier = Modifier,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val trendIcon = when (rank.trend) {
        ChartTrend.UP -> Triple(R.drawable.arrow_drop_up, colorPalette.positive, "Up")
        ChartTrend.DOWN -> Triple(R.drawable.arrow_drop_down, colorPalette.red, "Down")
        ChartTrend.NEUTRAL -> Triple(R.drawable.horizontal_rule, colorPalette.textDisabled, "Unchanged")
        ChartTrend.NONE -> null
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .glassSurface(
                shape = RoundedCornerShape(10.dp),
                elevation = GlassElevation.Elevated,
                solidColor = colorPalette.background2.copy(alpha = 0.92f)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        BasicText(
            text = "#${rank.position}",
            style = typography.xxs.semiBold.color(
                if (rank.position <= 3) colorPalette.accent else colorPalette.text
            ),
            maxLines = 1
        )
        if (trendIcon != null) {
            Image(
                painter = painterResource(trendIcon.first),
                contentDescription = trendIcon.third,
                colorFilter = ColorFilter.tint(trendIcon.second),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
