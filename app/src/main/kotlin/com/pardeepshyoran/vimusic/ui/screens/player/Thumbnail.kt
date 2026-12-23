package com.pardeepshyoran.vimusic.ui.screens.player

import android.util.Log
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
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import coil3.compose.AsyncImage
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.service.LoginRequiredException
import com.pardeepshyoran.vimusic.service.PlayableFormatNotFoundException
import com.pardeepshyoran.vimusic.service.RemotePlaybackException
import com.pardeepshyoran.vimusic.service.UnplayableException
import com.pardeepshyoran.vimusic.service.VideoIdMismatchException
import com.pardeepshyoran.vimusic.ui.modifiers.onSwipe
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.favoritesIcon
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.DisposableListener
import com.pardeepshyoran.vimusic.utils.currentWindow
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid12
import com.pardeepshyoran.vimusic.utils.thumbnail
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

internal data class PlaybackErrorDisplay(
    val category: String,
    val message: String,
    val diagnosticDetail: String?
)

@OptIn(UnstableApi::class)
internal fun classifyPlaybackError(error: Throwable?): PlaybackErrorDisplay {
    val causes = error?.let {
        generateSequence(it) { t -> t.cause }.take(16).toList()
    }.orEmpty()

    val diagnosticDetail = causes
        .mapNotNull { cause ->
            val name = cause::class.java.simpleName.ifBlank { "Throwable" }
            val msg = cause.message?.takeIf { m -> m.isNotBlank() }
            if (msg != null) "$name: $msg" else name
        }
        .distinct()
        .joinToString(" <- ")
        .takeIf { it.isNotBlank() }

    val httpError = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val remoteError = causes.filterIsInstance<RemotePlaybackException>().firstOrNull()

    return when {
        causes.any { it is UnresolvedAddressException || it is UnknownHostException } ->
            PlaybackErrorDisplay(
                category = "Network Error",
                message = "Couldn't reach the server. Check your internet connection.",
                diagnosticDetail = diagnosticDetail
            )

        causes.any { it is SocketTimeoutException } ->
            PlaybackErrorDisplay(
                category = "Connection Timeout",
                message = "The audio stream request timed out.",
                diagnosticDetail = diagnosticDetail
            )

        causes.any { it is PlayableFormatNotFoundException } ->
            PlaybackErrorDisplay(
                category = "Format Unavailable",
                message = "Couldn't find a playable audio format for this track.",
                diagnosticDetail = diagnosticDetail
            )

        causes.any { it is UnplayableException } ->
            PlaybackErrorDisplay(
                category = "Track Unplayable",
                message = "The source for this song is unavailable or has been removed.",
                diagnosticDetail = diagnosticDetail
            )

        causes.any { it is LoginRequiredException } ->
            PlaybackErrorDisplay(
                category = "Server Restriction",
                message = "This song cannot be played due to server or age restrictions.",
                diagnosticDetail = diagnosticDetail
            )

        causes.any { it is VideoIdMismatchException } ->
            PlaybackErrorDisplay(
                category = "Video ID Mismatch",
                message = "The returned stream didn't match the requested track.",
                diagnosticDetail = diagnosticDetail
            )

        httpError != null -> when (httpError.responseCode) {
            403, 410 -> PlaybackErrorDisplay(
                category = "Stream Expired (HTTP ${httpError.responseCode})",
                message = "The stream link expired or was rejected by the server.",
                diagnosticDetail = diagnosticDetail
            )
            429 -> PlaybackErrorDisplay(
                category = "Rate Limited (HTTP 429)",
                message = "Too many requests right now. Please wait and retry.",
                diagnosticDetail = diagnosticDetail
            )
            in 500..599 -> PlaybackErrorDisplay(
                category = "Server Error (HTTP ${httpError.responseCode})",
                message = "Upstream media server is temporarily unavailable.",
                diagnosticDetail = diagnosticDetail
            )
            else -> PlaybackErrorDisplay(
                category = "Streaming Error (HTTP ${httpError.responseCode})",
                message = "Failed to stream audio from the server.",
                diagnosticDetail = diagnosticDetail
            )
        }

        remoteError != null -> PlaybackErrorDisplay(
            category = "Remote Playback Error",
            message = remoteError.message ?: "The remote source returned a playback error.",
            diagnosticDetail = diagnosticDetail
        )

        causes.any { it is HttpDataSource.HttpDataSourceException || it is IOException } ->
            PlaybackErrorDisplay(
                category = "Network Streaming Error",
                message = "A network error interrupted audio playback.",
                diagnosticDetail = diagnosticDetail
            )

        else -> PlaybackErrorDisplay(
            category = "Playback Error",
            message = "An unknown playback error has occurred.",
            diagnosticDetail = diagnosticDetail
        )
    }
}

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

    var nullableWindow by remember(player) {
        mutableStateOf(player.currentWindow)
    }

    val currentWindowMediaId = nullableWindow?.mediaItem?.mediaId

    var error by remember(currentWindowMediaId) {
        mutableStateOf<PlaybackException?>(
            player.playerError?.takeIf {
                player.currentMediaItem?.mediaId == currentWindowMediaId
            }
        )
    }

    player.DisposableListener {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                nullableWindow = player.currentWindow
                error = player.playerError?.takeIf {
                    player.currentMediaItem?.mediaId == mediaItem?.mediaId
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                nullableWindow = player.currentWindow
                error = player.playerError?.takeIf {
                    player.currentMediaItem?.mediaId == nullableWindow?.mediaItem?.mediaId
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                error = if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    null
                } else {
                    player.playerError?.takeIf {
                        player.currentMediaItem?.mediaId == nullableWindow?.mediaItem?.mediaId
                    }
                }
            }

            override fun onPlayerError(playbackException: PlaybackException) {
                error = playbackException
                val display = classifyPlaybackError(playbackException)
                if (BuildConfig.DEBUG) {
                    Log.w(
                        "PlaybackError",
                        "mediaId=${player.currentMediaItem?.mediaId} category=${display.category} detail=${display.diagnosticDetail}",
                        playbackException
                    )
                } else {
                    Log.w(
                        "PlaybackError",
                        "category=${display.category} error=${playbackException.cause?.javaClass?.simpleName ?: playbackException::class.java.simpleName}"
                    )
                }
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
        val isWindowError = error != null && currentWindow.mediaItem.mediaId == window.mediaItem.mediaId
        val errorDisplay = remember(error, isWindowError) {
            if (isWindowError) classifyPlaybackError(error) else null
        }

        val thumbnailShadowElevation by animateDpAsState(
            targetValue = if (window == currentWindow) 8.dp else 0.dp,
            animationSpec = tween(
                durationMillis = 500,
                easing = LinearEasing
            ),
            label = "thumbnailShadowElevation"
        )
        val blurRadius by animateDpAsState(
            targetValue = if (isShowingLyrics || isWindowError || isShowingStatsForNerds) 8.dp else 0.dp,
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
                isDisplayed = isShowingLyrics && !isWindowError,
                onDismiss = { onShowLyrics(false) },
                ensureSongInserted = { Database.insert(currentWindow.mediaItem) },
                size = thumbnailSizeDp,
                mediaMetadataProvider = currentWindow.mediaItem::mediaMetadata,
                durationProvider = player::getDuration,
                onExpand = onExpandLyrics,
            )

            StatsForNerds(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = isShowingStatsForNerds && !isWindowError,
                onDismiss = { onShowStatsForNerds(false) }
            )

            Image(
                painter = painterResource(R.drawable.heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.favoritesIcon),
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
                isDisplayed = isWindowError,
                categoryProvider = { errorDisplay?.category ?: "Playback Error" },
                messageProvider = { errorDisplay?.message ?: "An unknown playback error has occurred." },
                onDismiss = {
                    error = null
                    player.prepare()
                    player.play()
                }
            )
        }
    }
}
