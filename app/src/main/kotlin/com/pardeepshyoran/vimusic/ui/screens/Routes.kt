package com.pardeepshyoran.vimusic.ui.screens

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.pardeepshyoran.compose.routing.Route0
import com.pardeepshyoran.compose.routing.Route1
import com.pardeepshyoran.compose.routing.RouteHandlerScope
import com.pardeepshyoran.vimusic.enums.BuiltInPlaylist
import com.pardeepshyoran.vimusic.ui.screens.album.AlbumScreen
import com.pardeepshyoran.vimusic.ui.screens.artist.ArtistScreen
import com.pardeepshyoran.vimusic.ui.screens.playlist.PlaylistScreen

val albumRoute = Route1<String?>("albumRoute")
val artistRoute = Route1<String?>("artistRoute")
val builtInPlaylistRoute = Route1<BuiltInPlaylist>("builtInPlaylistRoute")
val listeningStatsRoute = Route0("listeningStatsRoute")
val localPlaylistRoute = Route1<Long?>("localPlaylistRoute")
val playlistRoute = Route1<String?>("playlistRoute")
val searchResultRoute = Route1<String>("searchResultRoute")
val searchRoute = Route1<String>("searchRoute")
val settingsRoute = Route0("settingsRoute")

@SuppressLint("ComposableNaming")
@Suppress("NOTHING_TO_INLINE")
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
inline fun RouteHandlerScope.globalRoutes() {
    if (route == albumRoute) {
        val browseId = parameters.getOrNull(0) as? String
        if (browseId != null) {
            AlbumScreen(browseId = browseId)
        } else {
            LaunchedEffect(route) { pop() }
        }
    }

    if (route == artistRoute) {
        val browseId = parameters.getOrNull(0) as? String
        if (browseId != null) {
            ArtistScreen(browseId = browseId)
        } else {
            LaunchedEffect(route) { pop() }
        }
    }

    if (route == playlistRoute) {
        val browseId = parameters.getOrNull(0) as? String
        if (browseId != null) {
            PlaylistScreen(browseId = browseId)
        } else {
            LaunchedEffect(route) { pop() }
        }
    }
}
