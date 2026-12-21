package com.pardeepshyoran.vimusic.ui.screens.player

import android.text.format.Formatter
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.PlayerBody
import com.pardeepshyoran.innertube.requests.player
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.models.Format
import com.pardeepshyoran.vimusic.queueDispatcher
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.onOverlay
import com.pardeepshyoran.vimusic.ui.styling.overlay
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
fun StatsForNerds(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current ?: return

    AnimatedVisibility(
        visible = isDisplayed,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        var cachedBytes by remember(mediaId) {
            mutableStateOf(binder.cache.getCachedBytes(mediaId, 0, -1))
        }

        var format by remember(mediaId) {
            mutableStateOf<Format?>(null)
        }

        var playerError by remember(mediaId) {
            mutableStateOf<PlaybackException?>(binder.player.playerError)
        }

        DisposableEffect(binder, mediaId) {
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    playerError = binder.player.playerError
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    playerError = binder.player.playerError
                }

                override fun onPlayerError(error: PlaybackException) {
                    playerError = error
                }
            }

            playerError = binder.player.playerError
            binder.player.addListener(listener)

            onDispose {
                binder.player.removeListener(listener)
            }
        }

        var hasAttemptedRefresh by remember(mediaId) {
            mutableStateOf(false)
        }

        val coroutineScope = rememberCoroutineScope()

        LaunchedEffect(mediaId) {
            Database.format(mediaId).distinctUntilChanged().collectLatest { currentFormat ->
                format = currentFormat

                if (!hasAttemptedRefresh && (
                    currentFormat?.itag == null ||
                        currentFormat.loudnessDb == null ||
                        currentFormat.contentLength == null
                    )
                ) {
                    binder.player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.let { mediaItem ->
                        delay(2000)
                        hasAttemptedRefresh = true
                        withContext(Dispatchers.IO) {
                            Innertube.player(PlayerBody(videoId = mediaId))?.onSuccess { response ->
                                val existingItag = currentFormat?.itag
                                val matchedFormat = if (existingItag != null) {
                                    response.streamingData?.adaptiveFormats?.findLast { it.itag == existingItag }
                                } else {
                                    response.streamingData?.highestQualityFormat
                                }
                                val loudnessDb = response.playerConfig?.audioConfig?.normalizedLoudnessDb

                                if (matchedFormat != null || loudnessDb != null) {
                                    withContext(queueDispatcher) {
                                        Database.upsertFormatMetadata(
                                            songId = mediaId,
                                            itag = if (currentFormat?.itag == null) matchedFormat?.itag else null,
                                            mimeType = if (currentFormat?.mimeType == null) matchedFormat?.mimeType else null,
                                            bitrate = if (currentFormat?.bitrate == null) matchedFormat?.bitrate else null,
                                            contentLength = if (currentFormat?.contentLength == null) matchedFormat?.contentLength else null,
                                            loudnessDb = if (currentFormat?.loudnessDb == null) loudnessDb else null,
                                            mediaItem = mediaItem,
                                            lastModified = if (currentFormat?.lastModified == null) matchedFormat?.lastModified else null
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        DisposableEffect(binder, mediaId) {
            val listener = object : Cache.Listener {
                override fun onSpanAdded(cache: Cache, span: CacheSpan) {
                    coroutineScope.launch(Dispatchers.Main) {
                        cachedBytes += span.length
                    }
                }

                override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
                    coroutineScope.launch(Dispatchers.Main) {
                        cachedBytes = (cachedBytes - span.length).coerceAtLeast(0L)
                    }
                }

                override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) =
                    Unit
            }

            binder.cache.addListener(mediaId, listener)

            onDispose {
                binder.cache.removeListener(mediaId, listener)
            }
        }

        Box(
            modifier = modifier
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            onDismiss()
                        }
                    )
                }
                .background(colorPalette.overlay)
                .fillMaxSize()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(all = 16.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        BasicText(
                            text = "Id",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = "Itag",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = "Bitrate",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = "Size",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = "Cached",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = "Loudness",
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                    }

                    Column {
                        BasicText(
                            text = mediaId,
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = format?.itag?.toString() ?: "Unknown",
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = format?.bitrate?.let { "${it / 1000} kbps" } ?: "Unknown",
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = format?.contentLength
                                ?.let { Formatter.formatShortFileSize(context, it) } ?: "Unknown",
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = buildString {
                                append(Formatter.formatShortFileSize(context, cachedBytes))

                                format?.contentLength?.takeIf { it > 0L }?.let {
                                    append(" (${(cachedBytes.toFloat() / it * 100).roundToInt()}%)")
                                }
                            },
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        BasicText(
                            text = format?.loudnessDb?.let { "%.2f dB".format(it) } ?: "Unknown",
                            maxLines = 1,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                    }
                }

                playerError?.let { error ->
                    val (errorSummary, causeSummary) = formatPlaybackErrorDetails(error)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BasicText(
                            text = "Error: $errorSummary",
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = typography.xs.medium.color(colorPalette.onOverlay)
                        )
                        causeSummary?.let { cause ->
                            BasicText(
                                text = "Cause: $cause",
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                style = typography.xs.medium.color(colorPalette.onOverlay)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun formatPlaybackErrorDetails(error: PlaybackException): Pair<String, String?> {
    val summary = buildString {
        append(error.errorCodeName)
        error.message?.takeIf { it.isNotBlank() }?.let { message ->
            append(": ")
            append(message)
        }
    }
    val causeChain = generateSequence(error.cause) { it.cause }
        .take(4)
        .map { cause ->
            val name = cause.javaClass.simpleName.ifBlank { "Throwable" }
            val httpSuffix = if (cause is HttpDataSource.InvalidResponseCodeException) {
                " HTTP ${cause.responseCode}"
            } else {
                ""
            }
            val msg = cause.message?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
            "$name$httpSuffix$msg"
        }
        .joinToString(" -> ")
        .takeIf { it.isNotBlank() }

    return summary to causeChain
}
