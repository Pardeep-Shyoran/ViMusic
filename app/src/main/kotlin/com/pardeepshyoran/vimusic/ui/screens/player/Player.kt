package com.pardeepshyoran.vimusic.ui.screens.player

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.compose.routing.OnGlobalRoute
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.PlayerLayout
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.service.PlayerService
import com.pardeepshyoran.vimusic.ui.components.BottomSheet
import com.pardeepshyoran.vimusic.ui.components.BottomSheetState
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.rememberBottomSheetState
import com.pardeepshyoran.vimusic.ui.styling.rememberThemeRipple
import com.pardeepshyoran.vimusic.ui.components.themed.BaseMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.modifiers.onSwipe
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.LocalGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.PureBlackColorPalette
import com.pardeepshyoran.vimusic.ui.styling.collapsedPlayerProgressBar
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.elevatedPlayerBarSurface
import com.pardeepshyoran.vimusic.ui.styling.glassBackdropSource
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropState
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.DisposableListener
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.formatPlaybackBadgeText
import com.pardeepshyoran.vimusic.utils.horizontalSwipeToCloseKey
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid12
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.isPlaybackModified
import com.pardeepshyoran.vimusic.utils.isShowingPrevButtonCollapsedKey
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.playbackPitchKey
import com.pardeepshyoran.vimusic.utils.playbackSpeedKey
import com.pardeepshyoran.vimusic.utils.playerLayoutKey
import com.pardeepshyoran.vimusic.utils.positionAndDurationState
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.seamlessPlay
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.shouldBePlaying
import com.pardeepshyoran.vimusic.utils.thumbnail
import com.pardeepshyoran.vimusic.utils.toast
import com.pardeepshyoran.vimusic.utils.trackLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.volumeBoostKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.absoluteValue

@OptIn(UnstableApi::class)
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun Player(
    layoutState: BottomSheetState,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp
    )
) {
    val menuState = LocalMenuState.current

    val (colorPalette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current

    binder?.player ?: return

    val playerLayout by rememberPreference(playerLayoutKey, PlayerLayout.New)
    var trackLoopEnabled by rememberPreference(trackLoopEnabledKey, false)
    val isShowingPrevButtonCollapsed by rememberPreference(isShowingPrevButtonCollapsedKey, false)
    val horizontalSwipeToClose by rememberPreference(horizontalSwipeToCloseKey, false)
    val playbackSpeed by rememberPreference(playbackSpeedKey, DEFAULT_PLAYBACK_SPEED)
    val playbackPitch by rememberPreference(playbackPitchKey, DEFAULT_PLAYBACK_PITCH)
    val volumeBoost by rememberPreference(volumeBoostKey, 0)
    val onEnterPipMode = LocalOnEnterPipMode.current

    var nullableMediaItem by remember {
        mutableStateOf(binder.player.currentMediaItem, neverEqualPolicy())
    }

    var shouldBePlaying by remember {
        mutableStateOf(binder.player.shouldBePlaying)
    }

    binder.player.DisposableListener {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                nullableMediaItem = mediaItem
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                shouldBePlaying = binder.player.shouldBePlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                shouldBePlaying = binder.player.shouldBePlaying
            }
        }
    }

    val mediaItem = nullableMediaItem ?: return

    var likedAt by remember(mediaItem.mediaId) {
        mutableStateOf<Long?>(null)
    }

    LaunchedEffect(mediaItem.mediaId) {
        Database.likedAt(mediaItem.mediaId).distinctUntilChanged().collect { likedAt = it }
    }

    val toggleLike: () -> Unit = {
        val currentMediaItem = binder.player.currentMediaItem
        val targetLikedAt = if (likedAt == null) System.currentTimeMillis() else null
        query {
            if (Database.like(mediaItem.mediaId, targetLikedAt) == 0) {
                currentMediaItem
                    ?.takeIf { it.mediaId == mediaItem.mediaId }
                    ?.let {
                        Database.insert(it, Song::toggleLike)
                    }
            }
        }
    }

    val positionAndDuration by binder.player.positionAndDurationState()

    val windowInsets = WindowInsets.systemBars

    val horizontalBottomPaddingValues = windowInsets
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).asPaddingValues()

    OnGlobalRoute {
        if (layoutState.isExpanded) layoutState.collapseSoft()
    }

    BottomSheet(
        state = layoutState,
        modifier = modifier,
        collapsedHorizontalPadding = Dimensions.floatingPillHorizontalPadding,
        collapsedBottomPadding = Dimensions.floatingPillBottomPadding,
        collapsedCornerRadius = Dimensions.floatingPillCornerRadius,
        expandedCornerRadius = 12.dp,
        onDismiss = {
            binder.stopRadio()
            binder.player.clearMediaItems()
        },
        collapsedContent = {
            val pillShape = RoundedCornerShape(Dimensions.floatingPillCornerRadius)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontalBottomPaddingValues)
                    .let {
                        if (horizontalSwipeToClose) {
                            it.onSwipe(
                                animateOffset = true,
                                animationSpec = PillMotion.FloatSpring,
                                onSwipeOut = { animationJob ->
                                    animationJob.join()
                                    binder.stopRadio()
                                    binder.player.clearMediaItems()
                                    layoutState.dismissSoft()
                                }
                            )
                        } else {
                            it
                        }
                    }
                    .glassSurface(
                        shape = pillShape,
                        elevation = GlassElevation.Elevated,
                        solidColor = colorPalette.background1,
                        topEdgeOnly = false,
                        useBackdropBlur = true
                    )
                    .drawBehind {
                        val progressFraction = (positionAndDuration.first.toFloat() / positionAndDuration.second.absoluteValue)
                            .takeIf { it.isFinite() }
                            ?.coerceIn(0f, 1f)
                            ?: 0f
                        val fillWidth = size.width * progressFraction

                        // Classic full-height tinted progress fill (clipped inside capsule)
                        if (fillWidth > 0f) {
                            drawRect(
                                color = colorPalette.collapsedPlayerProgressBar,
                                topLeft = Offset.Zero,
                                size = Size(width = fillWidth, height = size.height)
                            )
                            if (fillWidth < size.width) {
                                drawLine(
                                    color = Color.White.copy(alpha = if (colorPalette.isDark) 0.14f else 0.35f),
                                    start = Offset(fillWidth, 0f),
                                    end = Offset(fillWidth, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }
                    }
                    .padding(start = 8.dp, end = 12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(Dimensions.collapsedPlayer)
                ) {
                    AsyncImage(
                        model = mediaItem.mediaMetadata.artworkUri.thumbnail(Dimensions.thumbnails.song.px),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .clip(CircleShape)
                            .size(48.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .height(Dimensions.collapsedPlayer)
                        .weight(1f)
                ) {
                    AnimatedContent(
                        targetState = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                        label = "",
                        transitionSpec = { fadeIn() togetherWith fadeOut() }
                    ) { text ->
                        BasicText(
                            text = text,
                            style = typography.xs.semiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AnimatedContent(
                        targetState = mediaItem.mediaMetadata.artist?.toString().orEmpty(),
                        label = "",
                        transitionSpec = { fadeIn() togetherWith fadeOut() }
                    ) { text ->
                        BasicText(
                            text = text,
                            style = typography.xs.semiBold.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(
                    modifier = Modifier
                        .width(2.dp)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(Dimensions.collapsedPlayer)
                ) {
                    AnimatedVisibility(visible = isShowingPrevButtonCollapsed) {
                        IconButton(
                            icon = R.drawable.play_skip_back,
                            color = colorPalette.text,
                            onClick = { binder.player.forceSeekToPrevious() },
                            contentDescription = "Previous",
                            modifier = Modifier
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                .size(20.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(
                                onClick = {
                                    if (shouldBePlaying) {
                                        binder.player.pause()
                                    } else {
                                        if (binder.player.playbackState == Player.STATE_IDLE) {
                                            binder.player.prepare()
                                        }
                                        binder.player.play()
                                    }
                                },
                                indication = rememberThemeRipple(bounded = false),
                                interactionSource = remember { MutableInteractionSource() }
                            )
                    ) {
                        AnimatedPlayPauseButton(
                            playing = shouldBePlaying,
                            color = colorPalette.text,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                .size(23.dp)
                        )
                    }

                    IconButton(
                        icon = R.drawable.play_skip_forward,
                        color = colorPalette.text,
                        onClick = binder.player::forceSeekToNext,
                        contentDescription = "Next",
                        modifier = Modifier
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                            .size(20.dp)
                    )
                }
            }
        }
    ) {
        var isShowingLyrics by rememberSaveable {
            mutableStateOf(false)
        }

        var isShowingLyricsDialog by rememberSaveable {
            mutableStateOf(false)
        }

        var isShowingPlaybackSettingsDialog by rememberSaveable {
            mutableStateOf(false)
        }

        var isShowingSleepTimerDialog by rememberSaveable {
            mutableStateOf(false)
        }

        var isShowingEqualizerDialog by rememberSaveable {
            mutableStateOf(false)
        }

        var isShowingStatsForNerds by rememberSaveable {
            mutableStateOf(false)
        }

        val playerBottomSheetState = rememberBottomSheetState(
            Dimensions.collapsedPlayer + horizontalBottomPaddingValues.calculateBottomPadding() + Dimensions.floatingPillBottomPadding,
            layoutState.expandedBound
        )

        val glassEnabled = isGlassSurface
        val artworkUri = mediaItem.mediaMetadata.artworkUri
        val useAmbientBackdrop = glassEnabled && artworkUri != null && isAtLeastAndroid12

        val containerModifier = Modifier
            .fillMaxSize()
            .padding(
                windowInsets
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            )
            .padding(bottom = playerBottomSheetState.collapsedBound)

        val thumbnailContent: @Composable (modifier: Modifier) -> Unit = { modifier ->
            Thumbnail(
                isShowingLyrics = isShowingLyrics && !isShowingLyricsDialog,
                onShowLyrics = { isShowingLyrics = it },
                isShowingStatsForNerds = isShowingStatsForNerds,
                onShowStatsForNerds = { isShowingStatsForNerds = it },
                onDoubleTapLike = { if (likedAt == null) toggleLike() },
                onExpandLyrics = { isShowingLyricsDialog = true },
                modifier = modifier
                    .nestedScroll(layoutState.preUpPostDownNestedScrollConnection)
            )
        }

        val controlsContent: @Composable (modifier: Modifier) -> Unit = { modifier ->
            Controls(
                mediaId = mediaItem.mediaId,
                title = mediaItem.mediaMetadata.title?.toString(),
                artist = mediaItem.mediaMetadata.artist?.toString(),
                shouldBePlaying = shouldBePlaying,
                position = positionAndDuration.first,
                duration = positionAndDuration.second,
                likedAt = likedAt,
                onToggleLike = toggleLike,
                modifier = modifier
            )
        }

        val queueBackdropState = rememberGlassBackdropState()
        val queueBackdropProvider = rememberGlassBackdropProvider(queueBackdropState)
        val queueBlurProgress = playerBottomSheetState.progress
        val queueBlurRadius = if (isAtLeastAndroid12 && isGlassSurface && queueBlurProgress > 0f) {
            28.dp * queueBlurProgress
        } else {
            0.dp
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .glassBackdropSource(queueBackdropState)
                .let { mod ->
                    if (queueBlurRadius > 0.5.dp) {
                        mod.blur(
                            radius = queueBlurRadius,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle
                        )
                    } else {
                        mod
                    }
                }
                .let { mod ->
                    if (useAmbientBackdrop) {
                        mod.background(colorPalette.background0)
                    } else {
                        mod.background(
                            Brush.verticalGradient(
                                0.5f to colorPalette.background1,
                                1f to colorPalette.background0
                            )
                        )
                    }
                }
        ) {
            if (useAmbientBackdrop) {
                AsyncImage(
                    model = artworkUri.thumbnail(512),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.15f
                            scaleY = 1.15f
                        }
                        .let { mod ->
                            if (isAtLeastAndroid12) mod.blur(48.dp) else mod
                        }
                )

                val scrimBrush = when {
                    colorPalette === PureBlackColorPalette -> Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.72f),
                        1f to Color.Black.copy(alpha = 0.94f)
                    )

                    colorPalette.isDark -> Brush.verticalGradient(
                        0f to colorPalette.background0.copy(alpha = 0.62f),
                        1f to colorPalette.background0.copy(alpha = 0.90f)
                    )

                    else -> Brush.verticalGradient(
                        0f to colorPalette.background0.copy(alpha = 0.65f),
                        1f to colorPalette.background0.copy(alpha = 0.88f)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimBrush)
                )
            }

            if (isLandscape) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = containerModifier
                        .padding(top = 32.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(0.66f)
                            .padding(bottom = 16.dp)
                    ) {
                        thumbnailContent(
                            Modifier
                                .padding(horizontal = 16.dp)
                        )
                    }

                    controlsContent(
                        Modifier
                            .padding(vertical = 8.dp)
                            .fillMaxHeight()
                            .weight(1f)
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = containerModifier
                        .padding(top = 54.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1.25f)
                    ) {
                        thumbnailContent(
                            Modifier
                                .padding(horizontal = 32.dp, vertical = 8.dp)
                        )
                    }

                    controlsContent(
                        Modifier
                            .padding(vertical = 8.dp)
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }

        CompositionLocalProvider(
            LocalGlassBackdropProvider provides queueBackdropProvider
        ) {
            Queue(
                layoutState = playerBottomSheetState,
                shape = shape,
                backgroundColorProvider = { colorPalette.elevatedBackground2 },
                beforeContent = {
                    if (playerLayout == PlayerLayout.New) {
                        IconButton(
                            icon = R.drawable.infinite,
                            color = if (trackLoopEnabled) colorPalette.text else colorPalette.textDisabled,
                            onClick = { trackLoopEnabled = !trackLoopEnabled },
                            contentDescription = "Repeat track",
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .size(20.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.width(20.dp))
                    }
                },
                afterContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPlaybackModified(playbackSpeed, playbackPitch, volumeBoost)) {
                            BasicText(
                                text = formatPlaybackBadgeText(playbackSpeed, playbackPitch, volumeBoost),
                                style = typography.xxs.medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = 96.dp)
                                    .glassSurface(
                                        shape = RoundedCornerShape(16.dp),
                                        elevation = GlassElevation.Subtle,
                                        solidColor = colorPalette.elevatedPlayerBarSurface
                                    )
                                    .clickable { isShowingPlaybackSettingsDialog = true }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        IconButton(
                            icon = R.drawable.ellipsis_horizontal,
                            color = colorPalette.text,
                            onClick = {
                                menuState.display {
                                    PlayerMenu(
                                        onDismiss = menuState::hide,
                                        mediaItem = mediaItem,
                                        binder = binder,
                                        onShowLyrics = { isShowingLyricsDialog = true },
                                        onShowPlaybackSettings = { isShowingPlaybackSettingsDialog = true },
                                        onShowSleepTimer = { isShowingSleepTimerDialog = true },
                                        onShowEqualizer = { isShowingEqualizerDialog = true },
                                        onEnterPipMode = onEnterPipMode
                                    )
                                }
                            },
                            contentDescription = "More options",
                            modifier = Modifier
                                .padding(vertical = 8.dp)
                                .size(20.dp)
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
            )
        }

        if (isShowingLyricsDialog) {
            LyricsDialog(
                mediaId = mediaItem.mediaId,
                mediaMetadataProvider = { mediaItem.mediaMetadata },
                durationProvider = { binder.player.duration },
                ensureSongInserted = { Database.insert(mediaItem) },
                onDismiss = { isShowingLyricsDialog = false }
            )
        }

        if (isShowingPlaybackSettingsDialog) {
            PlaybackSettingsDialog(
                onDismiss = { isShowingPlaybackSettingsDialog = false }
            )
        }

        if (isShowingSleepTimerDialog) {
            SleepTimerDialog(
                onDismiss = { isShowingSleepTimerDialog = false }
            )
        }

        if (isShowingEqualizerDialog) {
            val eqContext = LocalContext.current
            val systemEqLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { }
            EqualizerDialog(
                onDismiss = { isShowingEqualizerDialog = false },
                equalizerManager = binder.equalizerManager,
                onOpenSystemEqualizer = {
                    try {
                        systemEqLauncher.launch(
                            Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, binder.player.audioSessionId)
                                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, eqContext.packageName)
                                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                            }
                        )
                    } catch (_: ActivityNotFoundException) {
                        eqContext.toast("Couldn't find an application to equalize audio")
                    }
                }
            )
        }
    }
}

@OptIn(UnstableApi::class)
@ExperimentalAnimationApi
@Composable
private fun PlayerMenu(
    binder: PlayerService.Binder,
    mediaItem: MediaItem,
    onDismiss: () -> Unit,
    onShowLyrics: () -> Unit,
    onShowPlaybackSettings: () -> Unit,
    onShowSleepTimer: () -> Unit,
    onShowEqualizer: () -> Unit,
    onEnterPipMode: (() -> Unit)?
) {
    BaseMediaItemMenu(
        mediaItem = mediaItem,
        onStartRadio = {
            binder.stopRadio()
            binder.player.seamlessPlay(mediaItem)
            binder.setupRadio(NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId))
        },
        onGoToEqualizer = onShowEqualizer,
        onShowSleepTimer = onShowSleepTimer,
        onShowLyrics = onShowLyrics,
        onShowPlaybackSettings = onShowPlaybackSettings,
        onEnterPipMode = onEnterPipMode,
        onDismiss = onDismiss
    )
}
