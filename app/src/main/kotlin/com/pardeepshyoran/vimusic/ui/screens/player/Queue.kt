package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.valentinilk.shimmer.shimmer
import com.pardeepshyoran.compose.reordering.ReorderingLazyColumn
import com.pardeepshyoran.compose.reordering.animateItemPlacement
import com.pardeepshyoran.compose.reordering.draggedItem
import com.pardeepshyoran.compose.reordering.rememberReorderingState
import com.pardeepshyoran.compose.reordering.reorder
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.PlaylistSortBy
import com.pardeepshyoran.vimusic.enums.SortOrder
import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.transaction
import com.pardeepshyoran.vimusic.ui.components.BottomSheet
import com.pardeepshyoran.vimusic.ui.components.BottomSheetState
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.MusicBars
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.Menu
import com.pardeepshyoran.vimusic.ui.components.themed.MenuEntry
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.QueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.modifiers.swipeToClose
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.LocalGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.elevatedPlayerBarSurface
import com.pardeepshyoran.vimusic.ui.styling.glassBackdropSource
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.ui.styling.onOverlay
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropState
import com.pardeepshyoran.vimusic.utils.DisposableListener
import com.pardeepshyoran.vimusic.utils.autoQueueRadioKey
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.horizontalSwipeToRemoveItemKey
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.queueLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.shouldBePlaying
import com.pardeepshyoran.vimusic.ui.styling.rememberThemeRipple
import com.pardeepshyoran.vimusic.utils.shuffleQueue
import com.pardeepshyoran.vimusic.utils.smoothScrollToTop
import com.pardeepshyoran.vimusic.utils.windows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun Queue(
    backgroundColorProvider: () -> Color,
    layoutState: BottomSheetState,
    beforeContent: @Composable RowScope.() -> Unit,
    afterContent: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp
    ),
) {
    val (colorPalette, typography, thumbnailShape) = LocalAppearance.current

    val windowInsets = WindowInsets.systemBars

    val horizontalBottomPaddingValues = windowInsets
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).asPaddingValues()

    BottomSheet(
        state = layoutState,
        modifier = modifier,
        collapsedHorizontalPadding = Dimensions.floatingPillHorizontalPadding,
        collapsedBottomPadding = Dimensions.floatingPillBottomPadding,
        collapsedCornerRadius = Dimensions.floatingPillCornerRadius,
        expandedCornerRadius = 12.dp,
        collapsedContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontalBottomPaddingValues)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassSurface(
                            shape = RoundedCornerShape(Dimensions.floatingPillCornerRadius),
                            elevation = GlassElevation.Elevated,
                            solidColor = backgroundColorProvider(),
                            topEdgeOnly = false,
                            useBackdropBlur = true
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            beforeContent()
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            afterContent()
                        }
                    }

                    Image(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = "Queue",
                        colorFilter = ColorFilter.tint(colorPalette.text),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(18.dp)
                    )
                }
            }
        }
    ) {
        val binder = LocalPlayerServiceBinder.current

        binder?.player ?: return@BottomSheet

        val player = binder.player

        var queueLoopEnabled by rememberPreference(queueLoopEnabledKey, defaultValue = true)
        var autoQueueRadio by rememberPreference(autoQueueRadioKey, defaultValue = false)
        val horizontalSwipeToRemoveItem by rememberPreference(horizontalSwipeToRemoveItemKey, defaultValue = false)
        var isSuggestionsExpanded by rememberSaveable { mutableStateOf(true) }

        val radioSuggestions by binder.radioSuggestions.collectAsState()
        val isLoadingSuggestions by binder.isLoadingSuggestions.collectAsState()

        val menuState = LocalMenuState.current

        val thumbnailSizeDp = Dimensions.thumbnails.song
        val thumbnailSizePx = thumbnailSizeDp.px

        var mediaItemIndex by remember {
            mutableStateOf(if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex)
        }

        var windows by remember {
            mutableStateOf(player.currentTimeline.windows)
        }

        var shouldBePlaying by remember {
            mutableStateOf(binder.player.shouldBePlaying)
        }

        player.DisposableListener {
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    mediaItemIndex =
                        if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    windows = timeline.windows
                    mediaItemIndex =
                        if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    shouldBePlaying = binder.player.shouldBePlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    shouldBePlaying = binder.player.shouldBePlaying
                }
            }
        }

        val reorderingState = rememberReorderingState(
            lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = mediaItemIndex.coerceAtLeast(0)),
            key = windows,
            onDragEnd = player::moveMediaItem,
            extraItemCount = 0
        )

        LaunchedEffect(layoutState.isCollapsed, mediaItemIndex, windows) {
            if (!layoutState.isCollapsed) {
                player.currentMediaItem?.mediaId?.let { currentMediaId ->
                    binder.fetchRadioSuggestions(currentMediaId)
                }
            }
        }

        val rippleIndication = rememberThemeRipple(bounded = false)

        val musicBarsTransition = updateTransition(targetState = mediaItemIndex, label = "")
        val glassEnabled = isGlassSurface
        val queueListBackdropState = rememberGlassBackdropState()
        val queueListBackdropProvider = rememberGlassBackdropProvider(queueListBackdropState)

        Box(
            modifier = Modifier
                .glassSurface(
                    shape = shape,
                    elevation = GlassElevation.Elevated,
                    solidColor = colorPalette.background1,
                    topEdgeOnly = true,
                    useBackdropBlur = true
                )
                .fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBackdropSource(queueListBackdropState)
            ) {
                ReorderingLazyColumn(
                reorderingState = reorderingState,
                contentPadding = windowInsets
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top + WindowInsetsSides.Bottom)
                    .add(WindowInsets(bottom = Dimensions.collapsedPlayer + Dimensions.floatingPillBottomPadding + 12.dp))
                    .asPaddingValues(),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .nestedScroll(layoutState.preUpPostDownNestedScrollConnection)

            ) {
                    items(
                        items = windows,
                        key = { it.uid.hashCode() }
                    ) { window ->
                        val isPlayingThisMediaItem = mediaItemIndex == window.firstPeriodIndex

                        SongItem(
                            song = window.mediaItem,
                            thumbnailSizePx = thumbnailSizePx,
                            thumbnailSizeDp = thumbnailSizeDp,
                            onThumbnailContent = {
                                musicBarsTransition.AnimatedVisibility(
                                    visible = { it == window.firstPeriodIndex },
                                    enter = fadeIn(tween(800)),
                                    exit = fadeOut(tween(800)),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .background(
                                                color = Color.Black.copy(alpha = 0.25f),
                                                shape = thumbnailShape
                                            )
                                            .size(Dimensions.thumbnails.song)
                                    ) {
                                        if (shouldBePlaying) {
                                            MusicBars(
                                                color = colorPalette.onOverlay,
                                                modifier = Modifier
                                                    .height(24.dp)
                                            )
                                        } else {
                                            Image(
                                                painter = painterResource(R.drawable.play),
                                                contentDescription = null,
                                                colorFilter = ColorFilter.tint(colorPalette.onOverlay),
                                                modifier = Modifier
                                                    .size(24.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            trailingContent = {
                                IconButton(
                                    icon = R.drawable.reorder,
                                    color = colorPalette.textDisabled,
                                    indication = rippleIndication,
                                    onClick = {},
                                    contentDescription = "Reorder",
                                    modifier = Modifier
                                        .reorder(
                                            reorderingState = reorderingState,
                                            index = window.firstPeriodIndex
                                        )
                                        .size(20.dp)
                                )
                            },
                            modifier = Modifier
                                .combinedClickable(
                                    onLongClick = {
                                        menuState.display {
                                            QueuedMediaItemMenu(
                                                mediaItem = window.mediaItem,
                                                indexInQueue = if (isPlayingThisMediaItem) null else window.firstPeriodIndex,
                                                onDismiss = menuState::hide
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (isPlayingThisMediaItem) {
                                            if (shouldBePlaying) {
                                                player.pause()
                                            } else {
                                                player.play()
                                            }
                                        } else {
                                            player.seekToDefaultPosition(window.firstPeriodIndex)
                                            player.playWhenReady = true
                                        }
                                    }
                                )
                                .animateItemPlacement(scope = this, reorderingState = reorderingState)
                                .draggedItem(
                                    reorderingState = reorderingState,
                                    index = window.firstPeriodIndex
                                )
                                .background(
                                    when {
                                        !glassEnabled -> colorPalette.background1
                                        isPlayingThisMediaItem -> colorPalette.accent.copy(alpha = 0.14f)
                                        else -> Color.Transparent
                                    }
                                )
                                .let {
                                    if (horizontalSwipeToRemoveItem && !isPlayingThisMediaItem) {
                                        it.swipeToClose(
                                            key = windows,
                                            delay = 100.milliseconds,
                                            requireUnconsumed = true
                                        ) {
                                            player.removeMediaItem(window.firstPeriodIndex)
                                        }
                                    } else {
                                        it
                                    }
                                }
                        )
                    }

                    if (binder.isLoadingRadio) {
                        item(key = "radio_loading") {
                            Column(
                                modifier = Modifier
                                    .shimmer()
                            ) {
                                repeat(3) { index ->
                                    SongItemPlaceholder(
                                        thumbnailSizeDp = thumbnailSizeDp,
                                        modifier = Modifier
                                            .alpha(1f - index * 0.125f)
                                            .fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    item(key = "radio_suggestions_header") {
                        val currentMediaId = player.currentMediaItem?.mediaId
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            BasicText(
                                text = "Radio suggestions",
                                style = typography.s.semiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            if (radioSuggestions.isNotEmpty()) {
                                SecondaryTextButton(
                                    text = "Add all",
                                    onClick = {
                                        player.enqueue(radioSuggestions)
                                        binder.clearSuggestions()
                                    }
                                )
                            }

                            IconButton(
                                icon = R.drawable.refresh,
                                color = if (currentMediaId != null) colorPalette.text else colorPalette.textDisabled,
                                enabled = currentMediaId != null,
                                onClick = {
                                    currentMediaId?.let {
                                        binder.fetchRadioSuggestions(it, forceRefresh = true)
                                    }
                                },
                                contentDescription = "Refresh suggestions",
                                modifier = Modifier
                                    .padding(all = 4.dp)
                                    .size(18.dp)
                            )

                            IconButton(
                                icon = if (isSuggestionsExpanded) R.drawable.chevron_up else R.drawable.chevron_down,
                                color = colorPalette.text,
                                onClick = { isSuggestionsExpanded = !isSuggestionsExpanded },
                                contentDescription = if (isSuggestionsExpanded) "Collapse suggestions" else "Expand suggestions",
                                modifier = Modifier
                                    .padding(all = 4.dp)
                                    .size(18.dp)
                            )
                        }
                    }

                    if (isSuggestionsExpanded) {
                        if (isLoadingSuggestions && radioSuggestions.isEmpty()) {
                            items(
                                count = 3,
                                key = { "radio_suggestions_shimmer_$it" }
                            ) { index ->
                                SongItemPlaceholder(
                                    thumbnailSizeDp = thumbnailSizeDp,
                                    modifier = Modifier
                                        .shimmer()
                                        .alpha(1f - index * 0.125f)
                                        .fillMaxWidth()
                                )
                            }
                        } else if (radioSuggestions.isEmpty()) {
                            item(key = "radio_suggestions_empty") {
                                BasicText(
                                    text = "No suggestions available",
                                    style = typography.xs.secondary,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        } else {
                            items(
                                items = radioSuggestions,
                                key = { "radio_suggestion_${it.mediaId}" }
                            ) { item ->
                                SongItem(
                                    song = item,
                                    thumbnailSizePx = thumbnailSizePx,
                                    thumbnailSizeDp = thumbnailSizeDp,
                                    trailingContent = {
                                        IconButton(
                                            icon = R.drawable.add,
                                            color = colorPalette.text,
                                            indication = rippleIndication,
                                            onClick = {
                                                binder.removeSuggestion(item.mediaId)
                                                player.enqueue(item)
                                            },
                                            contentDescription = "Add to queue",
                                            modifier = Modifier
                                                .padding(all = 4.dp)
                                                .size(18.dp)
                                        )
                                    },
                                    modifier = Modifier
                                        .combinedClickable(
                                            onLongClick = {
                                                menuState.display {
                                                    NonQueuedMediaItemMenu(
                                                        mediaItem = item,
                                                        onDismiss = menuState::hide
                                                    )
                                                }
                                            },
                                            onClick = {
                                                binder.removeSuggestion(item.mediaId)
                                                if (player.mediaItemCount == 0) {
                                                    player.forcePlay(item)
                                                } else {
                                                    val insertIndex = (player.currentMediaItemIndex + 1)
                                                        .coerceIn(0, player.mediaItemCount)
                                                    player.addMediaItem(insertIndex, item)
                                                    player.seekToDefaultPosition(insertIndex)
                                                    if (player.playbackState == Player.STATE_IDLE ||
                                                        player.playbackState == Player.STATE_ENDED
                                                    ) {
                                                        player.prepare()
                                                    }
                                                    player.playWhenReady = true
                                                }
                                            }
                                        )
                                        .background(if (glassEnabled) Color.Transparent else colorPalette.background1)
                                )
                            }
                        }
                    }
                }

            }

            FloatingActionsContainerWithScrollToTop(
                lazyListState = reorderingState.lazyListState,
                iconId = R.drawable.shuffle,
                visible = !reorderingState.isDragging,
                windowInsets = windowInsets
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    .add(WindowInsets(bottom = Dimensions.collapsedPlayer + Dimensions.floatingPillBottomPadding)),
                onClick = {
                    reorderingState.coroutineScope.launch {
                        reorderingState.lazyListState.smoothScrollToTop()
                    }.invokeOnCompletion {
                        player.shuffleQueue()
                    }
                }
            )

            val pillShape = RoundedCornerShape(Dimensions.floatingPillCornerRadius)
            CompositionLocalProvider(
                LocalGlassBackdropProvider provides queueListBackdropProvider
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontalBottomPaddingValues)
                        .padding(
                            start = Dimensions.floatingPillHorizontalPadding,
                            end = Dimensions.floatingPillHorizontalPadding,
                            bottom = Dimensions.floatingPillBottomPadding
                        )
                        .height(Dimensions.collapsedPlayer)
                        .glassSurface(
                            shape = pillShape,
                            elevation = GlassElevation.Elevated,
                            solidColor = colorPalette.elevatedBackground2,
                            topEdgeOnly = false,
                            useBackdropBlur = true
                        )
                        .clickable(onClick = layoutState::collapseSoft)
                        .padding(horizontal = 12.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    QueueIconToggle(
                        icon = R.drawable.infinite,
                        state = queueLoopEnabled,
                        toggleState = { queueLoopEnabled = !queueLoopEnabled },
                        contentDescription = if (queueLoopEnabled) "Loop on" else "Loop off",
                        inactiveBackgroundColor = colorPalette.elevatedPlayerBarSurface
                    )

                    QueueIconToggle(
                        icon = R.drawable.radio,
                        state = autoQueueRadio,
                        toggleState = { autoQueueRadio = !autoQueueRadio },
                        contentDescription = if (autoQueueRadio) "Auto-radio on" else "Auto-radio off",
                        inactiveBackgroundColor = colorPalette.elevatedPlayerBarSurface
                    )
                }

                Image(
                    painter = painterResource(R.drawable.chevron_down),
                    contentDescription = "Collapse queue",
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(20.dp)
                )

                BasicText(
                    text = "${windows.size} songs",
                    style = typography.xxs.medium,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .glassSurface(
                            shape = RoundedCornerShape(16.dp),
                            elevation = GlassElevation.Subtle,
                            solidColor = colorPalette.elevatedPlayerBarSurface
                        )
                        .clickable {
                            val mediaItems = windows.map { it.mediaItem }

                            fun addToPlaylist(playlist: Playlist, index: Int) {
                                transaction {
                                    val playlistId =
                                        Database.insert(playlist).takeIf { it != -1L } ?: playlist.id
                                    mediaItems.forEach { Database.insert(it) }
                                    Database.insertSongPlaylistMaps(
                                        mediaItems.mapIndexed { offset, mediaItem ->
                                            SongPlaylistMap(
                                                songId = mediaItem.mediaId,
                                                playlistId = playlistId,
                                                position = index + offset
                                            )
                                        }
                                    )
                                }
                            }

                            menuState.display {
                                var isCreatingNewPlaylist by rememberSaveable {
                                    mutableStateOf(false)
                                }

                                val playlistPreviews by remember {
                                    Database.playlistPreviews(
                                        sortBy = PlaylistSortBy.DateAdded,
                                        sortOrder = SortOrder.Descending
                                    )
                                }.collectAsState(initial = null, context = Dispatchers.IO)

                                LaunchedEffect(playlistPreviews == null) {
                                    if (playlistPreviews?.isEmpty() == true) {
                                        isCreatingNewPlaylist = true
                                    }
                                }

                                if (isCreatingNewPlaylist) {
                                    TextFieldDialog(
                                        hintText = "Enter the playlist name",
                                        onDismiss = { isCreatingNewPlaylist = false },
                                        onDone = { text ->
                                            menuState.hide()
                                            addToPlaylist(Playlist(name = text), 0)
                                        }
                                    )
                                }

                                Menu {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .padding(horizontal = 24.dp, vertical = 8.dp)
                                            .fillMaxWidth()
                                    ) {
                                        BasicText(
                                            text = "Add queue to playlist",
                                            style = typography.m.semiBold,
                                            overflow = TextOverflow.Ellipsis,
                                            maxLines = 2,
                                            modifier = Modifier.weight(weight = 2f, fill = false)
                                        )

                                        Spacer(modifier = Modifier.width(8.dp))

                                        SecondaryTextButton(
                                            text = "New playlist",
                                            onClick = { isCreatingNewPlaylist = true },
                                            alternative = true,
                                            modifier = Modifier.weight(weight = 1f, fill = false)
                                        )
                                    }

                                    if (playlistPreviews?.isEmpty() == true) {
                                        Spacer(modifier = Modifier.height(160.dp))
                                    }

                                    playlistPreviews?.forEach { playlistPreview ->
                                        MenuEntry(
                                            icon = R.drawable.playlist,
                                            text = playlistPreview.playlist.name,
                                            secondaryText = "${playlistPreview.songCount} songs",
                                            onClick = {
                                                menuState.hide()
                                                addToPlaylist(
                                                    playlistPreview.playlist,
                                                    playlistPreview.songCount
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
                }
            }
        }
    }
}

@Composable
private fun QueueIconToggle(
    @DrawableRes icon: Int,
    state: Boolean,
    toggleState: () -> Unit,
    contentDescription: String,
    inactiveBackgroundColor: Color,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = PillMotion.FloatSpring,
        label = "queueToggleScale"
    )
    val iconColor by animateColorAsState(
        targetValue = if (state) colorPalette.onAccent else colorPalette.textSecondary,
        label = "queueToggleIconColor"
    )
    val backgroundColor by animateColorAsState(
        targetValue = if (state) colorPalette.accent else inactiveBackgroundColor,
        label = "queueToggleBgColor"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(38.dp)
            .glassSurface(
                shape = CircleShape,
                elevation = if (state) GlassElevation.Accent else GlassElevation.Subtle,
                solidColor = backgroundColor
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = toggleState
            )
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(iconColor),
            modifier = Modifier.size(18.dp)
        )
    }
}
