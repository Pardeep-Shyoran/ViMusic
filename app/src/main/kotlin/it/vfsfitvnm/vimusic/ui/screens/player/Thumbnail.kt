package it.vfsfitvnm.vimusic.ui.screens.player

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import coil.compose.AsyncImage
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.LocalPlayerServiceBinder
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.service.LoginRequiredException
import it.vfsfitvnm.vimusic.service.PlayableFormatNotFoundException
import it.vfsfitvnm.vimusic.service.RemotePlaybackException
import it.vfsfitvnm.vimusic.service.UnplayableException
import it.vfsfitvnm.vimusic.service.VideoIdMismatchException
import it.vfsfitvnm.vimusic.ui.modifiers.onSwipe
import it.vfsfitvnm.vimusic.ui.styling.Dimensions
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.ui.styling.px
import it.vfsfitvnm.vimusic.utils.DisposableListener
import it.vfsfitvnm.vimusic.utils.currentWindow
import it.vfsfitvnm.vimusic.utils.forceSeekToNext
import it.vfsfitvnm.vimusic.utils.forceSeekToPrevious
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid12
import it.vfsfitvnm.vimusic.utils.thumbnail
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

@OptIn(UnstableApi::class)
@Composable
fun Thumbnail(
    isShowingLyrics: Boolean,
    onShowLyrics: (Boolean) -> Unit,
    isShowingStatsForNerds: Boolean,
    onShowStatsForNerds: (Boolean) -> Unit,
    onDoubleTapLike: () -> Unit,
    modifier: Modifier = Modifier,
    onExpandLyrics: (() -> Unit)? = null
) {
    val binder = LocalPlayerServiceBinder.current
    val player = binder?.player ?: return
    val (colorPalette, _, thumbnailShape) = LocalAppearance.current

    val (thumbnailSizeDp, thumbnailSizePx) = Dimensions.thumbnails.player.song.let {
        it to (it - 64.dp).px
    }

    var nullableWindow by remember {
        mutableStateOf(player.currentWindow)
    }

    var error by remember {
        mutableStateOf<PlaybackException?>(player.playerError)
    }

    player.DisposableListener {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                nullableWindow = player.currentWindow
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                error = player.playerError
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                error = playbackException
            }
        }
    }

    val window = nullableWindow ?: return

    val coroutineScope = rememberCoroutineScope()
    val heartScale = remember { Animatable(0f) }
    val heartAlpha = remember { Animatable(0f) }
    var heartAnimationJob by remember { mutableStateOf<Job?>(null) }

    val currentOnShowLyrics by rememberUpdatedState(onShowLyrics)
    val currentOnShowStatsForNerds by rememberUpdatedState(onShowStatsForNerds)
    val currentOnDoubleTapLike by rememberUpdatedState(onDoubleTapLike)

    AnimatedContent(
        targetState = window,
        transitionSpec = {
            val duration = 500
            val slideDirection =
                if (targetState.firstPeriodIndex > initialState.firstPeriodIndex) {
                    AnimatedContentTransitionScope.SlideDirection.Left
                } else {
                    AnimatedContentTransitionScope.SlideDirection.Right
                }

            ContentTransform(
                targetContentEnter = slideIntoContainer(
                    towards = slideDirection,
                    animationSpec = tween(duration)
                ) + fadeIn(
                    animationSpec = tween(duration)
                ) + scaleIn(
                    initialScale = 0.85f,
                    animationSpec = tween(duration)
                ),
                initialContentExit = slideOutOfContainer(
                    towards = slideDirection,
                    animationSpec = tween(duration)
                ) + fadeOut(
                    animationSpec = tween(duration)
                ) + scaleOut(
                    targetScale = 0.85f,
                    animationSpec = tween(duration)
                ),
                sizeTransform = SizeTransform(clip = false)
            )
        },
        modifier = modifier.onSwipe(
            onSwipeLeft = {
                player.forceSeekToNext()
            },
            onSwipeRight = {
                player.forceSeekToPrevious(seekToStart = false)
            }
        ),
        contentAlignment = Alignment.Center,
        label = "thumbnail"
    ) { currentWindow ->
        val thumbnailShadowElevation by animateDpAsState(
            targetValue = if (window == currentWindow) 8.dp else 0.dp,
            animationSpec = tween(
                durationMillis = 500,
                easing = LinearEasing
            ),
            label = "thumbnailShadowElevation"
        )
        val blurRadius by animateDpAsState(
            targetValue = if (isShowingLyrics || error != null || isShowingStatsForNerds) 8.dp else 0.dp,
            animationSpec = tween(durationMillis = 500),
            label = "thumbnailBlurRadius"
        )

        Box(
            modifier = Modifier
                .aspectRatio(1f)
                .shadow(
                    elevation = thumbnailShadowElevation,
                    shape = thumbnailShape,
                    clip = false
                )
                .clip(thumbnailShape)
                .size(thumbnailSizeDp)
        ) {
            AsyncImage(
                model = currentWindow.mediaItem.mediaMetadata.artworkUri.thumbnail(thumbnailSizePx),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { currentOnShowLyrics(true) },
                            onLongPress = { currentOnShowStatsForNerds(true) },
                            onDoubleTap = {
                                currentOnDoubleTapLike()
                                heartAnimationJob?.cancel()
                                heartAnimationJob = coroutineScope.launch {
                                    heartScale.snapTo(0f)
                                    heartAlpha.snapTo(0f)
                                    coroutineScope {
                                        launch {
                                            heartScale.animateTo(
                                                targetValue = 1f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioLowBouncy
                                                )
                                            )
                                        }
                                        launch {
                                            heartAlpha.animateTo(
                                                targetValue = 1f,
                                                animationSpec = tween(durationMillis = 500)
                                            )
                                        }
                                    }
                                    coroutineScope {
                                        launch {
                                            heartScale.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioLowBouncy
                                                )
                                            )
                                        }
                                        launch {
                                            heartAlpha.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(durationMillis = 500)
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                    .fillMaxSize()
                    .let {
                        if (isAtLeastAndroid12 && blurRadius > 0.dp) {
                            it.blur(radius = blurRadius)
                        } else {
                            it
                        }
                    }
            )

            Lyrics(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = isShowingLyrics && error == null,
                onDismiss = { onShowLyrics(false) },
                ensureSongInserted = { Database.insert(currentWindow.mediaItem) },
                size = thumbnailSizeDp,
                mediaMetadataProvider = currentWindow.mediaItem::mediaMetadata,
                durationProvider = player::getDuration,
                onExpand = onExpandLyrics,
            )

            StatsForNerds(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = isShowingStatsForNerds && error == null,
                onDismiss = { onShowStatsForNerds(false) }
            )

            Image(
                painter = painterResource(R.drawable.heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.accent),
                modifier = Modifier
                    .fillMaxSize(0.5f)
                    .aspectRatio(1f)
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                        alpha = heartAlpha.value
                    }
            )

            PlaybackError(
                isDisplayed = error != null,
                messageProvider = {
                    val causes = error?.let {
                        generateSequence<Throwable>(it) { t -> t.cause }.toList()
                    }.orEmpty()
                    when {
                        causes.any { it is UnresolvedAddressException || it is UnknownHostException } ->
                            "A network error has occurred"
                        causes.any { it is PlayableFormatNotFoundException } ->
                            "Couldn't find a playable audio format"
                        causes.any { it is UnplayableException } ->
                            "The original video source of this song has been deleted"
                        causes.any { it is LoginRequiredException } ->
                            "This song cannot be played due to server restrictions"
                        causes.any { it is VideoIdMismatchException } ->
                            "The returned video id doesn't match the requested one"
                        else -> {
                            val httpError = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                            val remoteError = causes.filterIsInstance<RemotePlaybackException>().firstOrNull()
                            when {
                                httpError != null -> "Streaming error (HTTP ${httpError.responseCode})"
                                remoteError?.message != null -> remoteError.message!!
                                else -> "An unknown playback error has occurred"
                            }
                        }
                    }
                },
                onDismiss = player::prepare
            )
        }
    }
}
