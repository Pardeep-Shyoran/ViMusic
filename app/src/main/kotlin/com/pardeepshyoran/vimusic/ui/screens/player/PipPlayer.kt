package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.pardeepshyoran.kugou.KuGou
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.service.PlayerService
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.PureBlackColorPalette
import com.pardeepshyoran.vimusic.ui.styling.favoritesIcon
import com.pardeepshyoran.vimusic.utils.DisposableListener
import com.pardeepshyoran.vimusic.utils.SynchronizedLyrics
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.pipShowLyricsKey
import com.pardeepshyoran.vimusic.utils.positionAndDurationState
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.thumbnail
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

val LocalOnEnterPipMode = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun PipPlayer(
    binder: PlayerService.Binder?,
    modifier: Modifier = Modifier,
    isSuppressed: Boolean = false
) {
    val (colorPalette, typography) = LocalAppearance.current
    val player = binder?.player

    if (isSuppressed) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }

    var nullableMediaItem by remember(player) {
        mutableStateOf(player?.currentMediaItem, neverEqualPolicy())
    }

    if (player != null) {
        player.DisposableListener {
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    nullableMediaItem = mediaItem
                }
            }
        }
    }

    val mediaItem = nullableMediaItem

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (player == null || mediaItem == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.app_icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(PureBlackColorPalette.textSecondary),
                    modifier = Modifier.size(36.dp)
                )
                BasicText(
                    text = "Nothing playing",
                    style = typography.xs.medium.center.color(PureBlackColorPalette.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            return@Box
        }

        val positionAndDuration by player.positionAndDurationState()
        val pipShowLyrics by rememberPreference(pipShowLyricsKey, true)

        var likedAt by remember(mediaItem.mediaId) {
            mutableStateOf<Long?>(null)
        }
        LaunchedEffect(mediaItem.mediaId) {
            Database.likedAt(mediaItem.mediaId).collect { likedAt = it }
        }

        var syncedLyricsText by remember(mediaItem.mediaId) {
            mutableStateOf<String?>(null)
        }
        var syncedLyricsOffsetMs by remember(mediaItem.mediaId) {
            mutableStateOf(0L)
        }

        LaunchedEffect(mediaItem.mediaId, pipShowLyrics) {
            if (!pipShowLyrics) {
                syncedLyricsText = null
                syncedLyricsOffsetMs = 0L
                return@LaunchedEffect
            }
            Database.lyrics(mediaItem.mediaId).collect { lyrics ->
                syncedLyricsText = lyrics?.synced
                syncedLyricsOffsetMs = lyrics?.offsetMs ?: 0L
            }
        }

        val sentences = remember(syncedLyricsText) {
            syncedLyricsText
                ?.takeIf(String::isNotBlank)
                ?.let { KuGou.Lyrics(it).sentences }
                .orEmpty()
        }

        val synchronizedLyrics = remember(sentences, player) {
            if (sentences.isNotEmpty()) {
                SynchronizedLyrics(
                    sentences = sentences,
                    offsetMsProvider = { syncedLyricsOffsetMs },
                    positionProvider = { player.currentPosition + 50 }
                )
            } else {
                null
            }
        }

        LaunchedEffect(synchronizedLyrics) {
            if (synchronizedLyrics == null) return@LaunchedEffect
            while (isActive) {
                synchronizedLyrics.update()
                delay(100)
            }
        }

        val currentLyricLine = synchronizedLyrics
            ?.let { it.sentences.getOrNull(it.index)?.second?.trim() }
            ?.takeIf(String::isNotBlank)

        AsyncImage(
            model = mediaItem.mediaMetadata.artworkUri.thumbnail(512),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0.85f)
                    )
                )
        )

        if (likedAt != null) {
            Image(
                painter = painterResource(R.drawable.heart),
                contentDescription = "Liked",
                colorFilter = ColorFilter.tint(colorPalette.favoritesIcon),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(16.dp)
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
        ) {
            if (pipShowLyrics && currentLyricLine != null) {
                BasicText(
                    text = currentLyricLine,
                    style = typography.xxs.medium.color(Color.White),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            BasicText(
                text = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                style = typography.xs.semiBold.color(PureBlackColorPalette.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            mediaItem.mediaMetadata.artist?.toString()?.takeIf(String::isNotBlank)?.let { artist ->
                BasicText(
                    text = artist,
                    style = typography.xxs.medium.color(PureBlackColorPalette.textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val (position, duration) = positionAndDuration
        val progress = if (duration > 0L) {
            (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(colorPalette.accent)
            )
        }
    }
}
