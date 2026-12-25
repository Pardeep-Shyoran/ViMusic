package com.pardeepshyoran.vimusic.ui.screens.stats

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Shape
import androidx.sqlite.db.SimpleSQLiteQuery
import java.util.Locale
import coil3.compose.AsyncImage
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.DatabaseInitializer
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.px
import kotlinx.coroutines.launch
import com.pardeepshyoran.vimusic.utils.ListeningEvent
import com.pardeepshyoran.vimusic.utils.ListeningStatsMath
import com.pardeepshyoran.vimusic.utils.RankedArtistStat
import com.pardeepshyoran.vimusic.utils.RankedSongStat
import com.pardeepshyoran.vimusic.utils.SongListeningRecord
import com.pardeepshyoran.vimusic.utils.StatsPeriod
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.bold
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.forcePlayAtIndex
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.thumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun ListeningStatsScreen(onBack: () -> Unit) {
    val (colorPalette, typography, thumbnailShape) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val windowInsets = LocalPlayerAwareWindowInsets.current
    val lazyListState = rememberLazyListState()

    var selectedPeriod by rememberSaveable { mutableStateOf(StatsPeriod.WEEK) }
    var showAllSongs by rememberSaveable(selectedPeriod) { mutableStateOf(false) }
    var showAllArtists by rememberSaveable(selectedPeriod) { mutableStateOf(false) }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var events by remember { mutableStateOf<List<ListeningEvent>>(emptyList()) }
    var artistsBySongId by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var eventsCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        Database.songsByPlayTimeDesc()
            .distinctUntilChanged()
            .collect { songs = it }
    }

    LaunchedEffect(Unit) {
        Database.eventsCount()
            .distinctUntilChanged()
            .collect { count ->
                eventsCount = count
            }
    }

    LaunchedEffect(eventsCount, songs.size) {
        val loaded = withContext(Dispatchers.IO) {
            loadEventsAndArtists()
        }
        events = loaded.first
        artistsBySongId = loaded.second
    }

    val songsById = remember(songs) { songs.associateBy(Song::id) }
    val songRecords = remember(songs) {
        songs.map { song ->
            SongListeningRecord(
                songId = song.id,
                title = song.title,
                artistsText = song.artistsText,
                totalPlayTimeMs = song.totalPlayTimeMs
            )
        }
    }

    val nowMs = remember(eventsCount, songs, selectedPeriod) { System.currentTimeMillis() }
    val summary = remember(events, songRecords, artistsBySongId, selectedPeriod, nowMs) {
        ListeningStatsMath.computeSummary(
            events = events,
            songs = songRecords,
            period = selectedPeriod,
            nowMs = nowMs,
            artistsBySongId = artistsBySongId,
            topLimit = TOP_ITEMS_LIMIT
        )
    }

    val playableTopSongs = remember(summary.topSongs, songsById) {
        summary.topSongs.mapNotNull { songsById[it.songId] }
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSizePx = thumbnailSizeDp.px

    val verticalPadding = windowInsets
        .only(WindowInsetsSides.Vertical)
        .asPaddingValues()

    Box(
        modifier = Modifier
            .background(colorPalette.background0)
            .fillMaxSize()
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(
                top = verticalPadding.calculateTopPadding() + 8.dp,
                bottom = verticalPadding.calculateBottomPadding() + 32.dp
            ),
            modifier = Modifier
                .fillMaxSize()
                .padding(windowInsets.only(WindowInsetsSides.Horizontal).asPaddingValues())
        ) {
            item(key = "header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        icon = R.drawable.chevron_back,
                        color = colorPalette.textSecondary,
                        contentDescription = "Back",
                        modifier = Modifier
                            .padding(all = 8.dp)
                            .size(22.dp)
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    BasicText(
                        text = "Listening stats",
                        style = typography.l.medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "period_selector") {
                val density = LocalDensity.current
                val trackShape = RoundedCornerShape(22.dp)
                val pillShape = RoundedCornerShape(18.dp)
                val tabBounds = remember { mutableStateMapOf<StatsPeriod, Pair<Float, Float>>() }
                val leftAnim = remember { Animatable(0f) }
                val rightAnim = remember { Animatable(0f) }
                var pillInitialized by remember { mutableStateOf(false) }

                val targetBounds = tabBounds[selectedPeriod]
                LaunchedEffect(selectedPeriod, targetBounds) {
                    val (targetLeft, targetRight) = targetBounds ?: return@LaunchedEffect
                    if (!pillInitialized) {
                        leftAnim.snapTo(targetLeft)
                        rightAnim.snapTo(targetRight)
                        pillInitialized = true
                    } else {
                        val movingRight = targetLeft >= leftAnim.value
                        if (movingRight) {
                            launch { rightAnim.animateTo(targetRight, PillMotion.ElasticLeadSpring) }
                            launch { leftAnim.animateTo(targetLeft, PillMotion.ElasticTrailSpring) }
                        } else {
                            launch { leftAnim.animateTo(targetLeft, PillMotion.ElasticLeadSpring) }
                            launch { rightAnim.animateTo(targetRight, PillMotion.ElasticTrailSpring) }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .glassSurface(
                            shape = trackShape,
                            elevation = GlassElevation.Subtle,
                            solidColor = colorPalette.background1
                        )
                        .padding(4.dp)
                ) {
                    if (pillInitialized && rightAnim.value > leftAnim.value) {
                        val pillWidthDp = with(density) { (rightAnim.value - leftAnim.value).coerceAtLeast(0f).toDp() }
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(x = leftAnim.value.roundToInt(), y = 0) }
                                .width(pillWidthDp)
                                .height(36.dp)
                                .align(Alignment.CenterStart)
                                .glassSurface(
                                    shape = pillShape,
                                    elevation = GlassElevation.Accent,
                                    solidColor = colorPalette.accent
                                )
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StatsPeriod.entries.forEach { period ->
                            val isSelected = period == selectedPeriod
                            val textColor by animateColorAsState(
                                targetValue = if (isSelected) colorPalette.onAccent else colorPalette.textSecondary,
                                label = "statsPeriodTextColor"
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .onGloballyPositioned { coords ->
                                        val start = coords.positionInParent().x
                                        val next = start to (start + coords.size.width.toFloat())
                                        if (tabBounds[period] != next) {
                                            tabBounds[period] = next
                                        }
                                    }
                                    .clip(pillShape)
                                    .clickable { selectedPeriod = period }
                                    .padding(horizontal = 12.dp)
                            ) {
                                BasicText(
                                    text = period.label,
                                    style = typography.xs.semiBold.color(textColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "summary_cards") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    SummaryStatCard(
                        label = "Total time",
                        value = ListeningStatsMath.formatDuration(summary.totalPlayTimeMs),
                        subtitle = selectedPeriod.label,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatCard(
                        label = "Songs played",
                        value = summary.uniqueSongsPlayed.toString(),
                        subtitle = if (summary.totalPlays > 0) {
                            "${summary.totalPlays} ${if (summary.totalPlays == 1) "play" else "plays"}"
                        } else {
                            "Unique"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatCard(
                        label = "Active streak",
                        value = "${summary.activeStreakDays}d",
                        subtitle = if (summary.activeStreakDays == 1) "day" else "days",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (summary.topSongs.isEmpty() && summary.topArtists.isEmpty()) {
                item(key = "empty_state") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.bar_chart),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colorPalette.textDisabled),
                            modifier = Modifier.size(48.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        BasicText(
                            text = "No listening data yet",
                            style = typography.m.semiBold.center
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        BasicText(
                            text = when (selectedPeriod) {
                                StatsPeriod.WEEK -> "Play some tracks this week to see your replay stats."
                                StatsPeriod.MONTH -> "Play some tracks this month to see your replay stats."
                                StatsPeriod.ALL_TIME -> "Start listening to build your all-time stats."
                            },
                            style = typography.xs.secondary.center
                        )
                    }
                }
            }

            if (summary.topSongs.isNotEmpty()) {
                val visibleSongs = if (showAllSongs) {
                    summary.topSongs
                } else {
                    summary.topSongs.take(INITIAL_VISIBLE_ITEMS)
                }
                val hiddenSongsCount = (summary.topSongs.size - INITIAL_VISIBLE_ITEMS).coerceAtLeast(0)

                item(key = "top_songs_header") {
                    SectionHeader(title = "Top songs")
                }

                itemsIndexed(
                    items = visibleSongs,
                    key = { _, stat -> "song_${stat.songId}" }
                ) { index, stat ->
                    val song = songsById[stat.songId]
                    RankedSongRow(
                        rank = index + 1,
                        stat = stat,
                        thumbnailUrl = song?.thumbnailUrl?.thumbnail(thumbnailSizePx),
                        thumbnailSizeDp = thumbnailSizeDp,
                        thumbnailShape = thumbnailShape,
                        onClick = {
                            if (song != null && playableTopSongs.isNotEmpty()) {
                                val targetIndex = playableTopSongs.indexOfFirst { it.id == song.id }
                                if (targetIndex >= 0) {
                                    val mediaItems = playableTopSongs.map(Song::asMediaItem)
                                    binder?.stopRadio()
                                    binder?.player?.forcePlayAtIndex(mediaItems, targetIndex)
                                    binder?.setupRadio(
                                        NavigationEndpoint.Endpoint.Watch(videoId = song.id)
                                    )
                                }
                            }
                        },
                        onLongClick = {
                            if (song != null) {
                                menuState.display {
                                    NonQueuedMediaItemMenu(
                                        onDismiss = menuState::hide,
                                        mediaItem = song.asMediaItem
                                    )
                                }
                            }
                        }
                    )
                }

                if (hiddenSongsCount > 0) {
                    item(key = "top_songs_toggle") {
                        ShowMoreToggleRow(
                            expanded = showAllSongs,
                            hiddenCount = hiddenSongsCount,
                            onClick = { showAllSongs = !showAllSongs }
                        )
                    }
                }
            }

            if (summary.topArtists.isNotEmpty()) {
                val visibleArtists = if (showAllArtists) {
                    summary.topArtists
                } else {
                    summary.topArtists.take(INITIAL_VISIBLE_ITEMS)
                }
                val hiddenArtistsCount = (summary.topArtists.size - INITIAL_VISIBLE_ITEMS).coerceAtLeast(0)

                item(key = "top_artists_header") {
                    SectionHeader(
                        title = "Top artists",
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                itemsIndexed(
                    items = visibleArtists,
                    key = { _, stat -> "artist_${stat.artistName.lowercase(Locale.ROOT)}" }
                ) { index, stat ->
                    RankedArtistRow(
                        rank = index + 1,
                        stat = stat
                    )
                }

                if (hiddenArtistsCount > 0) {
                    item(key = "top_artists_toggle") {
                        ShowMoreToggleRow(
                            expanded = showAllArtists,
                            hiddenCount = hiddenArtistsCount,
                            onClick = { showAllArtists = !showAllArtists }
                        )
                    }
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(lazyListState = lazyListState)
    }
}

@Composable
private fun SummaryStatCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(
        modifier = modifier
            .glassSurface(
                shape = RoundedCornerShape(14.dp),
                elevation = GlassElevation.Subtle,
                solidColor = colorPalette.background1
            )
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        BasicText(
            text = label,
            style = typography.xxs.secondary.medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(6.dp))

        BasicText(
            text = value,
            style = typography.l.bold.color(colorPalette.text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(2.dp))

        BasicText(
            text = subtitle,
            style = typography.xxs.color(colorPalette.accent),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    val (_, typography) = LocalAppearance.current

    BasicText(
        text = title,
        style = typography.m.semiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 8.dp)
    )
}

@ExperimentalFoundationApi
@Composable
private fun RankedSongRow(
    rank: Int,
    stat: RankedSongStat,
    thumbnailUrl: String?,
    thumbnailSizeDp: Dp,
    thumbnailShape: Shape,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        BasicText(
            text = rank.toString(),
            style = typography.xs.bold.color(
                if (rank <= 3) colorPalette.accent else colorPalette.textSecondary
            ).center,
            modifier = Modifier.width(24.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        AsyncImage(
            model = thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(thumbnailSizeDp)
                .clip(thumbnailShape)
                .background(colorPalette.background2)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = stat.title,
                style = typography.xs.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!stat.artistsText.isNullOrBlank()) {
                BasicText(
                    text = stat.artistsText,
                    style = typography.xxs.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(horizontalAlignment = Alignment.End) {
            BasicText(
                text = ListeningStatsMath.formatDuration(stat.totalPlayTimeMs),
                style = typography.xs.semiBold.color(colorPalette.text),
                maxLines = 1
            )

            if (stat.playCount > 0) {
                BasicText(
                    text = "${stat.playCount} ${if (stat.playCount == 1) "play" else "plays"}",
                    style = typography.xxs.secondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RankedArtistRow(
    rank: Int,
    stat: RankedArtistStat
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        BasicText(
            text = rank.toString(),
            style = typography.xs.bold.color(
                if (rank <= 3) colorPalette.accent else colorPalette.textSecondary
            ).center,
            modifier = Modifier.width(24.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colorPalette.background2)
        ) {
            Image(
                painter = painterResource(R.drawable.person),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.textSecondary),
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = stat.artistName,
                style = typography.xs.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            BasicText(
                text = "${stat.songCount} ${if (stat.songCount == 1) "song" else "songs"}",
                style = typography.xxs.secondary,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        BasicText(
            text = ListeningStatsMath.formatDuration(stat.totalPlayTimeMs),
            style = typography.xs.semiBold.color(colorPalette.text),
            maxLines = 1
        )
    }
}

private fun loadEventsAndArtists(): Pair<List<ListeningEvent>, Map<String, List<String>>> {
    val loadedEvents = runCatching {
        val db = DatabaseInitializer.Instance.openHelper.readableDatabase
        val result = ArrayList<ListeningEvent>()
        db.query(
            SimpleSQLiteQuery("SELECT songId, timestamp, playTime FROM Event WHERE playTime > 0")
        ).use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.isNull(0)) continue
                val songId = cursor.getString(0) ?: continue
                val timestamp = cursor.getLong(1)
                val playTime = cursor.getLong(2)
                result.add(ListeningEvent(songId = songId, timestampMs = timestamp, playTimeMs = playTime))
            }
        }
        result
    }.getOrDefault(emptyList())

    val loadedArtists = runCatching {
        val db = DatabaseInitializer.Instance.openHelper.readableDatabase
        val map = LinkedHashMap<String, MutableList<String>>()
        db.query(
            SimpleSQLiteQuery(
                "SELECT sam.songId, a.name FROM SongArtistMap sam JOIN Artist a ON a.id = sam.artistId WHERE a.name IS NOT NULL"
            )
        ).use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.isNull(0) || cursor.isNull(1)) continue
                val songId = cursor.getString(0) ?: continue
                val name = cursor.getString(1)?.trim()?.takeIf(String::isNotEmpty) ?: continue
                map.getOrPut(songId) { ArrayList() }.add(name)
            }
        }
        map
    }.getOrDefault(emptyMap())

    return loadedEvents to loadedArtists
}

@Composable
private fun ShowMoreToggleRow(
    expanded: Boolean,
    hiddenCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .glassSurface(
                shape = RoundedCornerShape(16.dp),
                elevation = GlassElevation.Subtle,
                solidColor = colorPalette.background1
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        BasicText(
            text = if (expanded) "Show less" else "Show more ($hiddenCount)",
            style = typography.xs.semiBold.color(colorPalette.textSecondary),
            maxLines = 1
        )

        Spacer(modifier = Modifier.width(6.dp))

        Image(
            painter = painterResource(
                if (expanded) R.drawable.chevron_up else R.drawable.chevron_down
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.textSecondary),
            modifier = Modifier.size(16.dp)
        )
    }
}

private const val INITIAL_VISIBLE_ITEMS = 5
private const val TOP_ITEMS_LIMIT = 15
