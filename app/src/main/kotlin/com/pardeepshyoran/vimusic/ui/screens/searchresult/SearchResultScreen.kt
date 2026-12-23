package com.pardeepshyoran.vimusic.ui.screens.searchresult

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.pardeepshyoran.compose.persist.PersistMapCleanup
import com.pardeepshyoran.compose.persist.persistMap
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.models.bodies.SearchBody
import com.pardeepshyoran.innertube.requests.searchPage
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.compose.routing.RouteHandler
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.NonQueuedMediaItemMenu
import com.pardeepshyoran.vimusic.ui.components.themed.Scaffold
import com.pardeepshyoran.vimusic.ui.items.AlbumItem
import com.pardeepshyoran.vimusic.ui.items.AlbumItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.ArtistItem
import com.pardeepshyoran.vimusic.ui.items.ArtistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.PlaylistItem
import com.pardeepshyoran.vimusic.ui.items.PlaylistItemPlaceholder
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.items.SongItemPlaceholder
import com.pardeepshyoran.vimusic.ui.screens.albumRoute
import com.pardeepshyoran.vimusic.ui.screens.artistRoute
import com.pardeepshyoran.vimusic.ui.screens.globalRoutes
import com.pardeepshyoran.vimusic.ui.screens.playlistRoute
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.SEARCH_RESULT_TABS_MIGRATED_KEY
import com.pardeepshyoran.vimusic.utils.SEARCH_TAB_ALBUMS
import com.pardeepshyoran.vimusic.utils.SEARCH_TAB_ARTISTS
import com.pardeepshyoran.vimusic.utils.SEARCH_TAB_FEATURED
import com.pardeepshyoran.vimusic.utils.SEARCH_TAB_PLAYLISTS
import com.pardeepshyoran.vimusic.utils.SEARCH_TAB_SONGS
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.clampSearchResultTabIndex
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.normalizeSearchResultTabIndex
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.searchResultScreenTabIndexKey

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun SearchResultScreen(query: String, onSearchAgain: () -> Unit) {
    val context = LocalContext.current
    val saveableStateHolder = rememberSaveableStateHolder()
    remember(context) {
        val preferences = context.preferences
        if (!preferences.getBoolean(SEARCH_RESULT_TABS_MIGRATED_KEY, false)) {
            val savedIndex = preferences.getInt(searchResultScreenTabIndexKey, SEARCH_TAB_SONGS)
            val migratedIndex = normalizeSearchResultTabIndex(savedIndex)
            preferences.edit {
                putInt(searchResultScreenTabIndexKey, migratedIndex)
                putBoolean(SEARCH_RESULT_TABS_MIGRATED_KEY, true)
            }
        }
        true
    }
    val (savedTabIndex, onTabIndexChanges) = rememberPreference(
        searchResultScreenTabIndexKey,
        SEARCH_TAB_SONGS
    )
    val tabIndex = clampSearchResultTabIndex(savedTabIndex)

    PersistMapCleanup(tagPrefix = "searchResults/$query/")

    RouteHandler(listenToGlobalEmitter = true) {
        globalRoutes()

        host {
            val headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit = {
                Header(
                    title = query,
                    modifier = Modifier
                        .pointerInput(Unit) {
                            detectTapGestures {
                                context.persistMap?.keys?.removeAll {
                                    it.startsWith("searchResults/$query/")
                                }
                                onSearchAgain()
                            }
                        }
                )
            }

            val emptyItemsText = "No results found. Please try a different query or category"

            Scaffold(
                topIconButtonId = R.drawable.chevron_back,
                topIconContentDescription = "Back",
                onTopIconButtonClick = pop,
                tabIndex = tabIndex,
                onTabChanged = { newTabIndex ->
                    onTabIndexChanges(clampSearchResultTabIndex(newTabIndex))
                },
                activeIconFor = { index ->
                    when (index) {
                        SEARCH_TAB_SONGS -> R.drawable.musical_notes
                        SEARCH_TAB_ALBUMS -> R.drawable.disc_filled
                        SEARCH_TAB_ARTISTS -> R.drawable.person_filled
                        SEARCH_TAB_PLAYLISTS -> R.drawable.playlist_filled
                        SEARCH_TAB_FEATURED -> R.drawable.featured_playlist_filled
                        else -> R.drawable.musical_notes
                    }
                },
                tabColumnContent = { Item ->
                    Item(SEARCH_TAB_SONGS, "Songs", R.drawable.musical_notes)
                    Item(SEARCH_TAB_ALBUMS, "Albums", R.drawable.disc)
                    Item(SEARCH_TAB_ARTISTS, "Artists", R.drawable.person)
                    Item(SEARCH_TAB_PLAYLISTS, "Playlists", R.drawable.playlist)
                    Item(SEARCH_TAB_FEATURED, "Featured", R.drawable.featured_playlist)
                }
            ) { tabIndex ->
                saveableStateHolder.SaveableStateProvider(tabIndex) {
                    when (tabIndex) {
                        SEARCH_TAB_SONGS -> {
                            val binder = LocalPlayerServiceBinder.current
                            val menuState = LocalMenuState.current
                            val thumbnailSizeDp = Dimensions.thumbnails.song
                            val thumbnailSizePx = thumbnailSizeDp.px

                            ItemsPage(
                                tag = "searchResults/$query/songs",
                                itemsPageProvider = { continuation ->
                                    if (continuation == null) {
                                        Innertube.searchPage(
                                            body = SearchBody(query = query, params = Innertube.SearchFilter.Song.value),
                                            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                                        )
                                    } else {
                                        Innertube.searchPage(
                                            body = ContinuationBody(continuation = continuation),
                                            fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                                        )
                                    }
                                },
                                emptyItemsText = emptyItemsText,
                                headerContent = headerContent,
                                itemContent = { song ->
                                    SongItem(
                                        song = song,
                                        thumbnailSizePx = thumbnailSizePx,
                                        thumbnailSizeDp = thumbnailSizeDp,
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
                                                    binder?.player?.forcePlay(song.asMediaItem)
                                                    binder?.setupRadio(song.info?.endpoint)
                                                }
                                            )
                                    )
                                },
                                itemPlaceholderContent = {
                                    SongItemPlaceholder(thumbnailSizeDp = thumbnailSizeDp)
                                }
                            )
                        }

                        SEARCH_TAB_ALBUMS -> {
                            val thumbnailSizeDp = 108.dp
                            val thumbnailSizePx = thumbnailSizeDp.px

                            ItemsPage(
                                tag = "searchResults/$query/albums",
                                itemsPageProvider = { continuation ->
                                    if (continuation == null) {
                                        Innertube.searchPage(
                                            body = SearchBody(query = query, params = Innertube.SearchFilter.Album.value),
                                            fromMusicShelfRendererContent = Innertube.AlbumItem::from
                                        )
                                    } else {
                                        Innertube.searchPage(
                                            body = ContinuationBody(continuation = continuation),
                                            fromMusicShelfRendererContent = Innertube.AlbumItem::from
                                        )
                                    }
                                },
                                emptyItemsText = emptyItemsText,
                                headerContent = headerContent,
                                itemContent = { album ->
                                    AlbumItem(
                                        album = album,
                                        thumbnailSizePx = thumbnailSizePx,
                                        thumbnailSizeDp = thumbnailSizeDp,
                                        modifier = Modifier
                                            .clickable(onClick = { albumRoute(album.key) })
                                    )

                                },
                                itemPlaceholderContent = {
                                    AlbumItemPlaceholder(thumbnailSizeDp = thumbnailSizeDp)
                                }
                            )
                        }

                        SEARCH_TAB_ARTISTS -> {
                            val thumbnailSizeDp = 64.dp
                            val thumbnailSizePx = thumbnailSizeDp.px

                            ItemsPage(
                                tag = "searchResults/$query/artists",
                                itemsPageProvider = { continuation ->
                                    if (continuation == null) {
                                        Innertube.searchPage(
                                            body = SearchBody(query = query, params = Innertube.SearchFilter.Artist.value),
                                            fromMusicShelfRendererContent = Innertube.ArtistItem::from
                                        )
                                    } else {
                                        Innertube.searchPage(
                                            body = ContinuationBody(continuation = continuation),
                                            fromMusicShelfRendererContent = Innertube.ArtistItem::from
                                        )
                                    }
                                },
                                emptyItemsText = emptyItemsText,
                                headerContent = headerContent,
                                itemContent = { artist ->
                                    ArtistItem(
                                        artist = artist,
                                        thumbnailSizePx = thumbnailSizePx,
                                        thumbnailSizeDp = thumbnailSizeDp,
                                        modifier = Modifier
                                            .clickable(onClick = { artistRoute(artist.key) })
                                    )
                                },
                                itemPlaceholderContent = {
                                    ArtistItemPlaceholder(thumbnailSizeDp = thumbnailSizeDp)
                                }
                            )
                        }

                        SEARCH_TAB_PLAYLISTS, SEARCH_TAB_FEATURED -> {
                            val thumbnailSizeDp = 108.dp
                            val thumbnailSizePx = thumbnailSizeDp.px

                            ItemsPage(
                                tag = "searchResults/$query/${if (tabIndex == SEARCH_TAB_PLAYLISTS) "playlists" else "featured"}",
                                itemsPageProvider = { continuation ->
                                    if (continuation == null) {
                                        val filter = if (tabIndex == SEARCH_TAB_PLAYLISTS) {
                                            Innertube.SearchFilter.CommunityPlaylist
                                        } else {
                                            Innertube.SearchFilter.FeaturedPlaylist
                                        }

                                        Innertube.searchPage(
                                            body = SearchBody(query = query, params = filter.value),
                                            fromMusicShelfRendererContent = Innertube.PlaylistItem::from
                                        )
                                    } else {
                                        Innertube.searchPage(
                                            body = ContinuationBody(continuation = continuation),
                                            fromMusicShelfRendererContent = Innertube.PlaylistItem::from
                                        )
                                    }
                                },
                                emptyItemsText = emptyItemsText,
                                headerContent = headerContent,
                                itemContent = { playlist ->
                                    PlaylistItem(
                                        playlist = playlist,
                                        thumbnailSizePx = thumbnailSizePx,
                                        thumbnailSizeDp = thumbnailSizeDp,
                                        modifier = Modifier
                                            .clickable(onClick = { playlistRoute(playlist.key) })
                                    )
                                },
                                itemPlaceholderContent = {
                                    PlaylistItemPlaceholder(thumbnailSizeDp = thumbnailSizeDp)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
