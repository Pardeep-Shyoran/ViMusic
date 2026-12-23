package com.pardeepshyoran.vimusic.ui.screens.home

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.compose.persist.persistList
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.requests.playlistPage
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.databaseTransaction
import com.pardeepshyoran.vimusic.enums.BuiltInPlaylist
import com.pardeepshyoran.vimusic.enums.PlaylistSortBy
import com.pardeepshyoran.vimusic.enums.SortOrder
import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.PlaylistPreview
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.TextFieldDialog
import com.pardeepshyoran.vimusic.ui.items.PlaylistItem
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.PlaylistUtils
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.completed
import com.pardeepshyoran.vimusic.utils.playlistSortByKey
import com.pardeepshyoran.vimusic.utils.playlistSortOrderKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun HomePlaylists(
    onBuiltInPlaylist: (BuiltInPlaylist) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onSearchClick: () -> Unit,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val coroutineScope = rememberCoroutineScope()

    var isCreatingANewPlaylist by rememberSaveable {
        mutableStateOf(false)
    }

    if (isCreatingANewPlaylist) {
        TextFieldDialog(
            hintText = "Enter the playlist name",
            onDismiss = {
                isCreatingANewPlaylist = false
            },
            onDone = { text ->
                query {
                    Database.insert(Playlist(name = text))
                }
            }
        )
    }

    var isImportingFromUrl by rememberSaveable {
        mutableStateOf(false)
    }
    var isImportingUrl by remember {
        mutableStateOf(false)
    }

    if (isImportingFromUrl) {
        TextFieldDialog(
            hintText = "Paste YouTube playlist URL",
            doneText = "Import",
            isTextInputValid = { it.isNotBlank() },
            onDismiss = {
                isImportingFromUrl = false
            },
            onDone = { rawUrl ->
                val browseId = PlaylistUtils.toPlaylistBrowseId(rawUrl)
                if (browseId == null) {
                    appContext.toast("Invalid YouTube playlist URL")
                    return@TextFieldDialog
                }

                if (isImportingUrl) return@TextFieldDialog
                isImportingUrl = true

                coroutineScope.launch {
                    try {
                        val remotePlaylist = withContext(Dispatchers.IO) {
                            Innertube.playlistPage(BrowseBody(browseId = browseId))
                                ?.completed()
                                ?.getOrNull()
                        }
                        val remoteSongs = remotePlaylist?.songsPage?.items
                        if (remoteSongs == null) {
                            appContext.toast("Failed to import playlist")
                            return@launch
                        }

                        val imported = databaseTransaction {
                            val playlistName = remotePlaylist.title?.takeIf { it.isNotBlank() } ?: "Imported playlist"
                            val insertedPlaylistId = Database.insert(
                                Playlist(name = playlistName, browseId = browseId)
                            )
                            if (insertedPlaylistId <= 0L) return@databaseTransaction null

                            val mediaItems = remoteSongs.map(Innertube.SongItem::asMediaItem)
                            mediaItems.forEach(Database::insert)
                            mediaItems
                                .mapIndexed { index, mediaItem ->
                                    SongPlaylistMap(
                                        songId = mediaItem.mediaId,
                                        playlistId = insertedPlaylistId,
                                        position = index
                                    )
                                }
                                .let(Database::insertSongPlaylistMaps)

                            playlistName to mediaItems.size
                        }

                        if (imported != null) {
                            appContext.toast("Imported \"${imported.first}\" (${imported.second} songs)")
                        } else {
                            appContext.toast("Failed to import playlist")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        appContext.toast(e.message ?: "Failed to import playlist")
                    } finally {
                        isImportingUrl = false
                    }
                }
            }
        )
    }

    var sortBy by rememberPreference(playlistSortByKey, PlaylistSortBy.DateAdded)
    var sortOrder by rememberPreference(playlistSortOrderKey, SortOrder.Descending)

    var items by persistList<PlaylistPreview>("home/playlists")

    LaunchedEffect(sortBy, sortOrder) {
        Database.playlistPreviews(sortBy, sortOrder).collect { items = it }
    }

    val filterState = rememberSaveable(Unit, saver = TextFieldState.Saver) {
        TextFieldState()
    }
    val filterQuery = filterState.text.toString()
    val normalizedFilter = filterQuery.trim().lowercase(Locale.ROOT)
    val showFavorites = normalizedFilter.isEmpty() || "favorites".contains(normalizedFilter)
    val showOffline = normalizedFilter.isEmpty() || "offline".contains(normalizedFilter)
    val filteredItems = remember(items, filterQuery) {
        PlaylistUtils.filterPlaylists(items, filterQuery)
    }

    val sortOrderIconRotation by animateFloatAsState(
        targetValue = if (sortOrder == SortOrder.Ascending) 0f else 180f,
        animationSpec = tween(durationMillis = 400, easing = LinearEasing)
    )

    val thumbnailSizeDp = 108.dp
    val thumbnailSizePx = thumbnailSizeDp.px

    val lazyGridState = rememberLazyGridState()

    Box {
        LazyVerticalGrid(
            state = lazyGridState,
            columns = GridCells.Adaptive(Dimensions.thumbnails.song * 2 + Dimensions.itemsVerticalPadding * 2),
            contentPadding = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Vertical + WindowInsetsSides.End).asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(Dimensions.itemsVerticalPadding * 2),
            horizontalArrangement = Arrangement.spacedBy(
                space = Dimensions.itemsVerticalPadding * 2,
                alignment = Alignment.CenterHorizontally
            ),
            modifier = Modifier
                .fillMaxSize()
                .background(colorPalette.background0)
        ) {
            item(key = "header", contentType = 0, span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Header(title = "Playlists") {
                        SecondaryTextButton(
                            text = "New playlist",
                            onClick = { isCreatingANewPlaylist = true }
                        )

                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                        )

                        HeaderIconButton(
                            icon = R.drawable.format_list_numbered,
                            color = if (sortBy == PlaylistSortBy.SongCount) colorPalette.text else colorPalette.textDisabled,
                            onClick = { sortBy = PlaylistSortBy.SongCount },
                            contentDescription = "Sort by song count"
                        )

                        HeaderIconButton(
                            icon = R.drawable.sort_by_alpha,
                            color = if (sortBy == PlaylistSortBy.Name) colorPalette.text else colorPalette.textDisabled,
                            onClick = { sortBy = PlaylistSortBy.Name },
                            contentDescription = "Sort by name"
                        )

                        HeaderIconButton(
                            icon = R.drawable.time,
                            color = if (sortBy == PlaylistSortBy.DateAdded) colorPalette.text else colorPalette.textDisabled,
                            onClick = { sortBy = PlaylistSortBy.DateAdded },
                            contentDescription = "Sort by date added"
                        )

                        Spacer(
                            modifier = Modifier
                                .width(2.dp)
                        )

                        HeaderIconButton(
                            icon = R.drawable.arrow_up,
                            color = colorPalette.text,
                            onClick = { sortOrder = !sortOrder },
                            contentDescription = "Toggle sort order",
                            modifier = Modifier
                                .graphicsLayer { rotationZ = sortOrderIconRotation }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    ) {
                        LibraryFilterBar(
                            state = filterState,
                            placeholder = "Filter playlists",
                            modifier = Modifier.weight(1f)
                        )

                        SecondaryTextButton(
                            text = if (isImportingUrl) "Importing..." else "Import YT URL",
                            enabled = !isImportingUrl,
                            onClick = { isImportingFromUrl = true }
                        )
                    }
                }
            }

            if (showFavorites) {
                item(key = "favorites") {
                    PlaylistItem(
                        icon = R.drawable.heart,
                        colorTint = colorPalette.red,
                        name = "Favorites",
                        songCount = null,
                        thumbnailSizeDp = thumbnailSizeDp,
                        alternative = true,
                        modifier = Modifier
                            .clickable(onClick = { onBuiltInPlaylist(BuiltInPlaylist.Favorites) })
                            .animateItem()
                    )
                }
            }

            if (showOffline) {
                item(key = "offline") {
                    PlaylistItem(
                        icon = R.drawable.download_for_offline,
                        colorTint = colorPalette.blue,
                        name = "Offline",
                        songCount = null,
                        thumbnailSizeDp = thumbnailSizeDp,
                        alternative = true,
                        modifier = Modifier
                            .clickable(onClick = { onBuiltInPlaylist(BuiltInPlaylist.Offline) })
                            .animateItem()
                    )
                }
            }

            if (normalizedFilter.isNotEmpty() && !showFavorites && !showOffline && filteredItems.isEmpty()) {
                item(key = "empty_filter", span = { GridItemSpan(maxLineSpan) }) {
                    BasicText(
                        text = "No matching playlists",
                        style = typography.xs.secondary.center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp)
                    )
                }
            }

            items(items = filteredItems, key = { it.playlist.id }) { playlistPreview ->
                PlaylistItem(
                    playlist = playlistPreview,
                    thumbnailSizeDp = thumbnailSizeDp,
                    thumbnailSizePx = thumbnailSizePx,
                    alternative = true,
                    modifier = Modifier
                        .clickable(onClick = { onPlaylistClick(playlistPreview.playlist) })
                        .animateItem()
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyGridState = lazyGridState,
            iconId = R.drawable.search,
            onClick = onSearchClick
        )
    }
}
