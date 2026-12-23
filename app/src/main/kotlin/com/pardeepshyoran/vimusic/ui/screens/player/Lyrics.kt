package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import com.valentinilk.shimmer.shimmer
import com.pardeepshyoran.kugou.KuGou
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.Menu
import com.pardeepshyoran.vimusic.ui.components.themed.MenuEntry
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.components.themed.TextPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.DefaultDarkColorPalette
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.PureBlackColorPalette
import com.pardeepshyoran.vimusic.ui.styling.onOverlayShimmer
import com.pardeepshyoran.vimusic.utils.SynchronizedLyrics
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.seekPositionForSentence
import com.pardeepshyoran.vimusic.utils.verticalFadingEdge
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun Lyrics(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    size: Dp,
    mediaMetadataProvider: () -> MediaMetadata,
    durationProvider: () -> Long,
    ensureSongInserted: () -> Unit,
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    isActive: Boolean = isDisplayed
) {
    AnimatedVisibility(
        visible = isDisplayed,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val (colorPalette, typography) = LocalAppearance.current
        val context = LocalContext.current
        val menuState = LocalMenuState.current
        val currentView = LocalView.current

        val state = rememberLyricsState(
            mediaId = mediaId,
            isActive = isActive,
            mediaMetadataProvider = mediaMetadataProvider,
            durationProvider = durationProvider,
            ensureSongInserted = ensureSongInserted
        )

        var isEditing by remember(mediaId, state.isShowingSynchronizedLyrics) {
            mutableStateOf(false)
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

        if (state.isShowingSynchronizedLyrics) {
            DisposableEffect(currentView) {
                currentView.keepScreenOn = true
                onDispose {
                    currentView.keepScreenOn = false
                }
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDismiss() }
                    )
                }
                .fillMaxSize()
                .background(Color.Black.copy(0.8f))
        ) {
            AnimatedVisibility(
                visible = state.isError && state.text == null,
                enter = slideInVertically { -it },
                exit = slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
            ) {
                BasicText(
                    text = "An error has occurred while fetching the ${if (state.isShowingSynchronizedLyrics) "synchronized " else ""}lyrics",
                    style = typography.xs.center.medium.color(PureBlackColorPalette.text),
                    modifier = Modifier
                        .background(Color.Black.copy(0.4f))
                        .padding(all = 8.dp)
                        .fillMaxWidth()
                )
            }

            AnimatedVisibility(
                visible = state.text?.let(String::isEmpty) ?: false,
                enter = slideInVertically { -it },
                exit = slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
            ) {
                BasicText(
                    text = "${if (state.isShowingSynchronizedLyrics) "Synchronized l" else "L"}yrics are not available for this song",
                    style = typography.xs.center.medium.color(PureBlackColorPalette.text),
                    modifier = Modifier
                        .background(Color.Black.copy(0.4f))
                        .padding(all = 8.dp)
                        .fillMaxWidth()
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

            AnimatedVisibility(
                visible = state.isShowingSynchronizedLyrics &&
                    !text.isNullOrEmpty() &&
                    !hasValidSyncedSentences,
                enter = slideInVertically { -it },
                exit = slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
            ) {
                BasicText(
                    text = "No valid LRC timestamps found; showing plain lyrics",
                    style = typography.xs.center.medium.color(PureBlackColorPalette.text),
                    modifier = Modifier
                        .background(Color.Black.copy(0.4f))
                        .padding(all = 8.dp)
                        .fillMaxWidth()
                )
            }

            if (text?.isNotEmpty() == true) {
                if (state.isShowingSynchronizedLyrics && hasValidSyncedSentences) {
                    val density = LocalDensity.current
                    val player = LocalPlayerServiceBinder.current?.player

                    if (player != null) {
                        val synchronizedLyrics = remember(parsedSentences, player) {
                            SynchronizedLyrics(
                                sentences = parsedSentences,
                                offsetMsProvider = { state.offsetMs },
                                positionProvider = { player.currentPosition + 50 }
                            )
                        }

                        val lazyListState = rememberLazyListState(
                            synchronizedLyrics.index,
                            with(density) { size.roundToPx() } / 6
                        )

                        var isUserDragging by remember { mutableStateOf(false) }
                        var lastUserInteractionAt by remember { mutableStateOf(0L) }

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

                        LaunchedEffect(synchronizedLyrics, state.offsetMs) {
                            val center = with(density) { size.roundToPx() } / 6

                            while (isActive) {
                                delay(50)
                                val indexChanged = synchronizedLyrics.update()
                                val isUserScrollingRecently = isUserDragging ||
                                    (System.currentTimeMillis() - lastUserInteractionAt < 2500L)
                                if (indexChanged && !isUserScrollingRecently) {
                                    lazyListState.animateScrollToItem(
                                        synchronizedLyrics.index,
                                        center
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            state = lazyListState,
                            userScrollEnabled = true,
                            contentPadding = PaddingValues(vertical = size / 2),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .nestedScroll(nestedScrollConnection)
                                .verticalFadingEdge()
                        ) {
                            itemsIndexed(items = synchronizedLyrics.sentences) { index, sentence ->
                                val isBlankLine = sentence.second.isBlank()
                                BasicText(
                                    text = sentence.second,
                                    style = typography.xs.center.medium.color(
                                        if (index == synchronizedLyrics.index) PureBlackColorPalette.text
                                        else PureBlackColorPalette.textDisabled
                                    ),
                                    modifier = Modifier
                                        .then(
                                            if (!isBlankLine) {
                                                Modifier.clickable {
                                                    seekPositionForSentence(
                                                        synchronizedLyrics.sentences,
                                                        index,
                                                        state.offsetMs
                                                    )?.let { pos ->
                                                        player.seekTo(pos)
                                                        synchronizedLyrics.update()
                                                        isUserDragging = false
                                                        lastUserInteractionAt = 0L
                                                    }
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(vertical = 4.dp, horizontal = 32.dp)
                                )
                            }
                        }
                    } else {
                        BasicText(
                            text = parsedSentences
                                .mapNotNull { it.second.takeIf(String::isNotBlank) }
                                .joinToString("\n"),
                            style = typography.xs.center.medium.color(PureBlackColorPalette.text),
                            modifier = Modifier
                                .verticalFadingEdge()
                                .verticalScroll(rememberScrollState())
                                .fillMaxWidth()
                                .padding(vertical = size / 4, horizontal = 32.dp)
                        )
                    }
                } else {
                    BasicText(
                        text = text,
                        style = typography.xs.center.medium.color(PureBlackColorPalette.text),
                        modifier = Modifier
                            .verticalFadingEdge()
                            .verticalScroll(rememberScrollState())
                            .fillMaxWidth()
                            .padding(vertical = size / 4, horizontal = 32.dp)
                    )
                }
            }

            if (state.isLoading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .shimmer()
                ) {
                    repeat(4) {
                        TextPlaceholder(
                            color = colorPalette.onOverlayShimmer,
                            modifier = Modifier
                                .alpha(1f - it * 0.2f)
                        )
                    }
                }
            }

            if (onExpand != null) {
                IconButton(
                    icon = R.drawable.expand,
                    color = DefaultDarkColorPalette.text,
                    onClick = onExpand,
                    contentDescription = "Expand lyrics",
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(all = 12.dp)
                        .size(20.dp)
                )
            }

            IconButton(
                icon = R.drawable.ellipsis_horizontal,
                color = DefaultDarkColorPalette.text,
                contentDescription = "Lyrics options",
                onClick = {
                    menuState.display {
                        Menu {
                            if (onExpand != null) {
                                MenuEntry(
                                    icon = R.drawable.expand,
                                    text = "Expand lyrics",
                                    onClick = {
                                        menuState.hide()
                                        onExpand()
                                    }
                                )
                            }

                            MenuEntry(
                                icon = if (state.isShowingSynchronizedLyrics) R.drawable.subtitles_filled else R.drawable.subtitles,
                                text = "Show ${if (state.isShowingSynchronizedLyrics) "un" else ""}synchronized lyrics",
                                secondaryText = if (state.isShowingSynchronizedLyrics) {
                                    state.syncedSourceLabel?.let { "Source: $it" }
                                } else {
                                    "LRCLIB / KuGou"
                                },
                                onClick = {
                                    menuState.hide()
                                    state.isShowingSynchronizedLyrics =
                                        !state.isShowingSynchronizedLyrics
                                }
                            )

                            MenuEntry(
                                icon = R.drawable.pencil,
                                text = "Edit lyrics",
                                onClick = {
                                    menuState.hide()
                                    isEditing = true
                                }
                            )

                            MenuEntry(
                                icon = R.drawable.search,
                                text = "Search lyrics online",
                                onClick = {
                                    menuState.hide()
                                    state.searchOnline(context)
                                }
                            )

                            MenuEntry(
                                icon = R.drawable.refresh,
                                text = "Fetch lyrics again",
                                enabled = !state.isLoading,
                                onClick = {
                                    menuState.hide()
                                    state.refetchLyrics()
                                }
                            )
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(all = 12.dp)
                    .size(20.dp)
            )
        }
    }
}
