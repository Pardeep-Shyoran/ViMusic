package com.pardeepshyoran.vimusic.ui.screens.home

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import com.pardeepshyoran.compose.persist.PersistMapCleanup
import com.pardeepshyoran.compose.routing.RouteHandler
import com.pardeepshyoran.compose.routing.defaultStacking
import com.pardeepshyoran.compose.routing.defaultStill
import com.pardeepshyoran.compose.routing.defaultUnstacking
import com.pardeepshyoran.compose.routing.isStacking
import com.pardeepshyoran.compose.routing.isUnknown
import com.pardeepshyoran.compose.routing.isUnstacking
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.BuiltInPlaylist
import com.pardeepshyoran.vimusic.models.SearchQuery
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.ui.components.themed.Scaffold
import com.pardeepshyoran.vimusic.ui.screens.albumRoute
import com.pardeepshyoran.vimusic.ui.screens.artistRoute
import com.pardeepshyoran.vimusic.ui.screens.builtInPlaylistRoute
import com.pardeepshyoran.vimusic.ui.screens.builtinplaylist.BuiltInPlaylistScreen
import com.pardeepshyoran.vimusic.ui.screens.builtinplaylist.BuiltInPlaylistSongs
import com.pardeepshyoran.vimusic.ui.screens.globalRoutes
import com.pardeepshyoran.vimusic.ui.screens.listeningStatsRoute
import com.pardeepshyoran.vimusic.ui.screens.localPlaylistRoute
import com.pardeepshyoran.vimusic.ui.screens.localplaylist.LocalPlaylistScreen
import com.pardeepshyoran.vimusic.ui.screens.playlistRoute
import com.pardeepshyoran.vimusic.ui.screens.search.SearchScreen
import com.pardeepshyoran.vimusic.ui.screens.searchResultRoute
import com.pardeepshyoran.vimusic.ui.screens.searchRoute
import com.pardeepshyoran.vimusic.ui.screens.searchresult.SearchResultScreen
import com.pardeepshyoran.vimusic.ui.screens.settings.SettingsScreen
import com.pardeepshyoran.vimusic.ui.screens.settingsRoute
import com.pardeepshyoran.vimusic.ui.screens.stats.ListeningStatsScreen
import com.pardeepshyoran.vimusic.utils.homeScreenTabIndexKey
import com.pardeepshyoran.vimusic.utils.pauseSearchHistoryKey
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.rememberPreference

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun HomeScreen(onPlaylistUrl: (String) -> Unit) {
    val saveableStateHolder = rememberSaveableStateHolder()

    PersistMapCleanup("home/")

    RouteHandler(
        listenToGlobalEmitter = true,
        transitionSpec = {
            when {
                isStacking -> defaultStacking
                isUnstacking -> defaultUnstacking
                isUnknown -> when {
                    initialState.route == searchRoute && targetState.route == searchResultRoute -> defaultStacking
                    initialState.route == searchResultRoute && targetState.route == searchRoute -> defaultUnstacking
                    else -> defaultStill
                }

                else -> defaultStill
            }
        }
    ) {
        globalRoutes()

        settingsRoute(this) {
            SettingsScreen()
        }

        listeningStatsRoute(this) {
            ListeningStatsScreen(onBack = pop)
        }

        if (route == localPlaylistRoute) {
            val playlistId = parameters.getOrNull(0) as? Long
            if (playlistId != null) {
                LocalPlaylistScreen(playlistId = playlistId)
            } else {
                LaunchedEffect(route) { pop() }
            }
        }

        if (route == builtInPlaylistRoute) {
            val builtInPlaylist = parameters.getOrNull(0) as? BuiltInPlaylist
            if (builtInPlaylist != null) {
                BuiltInPlaylistScreen(builtInPlaylist = builtInPlaylist)
            } else {
                LaunchedEffect(route) { pop() }
            }
        }

        if (route == searchResultRoute) {
            val query = parameters.getOrNull(0) as? String
            if (query != null) {
                SearchResultScreen(
                    query = query,
                    onSearchAgain = {
                        searchRoute(query)
                    }
                )
            } else {
                LaunchedEffect(route) { pop() }
            }
        }

        if (route == searchRoute) {
            val initialTextInput = (parameters.getOrNull(0) as? String).orEmpty()
            val context = LocalContext.current

            SearchScreen(
                initialTextInput = initialTextInput,
                onSearch = { query ->
                    pop()
                    searchResultRoute(query)

                    if (!context.preferences.getBoolean(pauseSearchHistoryKey, false)) {
                        query {
                            Database.insert(SearchQuery(query = query))
                        }
                    }
                },
                onViewPlaylist = onPlaylistUrl
            )
        }

        host {
            val (tabIndex, onTabChanged) = rememberPreference(
                homeScreenTabIndexKey,
                defaultValue = 0
            )
            val safeTabIndex = if (tabIndex in 0..6) tabIndex else 0

            Scaffold(
                topIconButtonId = R.drawable.settings,
                topIconContentDescription = "Settings",
                onTopIconButtonClick = { settingsRoute() },
                tabIndex = safeTabIndex,
                onTabChanged = onTabChanged,
                activeIconFor = { index ->
                    when (index) {
                        0 -> R.drawable.sparkles_filled
                        1 -> R.drawable.musical_notes
                        2 -> R.drawable.playlist_filled
                        3 -> R.drawable.person_filled
                        4 -> R.drawable.disc_filled
                        5 -> R.drawable.download_for_offline_filled
                        6 -> R.drawable.trending
                        else -> R.drawable.sparkles
                    }
                },
                tabColumnContent = { Item ->
                    Item(0, "Quick picks", R.drawable.sparkles)
                    Item(1, "Songs", R.drawable.musical_notes)
                    Item(2, "Playlists", R.drawable.playlist)
                    Item(3, "Artists", R.drawable.person)
                    Item(4, "Albums", R.drawable.disc)
                    Item(5, "Downloads", R.drawable.download_for_offline)
                    Item(6, "Trending", R.drawable.trending)
                }
            ) { currentTabIndex ->
                saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
                    when (currentTabIndex) {
                        0 -> QuickPicks(
                            onAlbumClick = { albumRoute(it) },
                            onArtistClick = { artistRoute(it) },
                            onPlaylistClick = { playlistRoute(it) },
                            onSearchClick = { searchRoute("") },
                            onStatsClick = { listeningStatsRoute() },
                            onTrendingClick = { onTabChanged(6) }
                        )

                        1 -> HomeSongs(
                            onSearchClick = { searchRoute("") }
                        )

                        2 -> HomePlaylists(
                            onBuiltInPlaylist = { builtInPlaylistRoute(it) },
                            onPlaylistClick = { localPlaylistRoute(it.id) },
                            onSearchClick = { searchRoute("") }
                        )

                        3 -> HomeArtistList(
                            onArtistClick = { artistRoute(it.id) },
                            onSearchClick = { searchRoute("") }
                        )

                        4 -> HomeAlbums(
                            onAlbumClick = { albumRoute(it.id) },
                            onSearchClick = { searchRoute("") }
                        )

                        5 -> BuiltInPlaylistSongs(
                            builtInPlaylist = BuiltInPlaylist.Offline,
                            titleOverride = "Downloads"
                        )

                        6 -> TrendingScreen(
                            onArtistClick = { artistRoute(it) },
                            onPlaylistClick = { playlistRoute(it) },
                            onSearchClick = { searchRoute("") }
                        )
                    }
                }
            }
        }
    }
}
