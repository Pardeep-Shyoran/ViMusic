package com.pardeepshyoran.vimusic.ui.screens.playlist

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.valentinilk.shimmer.shimmer
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.requests.playlistPage
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.internal
import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.queueDispatcher
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.ShimmerHost
import com.pardeepshyoran.vimusic.ui.components.themed.DownloadQualityDialog
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderPlaceholder
import com.pardeepshyoran.vimusic.ui.components.themed.LayoutWithAdaptiveThumbnail
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.PullToRefreshContainer
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.components.themed.adaptiveThumbnailContent
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.completed
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlayAtIndex
import com.pardeepshyoran.vimusic.utils.forcePlayFromBeginning
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun PlaylistSongList(
    browseId: String,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()

    var playlistPage by persist<Innertube.PlaylistOrAlbumPage?>("playlist/$browseId/playlistPage")
    var hasError by remember(browseId) { mutableStateOf(false) }
    var retryCount by remember(browseId) { mutableStateOf(0) }
    var forceRefresh by remember(browseId) { mutableStateOf(false) }
    var isRefreshing by remember(browseId) { mutableStateOf(false) }

    LaunchedEffect(browseId, retryCount) {
        val isManualRefresh = isRefreshing
        if (!forceRefresh && playlistPage != null && playlistPage?.songsPage?.continuation == null) {
            hasError = false
            isRefreshing = false
            return@LaunchedEffect
        }

        forceRefresh = false
        hasError = false
        val fetched = withContext(Dispatchers.IO) {
            Innertube.playlistPage(BrowseBody(browseId = browseId))?.completed()?.getOrNull()
        }
        if (fetched != null) {
            playlistPage = fetched
        } else if (playlistPage != null) {
            if (isManualRefresh) {
                context.toast("Couldn't refresh")
            }
        } else {
            hasError = true
        }
        isRefreshing = false
    }

    val songThumbnailSizeDp = Dimensions.thumbnails.song
    val songThumbnailSizePx = songThumbnailSizeDp.px

    var isImportingPlaylist by rememberSaveable {
        mutableStateOf(false)
    }

    var isChoosingDownloadQuality by rememberSaveable {
        mutableStateOf(false)
    }

    if (isChoosingDownloadQuality) {
        val itemsToDownload = playlistPage?.songsPage?.items.orEmpty()
        DownloadQualityDialog(
            title = "Download playlist",
            subtitle = "${itemsToDownload.size} songs",
            onDismiss = { isChoosingDownloadQuality = false },
            onConfirm = { quality, codec ->
                OfflineDownloadService.downloadSongs(
                    context = context,
                    mediaItems = itemsToDownload.map(Innertube.SongItem::asMediaItem),
                    quality = quality,
                    codec = codec,
                )
            }
        )
    }

    if (isImportingPlaylist) {
        TextFieldDialog(
            hintText = "Enter the playlist name",
            initialTextInput = playlistPage?.title ?: "",
            onDismiss = { isImportingPlaylist = false },
            onDone = { text ->
                val songsToImport = playlistPage?.songsPage?.items.orEmpty()
                coroutineScope.launch(queueDispatcher) {
                    Database.internal.withTransaction {
                        val playlistId = Database.insert(Playlist(name = text, browseId = browseId))
                        if (playlistId <= 0L) return@withTransaction

                        songsToImport
                            .map(Innertube.SongItem::asMediaItem)
                            .onEach(Database::insert)
                            .mapIndexed { index, mediaItem ->
                                SongPlaylistMap(
                                    songId = mediaItem.mediaId,
                                    playlistId = playlistId,
                                    position = index
                                )
                            }
                            .let(Database::insertSongPlaylistMaps)
                    }
                }
            }
        )
    }

    val headerContent: @Composable () -> Unit = {
        if (playlistPage == null && !hasError) {
            HeaderPlaceholder(
                modifier = Modifier
                    .shimmer()
            )
        } else {
            Header(title = playlistPage?.title ?: "Playlist") {
                SecondaryTextButton(
                    text = "Enqueue",
                    enabled = playlistPage?.songsPage?.items?.isNotEmpty() == true,
                    onClick = {
                        playlistPage?.songsPage?.items?.map(Innertube.SongItem::asMediaItem)?.let { mediaItems ->
                            binder?.player?.enqueue(mediaItems)
                        }
                    }
                )

                Spacer(
                    modifier = Modifier
                        .weight(1f)
                )

                HeaderIconButton(
                    icon = R.drawable.download,
                    color = colorPalette.text,
                    enabled = playlistPage?.songsPage?.items?.isNotEmpty() == true,
                    contentDescription = "Download playlist",
                    onClick = { isChoosingDownloadQuality = true }
                )

                HeaderIconButton(
                    icon = R.drawable.add,
                    color = colorPalette.text,
                    enabled = playlistPage != null,
                    contentDescription = "Import playlist",
                    onClick = { isImportingPlaylist = true }
                )

                HeaderIconButton(
                    icon = R.drawable.share_social,
                    color = colorPalette.text,
                    contentDescription = "Share playlist",
                    onClick = {
                        (playlistPage?.url ?: "https://music.youtube.com/playlist?list=${browseId.removePrefix("VL")}").let { url ->
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, url)
                            }

                            try {
                                context.startActivity(Intent.createChooser(sendIntent, null))
                            } catch (_: ActivityNotFoundException) {
                                context.toast("Couldn't find an application to share")
                            }
                        }
                    }
                )
            }
        }
    }

    val thumbnailContent = adaptiveThumbnailContent(
        isLoading = playlistPage == null && !hasError,
        url = playlistPage?.thumbnail?.url
    )

    val lazyListState = rememberLazyListState()

    LayoutWithAdaptiveThumbnail(thumbnailContent = thumbnailContent) {
        PullToRefreshContainer(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
                hasError = false
                forceRefresh = true
                retryCount++
            },
            indicatorPaddingTop = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Top)
                .asPaddingValues()
                .calculateTopPadding()
        ) {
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
                        headerContent()
                        if (!isLandscape && !(playlistPage == null && hasError)) thumbnailContent()
                    }
                }

                itemsIndexed(items = playlistPage?.songsPage?.items ?: emptyList()) { index, song ->
                    SongItem(
                        song = song,
                        thumbnailSizePx = songThumbnailSizePx,
                        thumbnailSizeDp = songThumbnailSizeDp,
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
                                    playlistPage?.songsPage?.items?.map(Innertube.SongItem::asMediaItem)?.let { mediaItems ->
                                        binder?.stopRadio()
                                        binder?.player?.forcePlayAtIndex(mediaItems, index)
                                    }
                                }
                            )
                    )
                }

                if (playlistPage == null && hasError) {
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

                            SecondaryTextButton(
                                text = "Retry",
                                onClick = {
                                    hasError = false
                                    retryCount++
                                }
                            )
                        }
                    }
                } else if (playlistPage == null) {
                    item(key = "loading") {
                        ShimmerHost(
                            modifier = Modifier
                                .fillParentMaxSize()
                        ) {
                            repeat(4) {
                                SongItemPlaceholder(thumbnailSizeDp = songThumbnailSizeDp)
                            }
                        }
                    }
                } else if (playlistPage?.songsPage?.items.isNullOrEmpty()) {
                    item(key = "empty") {
                        BasicText(
                            text = "No songs found",
                            style = typography.xs.secondary.center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 32.dp)
                        )
                    }
                }
            }

            FloatingActionsContainerWithScrollToTop(
                lazyListState = lazyListState,
                iconId = R.drawable.shuffle,
                onClick = {
                    playlistPage?.songsPage?.items?.let { songs ->
                        if (songs.isNotEmpty()) {
                            binder?.stopRadio()
                            binder?.player?.forcePlayFromBeginning(
                                songs.shuffled().map(Innertube.SongItem::asMediaItem)
                            )
                        }
                    }
                }
            )
        }
        }
    }
}
