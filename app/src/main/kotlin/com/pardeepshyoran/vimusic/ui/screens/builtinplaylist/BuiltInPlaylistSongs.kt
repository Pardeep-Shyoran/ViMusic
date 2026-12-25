package com.pardeepshyoran.vimusic.ui.screens.builtinplaylist

import androidx.annotation.OptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadata
import com.pardeepshyoran.compose.persist.persistList
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.BuiltInPlaylist
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.models.SongWithContentLength
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.service.OfflineDownloadStore
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.themed.DownloadQualityDialog
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.InHistoryMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlayAtIndex
import com.pardeepshyoran.vimusic.utils.forcePlayFromBeginning
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun BuiltInPlaylistSongs(
    builtInPlaylist: BuiltInPlaylist,
    titleOverride: String? = null
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current

    var showDownloadsTab by rememberSaveable(builtInPlaylist) { mutableStateOf(true) }
    var isChoosingDownloadQuality by rememberSaveable { mutableStateOf(false) }
    var songs by persistList<Song>("${builtInPlaylist.name}/songs")

    if (isChoosingDownloadQuality) {
        DownloadQualityDialog(
            title = "Download all cached songs",
            subtitle = "${songs.size} songs",
            onDismiss = { isChoosingDownloadQuality = false },
            onConfirm = { quality, codec ->
                OfflineDownloadService.downloadSongs(
                    context = context,
                    mediaItems = songs.map(Song::asMediaItem),
                    quality = quality,
                    codec = codec,
                )
            }
        )
    }
    var downloadedSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    val downloadsMap by OfflineDownloadStore.downloads.collectAsState()

    LaunchedEffect(builtInPlaylist, binder) {
        when (builtInPlaylist) {
            BuiltInPlaylist.Favorites -> Database
                .favorites()

            BuiltInPlaylist.Offline -> Database
                .songsWithContentLength()
                .flowOn(Dispatchers.IO)
                .map { cached ->
                    val cache = binder?.cache ?: return@map emptyList()
                    cached.filter { item ->
                        val songId = item.song.id
                        val cacheLength = ContentMetadata.getContentLength(cache.getContentMetadata(songId))
                            .takeIf { it != C.LENGTH_UNSET.toLong() && it > 0L }
                        val formatLength = item.contentLength?.takeIf { it > 0L }
                        val targetLength = cacheLength ?: formatLength ?: return@filter false
                        val isFullyCached = cache.isCached(songId, 0, targetLength)

                        if (isFullyCached && item.contentLength == null && cacheLength != null) {
                            query {
                                Database.upsertFormatMetadata(
                                    songId = songId,
                                    itag = null,
                                    mimeType = null,
                                    bitrate = null,
                                    contentLength = cacheLength,
                                    loudnessDb = null
                                )
                            }
                        }

                        isFullyCached
                    }.map(SongWithContentLength::song)
                }
        }.collect { songs = it }
    }

    LaunchedEffect(builtInPlaylist, downloadsMap) {
        if (builtInPlaylist == BuiltInPlaylist.Offline) {
            downloadedSongs = withContext(Dispatchers.IO) {
                downloadsMap.keys.mapNotNull { id ->
                    Database.song(id).first()
                }
            }
        }
    }

    val displayedSongs = if (builtInPlaylist == BuiltInPlaylist.Offline && showDownloadsTab) {
        downloadedSongs
    } else {
        songs
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSize = thumbnailSizeDp.px
    val lazyListState = rememberLazyListState()

    Box {
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Vertical + WindowInsetsSides.End).asPaddingValues(),
            modifier = Modifier
                .background(colorPalette.background0)
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = 0
            ) {
                Header(
                    title = titleOverride ?: when (builtInPlaylist) {
                        BuiltInPlaylist.Favorites -> "Favorites"
                        BuiltInPlaylist.Offline -> "Offline"
                    },
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    SecondaryTextButton(
                        text = "Enqueue",
                        enabled = displayedSongs.isNotEmpty(),
                        onClick = {
                            binder?.player?.enqueue(displayedSongs.map(Song::asMediaItem))
                        }
                    )

                    if (builtInPlaylist == BuiltInPlaylist.Offline && !showDownloadsTab && songs.isNotEmpty()) {
                        SecondaryTextButton(
                            text = "Download all",
                            onClick = { isChoosingDownloadQuality = true }
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            if (builtInPlaylist == BuiltInPlaylist.Offline) {
                item(key = "offline_tabs") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        SecondaryTextButton(
                            text = "Downloads (${downloadedSongs.size})",
                            alternative = !showDownloadsTab,
                            onClick = { showDownloadsTab = true }
                        )
                        SecondaryTextButton(
                            text = "Cached (${songs.size})",
                            alternative = showDownloadsTab,
                            onClick = { showDownloadsTab = false }
                        )
                    }
                }
            }

            if (displayedSongs.isEmpty()) {
                item(key = "empty") {
                    BasicText(
                        text = when {
                            builtInPlaylist == BuiltInPlaylist.Favorites -> "No favorite songs yet"
                            showDownloadsTab -> "No permanent downloads yet.\nUse the menu on any song, album, or playlist to save it offline."
                            else -> "No fully cached songs yet"
                        },
                        style = typography.xs.secondary.center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = displayedSongs,
                    key = { _, song -> song.id },
                    contentType = { _, song -> song },
                ) { index, song ->
                    val downloadSnapshot = downloadsMap[song.id]
                    SongItem(
                        song = song,
                        thumbnailSizeDp = thumbnailSizeDp,
                        thumbnailSizePx = thumbnailSize,
                        trailingContent = if (builtInPlaylist == BuiltInPlaylist.Offline && showDownloadsTab && downloadSnapshot != null) {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val statusText = when {
                                        downloadSnapshot.isCompleted -> "Saved"
                                        downloadSnapshot.isDownloading -> {
                                            val pct = downloadSnapshot.percentDownloaded.takeIf { it >= 0f }?.roundToInt()
                                            if (pct != null) "$pct%" else "..."
                                        }
                                        downloadSnapshot.isQueued -> {
                                            if (OfflineDownloadStore.isWaitingForUnmeteredWifi(context)) "Wi-Fi" else "Queued"
                                        }
                                        downloadSnapshot.isFailed -> downloadSnapshot.failureMessage ?: "Failed"
                                        else -> ""
                                    }
                                    if (statusText.isNotEmpty()) {
                                        if (downloadSnapshot.isCompleted) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Image(
                                                    painter = painterResource(R.drawable.download_done),
                                                    contentDescription = "Downloaded",
                                                    colorFilter = ColorFilter.tint(colorPalette.accent),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                BasicText(
                                                    text = statusText,
                                                    style = typography.xxs.medium.color(colorPalette.textSecondary)
                                                )
                                            }
                                        } else {
                                            BasicText(
                                                text = statusText,
                                                style = typography.xxs.medium.color(
                                                    if (downloadSnapshot.isFailed) colorPalette.red else colorPalette.textSecondary
                                                )
                                            )
                                        }
                                    }
                                    if (downloadSnapshot.isFailed) {
                                        IconButton(
                                            icon = R.drawable.refresh,
                                            color = colorPalette.text,
                                            contentDescription = "Retry download",
                                            onClick = {
                                                OfflineDownloadService.downloadSong(context, song.asMediaItem)
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        icon = R.drawable.download_off,
                                        color = colorPalette.textSecondary,
                                        contentDescription = "Remove download",
                                        onClick = {
                                            OfflineDownloadService.removeDownload(context, song.id)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .combinedClickable(
                                onLongClick = {
                                    menuState.display {
                                        when (builtInPlaylist) {
                                            BuiltInPlaylist.Favorites -> NonQueuedMediaItemMenu(
                                                mediaItem = song.asMediaItem,
                                                onDismiss = menuState::hide
                                            )

                                            BuiltInPlaylist.Offline -> if (showDownloadsTab) {
                                                NonQueuedMediaItemMenu(
                                                    mediaItem = song.asMediaItem,
                                                    onDismiss = menuState::hide
                                                )
                                            } else {
                                                InHistoryMediaItemMenu(
                                                    song = song,
                                                    onDismiss = menuState::hide
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    binder?.stopRadio()
                                    binder?.player?.forcePlayAtIndex(
                                        displayedSongs.map(Song::asMediaItem),
                                        index
                                    )
                                }
                            )
                            .animateItem()
                    )
                }
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyListState = lazyListState,
            iconId = R.drawable.shuffle,
            onClick = {
                if (displayedSongs.isNotEmpty()) {
                    binder?.stopRadio()
                    binder?.player?.forcePlayFromBeginning(
                        displayedSongs.shuffled().map(Song::asMediaItem)
                    )
                }
            }
        )
    }
}
