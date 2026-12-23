package com.pardeepshyoran.vimusic.ui.screens.localplaylist

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.requests.playlistPage
import com.pardeepshyoran.compose.reordering.ReorderingLazyColumn
import com.pardeepshyoran.compose.reordering.animateItemPlacement
import com.pardeepshyoran.compose.reordering.draggedItem
import com.pardeepshyoran.compose.reordering.rememberReorderingState
import com.pardeepshyoran.compose.reordering.reorder
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.databaseTransaction
import com.pardeepshyoran.vimusic.models.PlaylistWithSongs
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.themed.ConfirmationDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DownloadQualityDialog
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.components.themed.InPlaylistMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.Menu
import com.pardeepshyoran.vimusic.ui.components.themed.MenuEntry
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.screens.home.LibraryFilterBar
import com.pardeepshyoran.vimusic.ui.styling.rememberThemeRipple
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.PlaylistUtils
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.completed
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlayAtIndex
import com.pardeepshyoran.vimusic.utils.forcePlayFromBeginning
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun LocalPlaylistSongs(
    playlistId: Long,
    onDelete: () -> Unit,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()

    var playlistWithSongs by persist<PlaylistWithSongs?>("localPlaylist/$playlistId/playlistWithSongs")
    val currentPlaylistWithSongs by rememberUpdatedState(playlistWithSongs)

    LaunchedEffect(playlistId) {
        Database.playlistWithSongs(playlistId).filterNotNull().collect { playlistWithSongs = it }
    }

    val filterState = rememberSaveable(playlistId, saver = TextFieldState.Saver) {
        TextFieldState()
    }
    val filterQuery = filterState.text.toString()
    val isFiltering = filterQuery.isNotBlank()
    val allSongs = playlistWithSongs?.songs.orEmpty()
    val displayedSongs = remember(allSongs, filterQuery) {
        PlaylistUtils.filterSongs(allSongs, filterQuery)
    }

    var isSyncing by remember(playlistId) {
        mutableStateOf(false)
    }

    val exportM3uLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = currentPlaylistWithSongs ?: return@rememberLauncherForActivityResult
        val playlistName = snapshot.playlist.name
        val songsSnapshot = snapshot.songs

        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val m3u = PlaylistUtils.formatM3u(
                        playlistName = playlistName,
                        songs = songsSnapshot
                    )
                    appContext.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        outputStream.write(m3u.toByteArray(Charsets.UTF_8))
                    } ?: error("Couldn't open output stream")
                }
            }

            result.onSuccess {
                appContext.toast("Exported ${songsSnapshot.size} songs to M3U")
            }.onFailure { error ->
                appContext.toast(error.message ?: "Failed to export playlist")
            }
        }
    }

    val lazyListState = rememberLazyListState()

    val reorderingState = rememberReorderingState(
        lazyListState = lazyListState,
        key = allSongs,
        onDragEnd = { fromIndex, toIndex ->
            query {
                Database.move(playlistId, fromIndex, toIndex)
            }
        },
        extraItemCount = 1
    )

    var isRenaming by rememberSaveable {
        mutableStateOf(false)
    }

    if (isRenaming) {
        TextFieldDialog(
            hintText = "Enter the playlist name",
            initialTextInput = playlistWithSongs?.playlist?.name ?: "",
            onDismiss = { isRenaming = false },
            onDone = { text ->
                query {
                    playlistWithSongs?.playlist?.copy(name = text)?.let(Database::update)
                }
            }
        )
    }

    var isDeleting by rememberSaveable {
        mutableStateOf(false)
    }

    var isChoosingDownloadQuality by rememberSaveable {
        mutableStateOf(false)
    }

    if (isChoosingDownloadQuality) {
        val songsToDownload = playlistWithSongs?.songs.orEmpty()
        DownloadQualityDialog(
            title = "Download playlist",
            subtitle = "${songsToDownload.size} songs",
            onDismiss = { isChoosingDownloadQuality = false },
            onConfirm = { quality, codec ->
                OfflineDownloadService.downloadSongs(
                    context = context,
                    mediaItems = songsToDownload.map(Song::asMediaItem),
                    quality = quality,
                    codec = codec,
                )
            }
        )
    }

    if (isDeleting) {
        ConfirmationDialog(
            text = "Do you really want to delete this playlist?",
            onDismiss = { isDeleting = false },
            onConfirm = {
                query {
                    playlistWithSongs?.playlist?.let(Database::delete)
                }
                onDelete()
            }
        )
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSizePx = thumbnailSizeDp.px

    val rippleIndication = rememberThemeRipple(bounded = false)

    Box {
        ReorderingLazyColumn(
            reorderingState = reorderingState,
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
                Column(modifier = Modifier.fillMaxWidth()) {
                    Header(
                        title = playlistWithSongs?.playlist?.name ?: "Unknown",
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                    ) {
                        SecondaryTextButton(
                            text = "Enqueue",
                            enabled = allSongs.isNotEmpty(),
                            onClick = {
                                allSongs
                                    .map(Song::asMediaItem)
                                    .let { mediaItems ->
                                        binder?.player?.enqueue(mediaItems)
                                    }
                            }
                        )

                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                        )

                        HeaderIconButton(
                            icon = R.drawable.ellipsis_horizontal,
                            color = colorPalette.text,
                            contentDescription = "More options",
                            onClick = {
                                menuState.display {
                                    Menu {
                                        playlistWithSongs?.playlist?.browseId?.let { browseId ->
                                            MenuEntry(
                                                icon = R.drawable.sync,
                                                text = if (isSyncing) "Syncing..." else "Sync",
                                                enabled = !isSyncing,
                                                onClick = {
                                                    menuState.hide()
                                                    if (isSyncing) return@MenuEntry
                                                    isSyncing = true

                                                    coroutineScope.launch {
                                                        try {
                                                            val remotePlaylist = withContext(Dispatchers.IO) {
                                                                Innertube.playlistPage(BrowseBody(browseId = browseId))
                                                                    ?.completed()
                                                                    ?.getOrNull()
                                                            }
                                                            val remoteSongs = remotePlaylist?.songsPage?.items
                                                            if (remoteSongs == null) {
                                                                appContext.toast("Failed to sync playlist")
                                                                return@launch
                                                            }

                                                            val remoteMediaItems = remoteSongs.map(Innertube.SongItem::asMediaItem)
                                                            val remoteSongIds = remoteMediaItems.map { it.mediaId }
                                                            val localSongIds = currentPlaylistWithSongs?.songs?.map(Song::id).orEmpty()
                                                            val mergedSongIds = PlaylistUtils.mergeSyncedSongs(
                                                                localSongIds = localSongIds,
                                                                remoteSongIds = remoteSongIds
                                                            )

                                                            val localIdSet = localSongIds.toSet()
                                                            val remoteIdSet = remoteSongIds.toSet()
                                                            val addedCount = remoteIdSet.count { it !in localIdSet }
                                                            val keptCount = localIdSet.count { it !in remoteIdSet }

                                                            databaseTransaction {
                                                                Database.clearPlaylist(playlistId)
                                                                remoteMediaItems.forEach(Database::insert)
                                                                mergedSongIds
                                                                    .mapIndexed { position, songId ->
                                                                        SongPlaylistMap(
                                                                            songId = songId,
                                                                            playlistId = playlistId,
                                                                            position = position
                                                                        )
                                                                    }
                                                                    .let(Database::insertSongPlaylistMaps)
                                                            }

                                                            val message = if (addedCount == 0 && keptCount == 0) {
                                                                "Playlist is already up to date"
                                                            } else {
                                                                "Synced (+$addedCount added, $keptCount local kept)"
                                                            }
                                                            appContext.toast(message)
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            appContext.toast(e.message ?: "Failed to sync playlist")
                                                        } finally {
                                                            isSyncing = false
                                                        }
                                                    }
                                                }
                                            )
                                        }

                                        MenuEntry(
                                            icon = R.drawable.download,
                                            text = "Download playlist",
                                            enabled = allSongs.isNotEmpty(),
                                            onClick = {
                                                menuState.hide()
                                                isChoosingDownloadQuality = true
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.export_m3u,
                                            text = "Export M3U",
                                            enabled = allSongs.isNotEmpty(),
                                            onClick = {
                                                menuState.hide()
                                                val fileName = "${PlaylistUtils.sanitizeFileName(playlistWithSongs?.playlist?.name.orEmpty())}.m3u8"
                                                try {
                                                    exportM3uLauncher.launch(fileName)
                                                } catch (_: ActivityNotFoundException) {
                                                    context.toast("Couldn't find an application to create documents")
                                                }
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.pencil,
                                            text = "Rename",
                                            onClick = {
                                                menuState.hide()
                                                isRenaming = true
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.trash,
                                            text = "Delete",
                                            onClick = {
                                                menuState.hide()
                                                isDeleting = true
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    }

                    LibraryFilterBar(
                        state = filterState,
                        placeholder = "Filter songs",
                        modifier = Modifier
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    )

                    if (isSyncing) {
                        val infiniteTransition = rememberInfiniteTransition(label = "playlistSync")
                        val syncRotation by infiniteTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1000, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "playlistSyncRotation"
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.sync),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(colorPalette.accent),
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = syncRotation }
                            )

                            BasicText(
                                text = "Syncing playlist...",
                                style = typography.xxs.secondary
                            )
                        }
                    }
                }
            }

            if (isFiltering && displayedSongs.isEmpty() && allSongs.isNotEmpty()) {
                item(key = "empty_filter") {
                    BasicText(
                        text = "No matching songs",
                        style = typography.xs.secondary.center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp)
                    )
                }
            }

            itemsIndexed(
                items = displayedSongs,
                key = { _, song -> song.id },
                contentType = { _, song -> song },
            ) { index, song ->
                val actualIndex = if (isFiltering) {
                    allSongs.indexOfFirst { it.id == song.id }.takeIf { it >= 0 } ?: index
                } else {
                    index
                }

                SongItem(
                    song = song,
                    thumbnailSizePx = thumbnailSizePx,
                    thumbnailSizeDp = thumbnailSizeDp,
                    trailingContent = if (!isFiltering) ({
                        IconButton(
                            icon = R.drawable.reorder,
                            color = colorPalette.textDisabled,
                            indication = rippleIndication,
                            onClick = {},
                            contentDescription = "Reorder",
                            modifier = Modifier
                                .reorder(reorderingState = reorderingState, index = index)
                                .size(20.dp)
                        )
                    }) else null,
                    modifier = Modifier
                        .combinedClickable(
                            onLongClick = {
                                menuState.display {
                                    InPlaylistMediaItemMenu(
                                        playlistId = playlistId,
                                        positionInPlaylist = actualIndex,
                                        song = song,
                                        onDismiss = menuState::hide
                                    )
                                }
                            },
                            onClick = {
                                displayedSongs
                                    .map(Song::asMediaItem)
                                    .let { mediaItems ->
                                        binder?.stopRadio()
                                        binder?.player?.forcePlayAtIndex(mediaItems, index)
                                    }
                            }
                        )
                        .let { mod ->
                            if (!isFiltering) {
                                mod
                                    .animateItemPlacement(scope = this, reorderingState = reorderingState)
                                    .draggedItem(reorderingState = reorderingState, index = index)
                            } else {
                                mod
                            }
                        }
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyListState = lazyListState,
            iconId = R.drawable.shuffle,
            visible = !reorderingState.isDragging,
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
