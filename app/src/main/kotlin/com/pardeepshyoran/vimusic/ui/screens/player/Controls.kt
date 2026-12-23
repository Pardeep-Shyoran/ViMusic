package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import androidx.media3.common.C
import androidx.media3.common.Player
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.PlayerLayout
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.enums.WavySeekBarQuality
import com.pardeepshyoran.vimusic.models.Info
import com.pardeepshyoran.vimusic.ui.components.FadingRow
import com.pardeepshyoran.vimusic.ui.components.SeekBar
import com.pardeepshyoran.vimusic.ui.components.themed.BigIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.screens.artistRoute
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.favoritesIcon
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.utils.bold
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.playerLayoutKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.seekBarStyleKey
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.showLikeKey
import com.pardeepshyoran.vimusic.utils.trackLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.wavySeekBarQualityKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DefaultOffset = 24.dp

@Composable
fun Controls(
    mediaId: String,
    title: String?,
    artist: String?,
    shouldBePlaying: Boolean,
    position: Long,
    duration: Long,
    likedAt: Long?,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    val binder = LocalPlayerServiceBinder.current
    val player = binder?.player ?: return

    val playerLayout by rememberPreference(playerLayoutKey, PlayerLayout.New)
    val seekBarStyle by rememberPreference(seekBarStyleKey, SeekBarStyle.Wavy)
    val wavySeekBarQuality by rememberPreference(wavySeekBarQualityKey, WavySeekBarQuality.Great)
    val showLike by rememberPreference(showLikeKey, false)
    var trackLoopEnabled by rememberPreference(trackLoopEnabledKey, false)

    var scrubbingPosition by remember(mediaId) {
        mutableStateOf<Long?>(null)
    }

    val shouldBePlayingTransition = updateTransition(
        targetState = shouldBePlaying,
        label = "shouldBePlaying"
    )

    val playButtonRadius by shouldBePlayingTransition.animateDp(
        transitionSpec = { tween(durationMillis = 100, easing = LinearEasing) },
        label = "playButtonRadius",
        targetValueByState = { if (it) 16.dp else 32.dp }
    )

    val onTogglePlayPause = {
        if (shouldBePlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            player.play()
        }
    }

    val seekBarContent: @Composable (alwaysShowDuration: Boolean) -> Unit = { alwaysShowDuration ->
        val colorPalette = LocalAppearance.current.colorPalette

        SeekBar(
            value = scrubbingPosition ?: position,
            minimumValue = 0,
            maximumValue = duration,
            onDragStart = {
                scrubbingPosition = it
            },
            onDrag = { delta ->
                scrubbingPosition = if (duration != C.TIME_UNSET) {
                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration)
                } else {
                    null
                }
            },
            onDragEnd = {
                scrubbingPosition?.let(player::seekTo)
                scrubbingPosition = null
            },
            color = colorPalette.text,
            backgroundColor = colorPalette.elevatedBackground2,
            shape = RoundedCornerShape(8.dp),
            isActive = shouldBePlaying,
            alwaysShowDuration = alwaysShowDuration,
            showDurationRow = true,
            style = seekBarStyle,
            wavyQuality = wavySeekBarQuality.quality
        )
    }

    when (playerLayout) {
        PlayerLayout.Classic -> ClassicControls(
            mediaId = mediaId,
            title = title,
            artist = artist,
            player = player,
            shouldBePlaying = shouldBePlaying,
            likedAt = likedAt,
            onToggleLike = onToggleLike,
            onTogglePlayPause = onTogglePlayPause,
            playButtonRadius = playButtonRadius,
            trackLoopEnabled = trackLoopEnabled,
            onToggleTrackLoop = { trackLoopEnabled = !trackLoopEnabled },
            seekBar = { seekBarContent(true) },
            modifier = modifier
        )

        PlayerLayout.New -> ModernControls(
            mediaId = mediaId,
            title = title,
            artist = artist,
            player = player,
            shouldBePlaying = shouldBePlaying,
            likedAt = likedAt,
            onToggleLike = onToggleLike,
            onTogglePlayPause = onTogglePlayPause,
            playButtonRadius = playButtonRadius,
            showLike = showLike,
            seekBar = { seekBarContent(false) },
            modifier = modifier
        )
    }
}

@Composable
private fun ClassicControls(
    mediaId: String,
    title: String?,
    artist: String?,
    player: Player,
    shouldBePlaying: Boolean,
    likedAt: Long?,
    onToggleLike: () -> Unit,
    onTogglePlayPause: () -> Unit,
    playButtonRadius: Dp,
    trackLoopEnabled: Boolean,
    onToggleTrackLoop: () -> Unit,
    seekBar: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
    ) {
        Spacer(modifier = Modifier.weight(1f))

        MediaInfo(
            mediaId = mediaId,
            title = title,
            artist = artist
        )

        Spacer(modifier = Modifier.weight(1f))

        seekBar()

        Spacer(modifier = Modifier.weight(1f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                icon = if (likedAt == null) R.drawable.heart_outline else R.drawable.heart,
                color = if (likedAt == null) colorPalette.text else colorPalette.favoritesIcon,
                onClick = onToggleLike,
                contentDescription = if (likedAt == null) "Like" else "Unlike",
                modifier = Modifier
                    .weight(1f)
                    .size(24.dp)
            )

            IconButton(
                icon = R.drawable.play_skip_back,
                color = colorPalette.text,
                onClick = player::forceSeekToPrevious,
                contentDescription = "Previous",
                modifier = Modifier
                    .weight(1f)
                    .size(24.dp)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .glassSurface(
                        shape = RoundedCornerShape(playButtonRadius),
                        elevation = GlassElevation.Elevated,
                        solidColor = colorPalette.elevatedBackground2
                    )
                    .clickable(onClick = onTogglePlayPause)
                    .size(64.dp)
            ) {
                AnimatedPlayPauseButton(
                    playing = shouldBePlaying,
                    color = colorPalette.text,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                icon = R.drawable.play_skip_forward,
                color = colorPalette.text,
                onClick = player::forceSeekToNext,
                contentDescription = "Next",
                modifier = Modifier
                    .weight(1f)
                    .size(24.dp)
            )

            IconButton(
                icon = R.drawable.infinite,
                color = if (trackLoopEnabled) colorPalette.text else colorPalette.textDisabled,
                onClick = onToggleTrackLoop,
                contentDescription = "Repeat track",
                modifier = Modifier
                    .weight(1f)
                    .size(24.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ModernControls(
    mediaId: String,
    title: String?,
    artist: String?,
    player: Player,
    shouldBePlaying: Boolean,
    likedAt: Long?,
    onToggleLike: () -> Unit,
    onTogglePlayPause: () -> Unit,
    playButtonRadius: Dp,
    showLike: Boolean,
    seekBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    controlHeight: Dp = 64.dp
) {
    val colorPalette = LocalAppearance.current.colorPalette

    val previousButtonContent: @Composable RowScope.() -> Unit = {
        SkipButton(
            iconId = R.drawable.play_skip_back,
            onClick = player::forceSeekToPrevious,
            contentDescription = "Previous",
            offsetOnPress = -DefaultOffset,
            modifier = Modifier.weight(1f)
        )
    }

    val likeButtonContent: @Composable RowScope.() -> Unit = {
        BigIconButton(
            iconId = if (likedAt == null) R.drawable.heart_outline else R.drawable.heart,
            contentColor = if (likedAt == null) colorPalette.text else colorPalette.favoritesIcon,
            onClick = onToggleLike,
            contentDescription = if (likedAt == null) "Like" else "Unlike",
            modifier = Modifier.weight(1f)
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
    ) {
        Spacer(modifier = Modifier.weight(1f))

        MediaInfo(
            mediaId = mediaId,
            title = title,
            artist = artist
        )

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (showLike) 4.dp else 8.dp)
        ) {
            if (showLike) previousButtonContent()

            PlayButton(
                radius = playButtonRadius,
                shouldBePlaying = shouldBePlaying,
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .height(controlHeight)
                    .weight(if (showLike) 3f else 4f)
            )

            SkipButton(
                iconId = R.drawable.play_skip_forward,
                onClick = player::forceSeekToNext,
                contentDescription = "Next",
                offsetOnPress = DefaultOffset,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showLike) likeButtonContent() else previousButtonContent()

            Column(modifier = Modifier.weight(4f)) {
                seekBar()
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SkipButton(
    @DrawableRes iconId: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    offsetOnPress: Dp = DefaultOffset
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offset by animateDpAsState(
        targetValue = if (pressed) offsetOnPress else 0.dp,
        label = "skipButtonOffset"
    )

    BigIconButton(
        iconId = iconId,
        contentDescription = contentDescription,
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .offset {
                IntOffset(x = offset.roundToPx(), y = 0)
            }
    )
}

@Composable
private fun PlayButton(
    radius: Dp,
    shouldBePlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette

    Box(
        modifier = modifier
            .glassSurface(
                shape = RoundedCornerShape(radius),
                elevation = GlassElevation.Accent,
                solidColor = colorPalette.accent
            )
            .clickable(onClick = onClick)
    ) {
        AnimatedPlayPauseButton(
            playing = shouldBePlaying,
            color = colorPalette.onAccent,
            modifier = Modifier
                .align(Alignment.Center)
                .size(32.dp)
        )
    }
}

@Composable
private fun MediaInfo(
    mediaId: String,
    title: String?,
    artist: String?
) {
    val typography = LocalAppearance.current.typography
    val density = LocalDensity.current

    var artistInfo by remember(mediaId) {
        mutableStateOf<List<Info>?>(null)
    }
    var maxHeight by rememberSaveable {
        mutableIntStateOf(0)
    }

    LaunchedEffect(mediaId) {
        withContext(Dispatchers.IO) {
            artistInfo = Database
                .songArtistInfo(mediaId)
                .takeIf { it.isNotEmpty() }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
            targetState = title.orEmpty(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "mediaTitle"
        ) { currentTitle ->
            FadingRow(modifier = Modifier.fillMaxWidth(0.75f)) {
                BasicText(
                    text = currentTitle,
                    style = typography.l.bold,
                    maxLines = 1
                )
            }
        }

        AnimatedContent(
            targetState = Triple(mediaId, artist, artistInfo),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "mediaArtist"
        ) { (_, currentArtist, currentArtists) ->
            currentArtists?.let { artists ->
                FadingRow(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .let {
                            if (maxHeight > 0) {
                                it.heightIn(min = with(density) { maxHeight.toDp() })
                            } else {
                                it
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    artists.fastForEachIndexed { i, info ->
                        if (i == artists.lastIndex && artists.size > 1) {
                            BasicText(
                                text = " & ",
                                style = typography.s.semiBold.secondary
                            )
                        }
                        BasicText(
                            text = info.name.orEmpty(),
                            style = typography.s.bold.secondary,
                            modifier = Modifier.clickable { artistRoute.global(info.id) }
                        )
                        if (i != artists.lastIndex && i + 1 != artists.lastIndex) {
                            BasicText(
                                text = ", ",
                                style = typography.s.semiBold.secondary
                            )
                        }
                    }
                }
            } ?: FadingRow(
                modifier = Modifier.fillMaxWidth(0.75f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    text = currentArtist.orEmpty(),
                    style = typography.s.semiBold.secondary,
                    maxLines = 1,
                    modifier = Modifier.onGloballyPositioned {
                        if (it.size.height > 0) {
                            maxHeight = maxOf(maxHeight, it.size.height)
                        }
                    }
                )
            }
        }
    }
}
