package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaMetadata
import coil3.compose.AsyncImage
import com.valentinilk.shimmer.shimmer
import com.pardeepshyoran.kugou.KuGou
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.components.themed.TextPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.LocalGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.glassBackdropSource
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropState
import com.pardeepshyoran.vimusic.ui.styling.shimmer
import com.pardeepshyoran.vimusic.utils.DEFAULT_LYRICS_FONT_SIZE_SP
import com.pardeepshyoran.vimusic.utils.MAX_LYRICS_FONT_SIZE_SP
import com.pardeepshyoran.vimusic.utils.MIN_LYRICS_FONT_SIZE_SP
import com.pardeepshyoran.vimusic.utils.SynchronizedLyrics
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.clampLyricsFontSize
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid12
import com.pardeepshyoran.vimusic.utils.lyricsFontSizeKey
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.seekPositionForSentence
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.thumbnail
import com.pardeepshyoran.vimusic.utils.verticalFadingEdge
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LyricsDialog(
    mediaId: String,
    mediaMetadataProvider: () -> MediaMetadata,
    durationProvider: () -> Long,
    ensureSongInserted: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val (colorPalette, typography, thumbnailShape) = LocalAppearance.current
        val context = LocalContext.current
        val currentView = LocalView.current
        val clipboard = LocalClipboard.current
        val coroutineScope = rememberCoroutineScope()
        val player = LocalPlayerServiceBinder.current?.player

        val state = rememberLyricsState(
            mediaId = mediaId,
            isActive = true,
            mediaMetadataProvider = mediaMetadataProvider,
            durationProvider = durationProvider,
            ensureSongInserted = ensureSongInserted
        )

        var lyricsFontSize by rememberPreference(lyricsFontSizeKey, DEFAULT_LYRICS_FONT_SIZE_SP)
        val clampedFontSize = clampLyricsFontSize(lyricsFontSize)

        var isEditing by remember(mediaId, state.isShowingSynchronizedLyrics) {
            mutableStateOf(false)
        }

        if (state.isShowingSynchronizedLyrics) {
            DisposableEffect(currentView) {
                currentView.keepScreenOn = true
                onDispose {
                    currentView.keepScreenOn = false
                }
            }
        }

        if (isEditing) {
            TextFieldDialog(
                hintText = "Enter the lyrics",
                initialTextInput = state.text ?: "",
                singleLine = false,
                maxLines = 10,
                isTextInputValid = { true },
                onDismiss = { isEditing = false },
                onDone = state::editLyrics
            )
        }

        val mediaMetadata = mediaMetadataProvider()
        val backdropState = rememberGlassBackdropState()
        val backdropProvider = rememberGlassBackdropProvider(backdropState)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorPalette.background0)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBackdropSource(backdropState)
            ) {
                AsyncImage(
                    model = mediaMetadata.artworkUri.thumbnail(512),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.16f)
                        .let {
                            if (isAtLeastAndroid12) {
                                it.blur(24.dp)
                            } else {
                                it
                            }
                        }
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to colorPalette.background0.copy(alpha = 0.72f),
                                0.5f to colorPalette.background0.copy(alpha = 0.58f),
                                1f to colorPalette.background0.copy(alpha = 0.90f)
                            )
                        )
                )
            }

            CompositionLocalProvider(LocalGlassBackdropProvider provides backdropProvider) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    AsyncImage(
                        model = mediaMetadata.artworkUri.thumbnail(128),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(thumbnailShape)
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        BasicText(
                            text = mediaMetadata.title?.toString().orEmpty(),
                            style = typography.s.semiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        BasicText(
                            text = mediaMetadata.artist?.toString().orEmpty(),
                            style = typography.xs.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    state.syncedSourceLabel?.takeIf { state.isShowingSynchronizedLyrics }?.let { source ->
                        BasicText(
                            text = source,
                            style = typography.xxs.medium.secondary,
                            modifier = Modifier
                                .glassSurface(
                                    shape = RoundedCornerShape(8.dp),
                                    elevation = GlassElevation.Subtle,
                                    solidColor = colorPalette.background1,
                                    useBackdropBlur = true
                                )
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }

                    val syncedToggleColor = if (state.isShowingSynchronizedLyrics) colorPalette.text else colorPalette.textSecondary
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .glassSurface(
                                shape = RoundedCornerShape(16.dp),
                                elevation = GlassElevation.Elevated,
                                solidColor = colorPalette.background1,
                                useBackdropBlur = true
                            )
                            .clickable {
                                state.isShowingSynchronizedLyrics = !state.isShowingSynchronizedLyrics
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .animateContentSize()
                    ) {
                        Image(
                            painter = painterResource(
                                if (state.isShowingSynchronizedLyrics) R.drawable.subtitles_filled
                                else R.drawable.subtitles
                            ),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(syncedToggleColor),
                            modifier = Modifier.size(16.dp)
                        )
                        Row {
                            BasicText(
                                text = "Synced ",
                                style = typography.xxs.medium.color(syncedToggleColor)
                            )
                            AnimatedContent(
                                targetState = state.isShowingSynchronizedLyrics,
                                transitionSpec = {
                                    val slideDirection =
                                        if (targetState) AnimatedContentTransitionScope.SlideDirection.Up
                                        else AnimatedContentTransitionScope.SlideDirection.Down

                                    ContentTransform(
                                        targetContentEnter = slideIntoContainer(slideDirection) + fadeIn(),
                                        initialContentExit = slideOutOfContainer(slideDirection) + fadeOut()
                                    )
                                },
                                label = ""
                            ) {
                                BasicText(
                                    text = if (it) "on" else "off",
                                    style = typography.xxs.medium.color(syncedToggleColor)
                                )
                            }
                        }
                    }

                    IconButton(
                        icon = R.drawable.close,
                        color = colorPalette.text,
                        onClick = onDismiss,
                        contentDescription = "Close lyrics",
                        modifier = Modifier
                            .padding(4.dp)
                            .size(20.dp)
                    )
                }

                // Body
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isError && state.text == null,
                        enter = slideInVertically { -it },
                        exit = slideOutVertically { -it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        BasicText(
                            text = "An error has occurred while fetching the ${if (state.isShowingSynchronizedLyrics) "synchronized " else ""}lyrics",
                            style = typography.xs.center.medium.color(colorPalette.text),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .glassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = GlassElevation.Subtle,
                                    solidColor = colorPalette.background1.copy(alpha = 0.85f),
                                    useBackdropBlur = true
                                )
                                .padding(all = 8.dp)
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.text?.let(String::isEmpty) ?: false,
                        enter = slideInVertically { -it },
                        exit = slideOutVertically { -it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        BasicText(
                            text = "${if (state.isShowingSynchronizedLyrics) "Synchronized l" else "L"}yrics are not available for this song",
                            style = typography.xs.center.medium.color(colorPalette.text),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .glassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = GlassElevation.Subtle,
                                    solidColor = colorPalette.background1.copy(alpha = 0.85f),
                                    useBackdropBlur = true
                                )
                                .padding(all = 8.dp)
                        )
                    }

                    val text = state.text
                    val parsedSentences = remember(text, state.isShowingSynchronizedLyrics) {
                        if (state.isShowingSynchronizedLyrics && !text.isNullOrEmpty()) {
                            KuGou.Lyrics(text).sentences
                        } else {
                            emptyList()
                        }
                    }
                    val hasValidSyncedSentences = remember(parsedSentences) {
                        parsedSentences.any { it.second.isNotBlank() }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isShowingSynchronizedLyrics &&
                            !text.isNullOrEmpty() &&
                            !hasValidSyncedSentences,
                        enter = slideInVertically { -it },
                        exit = slideOutVertically { -it },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        BasicText(
                            text = "No valid LRC timestamps found; showing plain lyrics",
                            style = typography.xs.center.medium.color(colorPalette.text),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .glassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = GlassElevation.Subtle,
                                    solidColor = colorPalette.background1.copy(alpha = 0.85f),
                                    useBackdropBlur = true
                                )
                                .padding(all = 8.dp)
                        )
                    }

                    if (!text.isNullOrEmpty()) {
                        if (state.isShowingSynchronizedLyrics && hasValidSyncedSentences) {
                            val synchronizedLyrics = remember(parsedSentences, player) {
                                SynchronizedLyrics(
                                    sentences = parsedSentences,
                                    offsetMsProvider = { state.offsetMs },
                                    positionProvider = { (player?.currentPosition ?: 0L) + 50 }
                                )
                            }

                            val lazyListState = rememberLazyListState(
                                initialFirstVisibleItemIndex = synchronizedLyrics.index
                            )

                            var viewportHeightPx by remember { mutableStateOf(0) }
                            var isUserDragging by remember { mutableStateOf(false) }
                            var lastUserInteractionAt by remember { mutableStateOf(0L) }
                            var lastAutoScrolledIndex by remember(synchronizedLyrics) {
                                mutableStateOf(-1)
                            }

                            val nestedScrollConnection = remember {
                                object : NestedScrollConnection {
                                    override fun onPreScroll(
                                        available: Offset,
                                        source: NestedScrollSource
                                    ): Offset {
                                        if (source == NestedScrollSource.UserInput) {
                                            lastUserInteractionAt = System.currentTimeMillis()
                                        }
                                        return Offset.Zero
                                    }
                                }
                            }

                            LaunchedEffect(lazyListState) {
                                lazyListState.interactionSource.interactions.collect { interaction ->
                                    when (interaction) {
                                        is DragInteraction.Start -> {
                                            isUserDragging = true
                                            lastUserInteractionAt = System.currentTimeMillis()
                                        }

                                        is DragInteraction.Stop,
                                        is DragInteraction.Cancel -> {
                                            isUserDragging = false
                                            lastUserInteractionAt = System.currentTimeMillis()
                                        }
                                    }
                                }
                            }

                            LaunchedEffect(synchronizedLyrics, player, viewportHeightPx, state.offsetMs) {
                                while (isActive) {
                                    delay(50)
                                    val indexChanged = synchronizedLyrics.update()
                                    val isUserScrollingRecently = isUserDragging ||
                                        (System.currentTimeMillis() - lastUserInteractionAt < 2500L)
                                    val needsCentering = (indexChanged || lastAutoScrolledIndex != synchronizedLyrics.index) &&
                                        viewportHeightPx > 0
                                    if (needsCentering && !isUserScrollingRecently) {
                                        lastAutoScrolledIndex = synchronizedLyrics.index
                                        lazyListState.animateScrollToItem(
                                            index = synchronizedLyrics.index,
                                            scrollOffset = -viewportHeightPx / 3
                                        )
                                    }
                                }
                            }

                            LazyColumn(
                                state = lazyListState,
                                contentPadding = PaddingValues(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onSizeChanged { viewportHeightPx = it.height }
                                    .nestedScroll(nestedScrollConnection)
                                    .verticalFadingEdge()
                            ) {
                                itemsIndexed(items = synchronizedLyrics.sentences) { index, sentence ->
                                    val isActiveLine = index == synchronizedLyrics.index
                                    val isBlankLine = sentence.second.isBlank()

                                    BasicText(
                                        text = sentence.second,
                                        style = typography.s
                                            .copy(fontSize = clampedFontSize.sp)
                                            .center
                                            .let { if (isActiveLine) it.semiBold else it.medium }
                                            .color(if (isActiveLine) colorPalette.text else colorPalette.textDisabled),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 2.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = player != null && !isBlankLine) {
                                                seekPositionForSentence(
                                                    synchronizedLyrics.sentences,
                                                    index,
                                                    state.offsetMs
                                                )?.let { pos ->
                                                    player?.seekTo(pos)
                                                    synchronizedLyrics.update()
                                                    isUserDragging = false
                                                    lastUserInteractionAt = 0L
                                                    lastAutoScrolledIndex = -1
                                                }
                                            }
                                            .padding(vertical = 8.dp, horizontal = 12.dp)
                                    )
                                }
                            }
                        } else {
                            SelectionContainer(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalFadingEdge()
                                    .verticalScroll(rememberScrollState())
                                    .padding(
                                        top = if (state.isShowingSynchronizedLyrics && !hasValidSyncedSentences) 48.dp else 32.dp,
                                        bottom = 32.dp,
                                        start = 24.dp,
                                        end = 24.dp
                                    )
                            ) {
                                BasicText(
                                    text = text,
                                    style = typography.s
                                        .copy(fontSize = clampedFontSize.sp)
                                        .center
                                        .medium
                                        .color(colorPalette.text),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    if (state.isLoading) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.shimmer()
                        ) {
                            repeat(6) {
                                TextPlaceholder(
                                    color = colorPalette.shimmer,
                                    modifier = Modifier.alpha(1f - it * 0.12f)
                                )
                            }
                        }
                    }
                }

                // Timing offset row (synced lyrics only)
                if (state.isShowingSynchronizedLyrics && !state.text.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassSurface(
                                shape = RectangleShape,
                                elevation = GlassElevation.Elevated,
                                solidColor = colorPalette.background1.copy(alpha = 0.72f),
                                topEdgeOnly = true,
                                useBackdropBlur = true
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        BasicText(
                            text = "Sync:",
                            style = typography.xxs.medium.secondary
                        )
                        listOf(-500L to "-0.5s", -100L to "-0.1s").forEach { (delta, label) ->
                            BasicText(
                                text = label,
                                style = typography.xxs.semiBold.color(colorPalette.text),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { state.updateOffsetMs(state.offsetMs + delta) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        BasicText(
                            text = String.format(Locale.US, "%+.1fs", state.offsetMs / 1000f),
                            style = typography.xxs.semiBold.color(
                                if (state.offsetMs != 0L) colorPalette.accent else colorPalette.text
                            ),
                            modifier = Modifier
                                .glassSurface(
                                    shape = RoundedCornerShape(8.dp),
                                    elevation = GlassElevation.Subtle,
                                    solidColor = colorPalette.background0.copy(alpha = 0.7f)
                                )
                                .clickable(enabled = state.offsetMs != 0L) { state.updateOffsetMs(0L) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        listOf(100L to "+0.1s", 500L to "+0.5s").forEach { (delta, label) ->
                            BasicText(
                                text = label,
                                style = typography.xxs.semiBold.color(colorPalette.text),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { state.updateOffsetMs(state.offsetMs + delta) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Footer
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassSurface(
                            shape = RectangleShape,
                            elevation = GlassElevation.Elevated,
                            solidColor = colorPalette.background1.copy(alpha = 0.85f),
                            topEdgeOnly = true,
                            useBackdropBlur = true
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val canDecrease = clampedFontSize > MIN_LYRICS_FONT_SIZE_SP
                        val canIncrease = clampedFontSize < MAX_LYRICS_FONT_SIZE_SP

                        BasicText(
                            text = "A-",
                            style = typography.xs.semiBold.color(
                                if (canDecrease) colorPalette.text else colorPalette.textDisabled
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = canDecrease) {
                                    lyricsFontSize = clampLyricsFontSize(clampedFontSize - 2f)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )

                        BasicText(
                            text = "${clampedFontSize.toInt()}sp",
                            style = typography.xxs.medium.secondary,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )

                        BasicText(
                            text = "A+",
                            style = typography.xs.semiBold.color(
                                if (canIncrease) colorPalette.text else colorPalette.textDisabled
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = canIncrease) {
                                    lyricsFontSize = clampLyricsFontSize(clampedFontSize + 2f)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    val hasPlainLyrics = !state.text.isNullOrBlank()
                    val canRefetch = !state.isLoading

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        IconButton(
                            icon = R.drawable.copy,
                            color = colorPalette.text,
                            enabled = hasPlainLyrics,
                            onClick = { coroutineScope.launch { state.copyLyrics(clipboard, context) } },
                            contentDescription = "Copy lyrics",
                            modifier = Modifier
                                .alpha(if (hasPlainLyrics) 1f else 0.4f)
                                .padding(8.dp)
                                .size(20.dp)
                        )

                        IconButton(
                            icon = R.drawable.share_social,
                            color = colorPalette.text,
                            enabled = hasPlainLyrics,
                            onClick = { state.shareLyrics(context) },
                            contentDescription = "Share lyrics",
                            modifier = Modifier
                                .alpha(if (hasPlainLyrics) 1f else 0.4f)
                                .padding(8.dp)
                                .size(20.dp)
                        )

                        IconButton(
                            icon = R.drawable.pencil,
                            color = colorPalette.text,
                            onClick = { isEditing = true },
                            contentDescription = "Edit lyrics",
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )

                        IconButton(
                            icon = R.drawable.refresh,
                            color = colorPalette.text,
                            enabled = canRefetch,
                            onClick = state::refetchLyrics,
                            contentDescription = "Refresh lyrics",
                            modifier = Modifier
                                .alpha(if (canRefetch) 1f else 0.4f)
                                .padding(8.dp)
                                .size(20.dp)
                        )

                        IconButton(
                            icon = R.drawable.search,
                            color = colorPalette.text,
                            onClick = { state.searchOnline(context) },
                            contentDescription = "Search lyrics online",
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp)
                        )
                    }
                }
            }
            }
        }
    }
}
