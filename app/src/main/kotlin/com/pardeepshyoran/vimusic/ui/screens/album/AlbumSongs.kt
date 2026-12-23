package com.pardeepshyoran.vimusic.ui.screens.album

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persistList
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.service.OfflineDownloadStore
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.ShimmerHost
import com.pardeepshyoran.vimusic.ui.components.themed.DownloadQualityDialog
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.LayoutWithAdaptiveThumbnail
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlayAtIndex
import com.pardeepshyoran.vimusic.utils.forcePlayFromBeginning
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun AlbumSongs(
    browseId: String,
    headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit,
    thumbnailContent: @Composable () -> Unit,
    hasError: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val downloadsMap by OfflineDownloadStore.downloads.collectAsState()

    var songs by persistList<Song>("album/$browseId/songs")
    var isChoosingDownloadQuality by rememberSaveable { mutableStateOf(false) }

    if (isChoosingDownloadQuality) {
        DownloadQualityDialog(
            title = "Download album",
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

    LaunchedEffect(browseId) {
        Database.albumSongs(browseId).collect { songs = it }
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song

    val lazyListState = rememberLazyListState()

    LayoutWithAdaptiveThumbnail(thumbnailContent = thumbnailContent) {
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        headerContent {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SecondaryTextButton(
                                    text = "Enqueue",
                                    enabled = songs.isNotEmpty(),
                                    onClick = {
                                        binder?.player?.enqueue(songs.map(Song::asMediaItem))
                                    }
                                )
                                SecondaryTextButton(
                                    text = "Download",
                                    enabled = songs.isNotEmpty(),
                                    onClick = { isChoosingDownloadQuality = true }
                                )
                            }
                        }

                        if (!isLandscape && !(songs.isEmpty() && hasError)) {
                            thumbnailContent()
                        }
                    }
                }

                itemsIndexed(
                    items = songs,
                    key = { _, song -> song.id }
                ) { index, song ->
                    SongItem(
                        title = song.title,
                        authors = song.artistsText,
                        duration = song.durationText,
                        thumbnailSizeDp = thumbnailSizeDp,
                        thumbnailContent = {
                            BasicText(
                                text = "${index + 1}",
                                style = typography.s.semiBold.center.color(colorPalette.textDisabled),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .width(thumbnailSizeDp)
                                    .align(Alignment.Center)
                            )
                        },
                        trailingContent = if (downloadsMap[song.id]?.isCompleted == true) {
                            {
                                IconButton(
                                    icon = R.drawable.download_done,
                                    color = colorPalette.accent,
                                    enabled = false,
                                    contentDescription = "Downloaded",
                                    onClick = {},
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .combinedClickable(
                                onLongClick = {
                                    menuState.display {
                                        NonQueuedMediaItemMenu(
                                            onDismiss = menuState::hide,
                                            mediaItem = song.asMediaItem,
                                        )
                                    }
                                },
                                onClick = {
                                    binder?.stopRadio()
                                    binder?.player?.forcePlayAtIndex(
                                        songs.map(Song::asMediaItem),
                                        index
                                    )
                                }
                            )
                    )
                }

                if (songs.isEmpty()) {
                    if (hasError) {
                        item(key = "error") {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 32.dp)
                            ) {
                                BasicText(
                                    text = "An error has occurred",
                                    style = typography.s.secondary.center,
                                    modifier = Modifier
                                        .padding(bottom = 12.dp)
                                )

                                if (onRetry != null) {
                                    SecondaryTextButton(
                                        text = "Retry",
                                        onClick = onRetry
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "loading") {
                            ShimmerHost(
                                modifier = Modifier
                                    .fillParentMaxSize()
                            ) {
                                repeat(4) {
                                    SongItemPlaceholder(thumbnailSizeDp = Dimensions.thumbnails.song)
                                }
                            }
                        }
                    }
                }
            }

            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                iconId = R.drawable.shuffle,
                onClick = {
                    if (songs.isNotEmpty()) {
                        binder?.stopRadio()
                        binder?.player?.forcePlayFromBeginning(
                            songs.shuffled().map(Song::asMediaItem)
                        )
                    }
                }
            )
        }
    }
}
