package com.pardeepshyoran.vimusic.ui.screens.album

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.valentinilk.shimmer.shimmer
import com.pardeepshyoran.compose.persist.PersistMapCleanup
import com.pardeepshyoran.compose.persist.persist
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.requests.albumPage
import com.pardeepshyoran.compose.routing.RouteHandler
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.internal
import com.pardeepshyoran.vimusic.models.Album
import com.pardeepshyoran.vimusic.models.SongAlbumMap
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.queueDispatcher
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.HeaderPlaceholder
import com.pardeepshyoran.vimusic.ui.components.themed.PullToRefreshContainer
import com.pardeepshyoran.vimusic.ui.components.themed.Scaffold
import com.pardeepshyoran.vimusic.ui.components.themed.adaptiveThumbnailContent
import com.pardeepshyoran.vimusic.ui.items.AlbumItem
import com.pardeepshyoran.vimusic.ui.items.AlbumItemPlaceholder
import com.pardeepshyoran.vimusic.ui.screens.albumRoute
import com.pardeepshyoran.vimusic.ui.screens.globalRoutes
import com.pardeepshyoran.vimusic.ui.screens.searchresult.ItemsPage
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun AlbumScreen(browseId: String) {
    val context = LocalContext.current
    val saveableStateHolder = rememberSaveableStateHolder()

    var tabIndex by rememberSaveable {
        mutableStateOf(0)
    }

    var album by persist<Album?>("album/$browseId/album")
    var albumPage by persist<Innertube.PlaylistOrAlbumPage?>("album/$browseId/albumPage")
    var hasError by remember(browseId) { mutableStateOf(false) }
    var retryCount by remember(browseId) { mutableStateOf(0) }
    var forceRefresh by remember(browseId) { mutableStateOf(false) }
    var isRefreshing by remember(browseId) { mutableStateOf(false) }

    PersistMapCleanup(tagPrefix = "album/$browseId/")

    LaunchedEffect(browseId, retryCount) {
        if (browseId.isBlank() || browseId == "null") {
            hasError = true
            isRefreshing = false
            return@LaunchedEffect
        }

        Database
            .album(browseId)
            .combine(snapshotFlow { tabIndex }) { album, tabIndex -> album to tabIndex }
            .collect { (currentAlbum, tabIndex) ->
                album = currentAlbum

                if (forceRefresh || (albumPage == null && (currentAlbum?.timestamp == null || tabIndex == 1))) {
                    val isManualRefresh = isRefreshing
                    forceRefresh = false
                    hasError = false
                    val fetchedPage = withContext(Dispatchers.IO) {
                        Innertube.albumPage(BrowseBody(browseId = browseId))?.getOrNull()
                    }
                    val fetchedSongs = fetchedPage?.songsPage?.items
                    if (fetchedPage != null && !fetchedSongs.isNullOrEmpty()) {
                        albumPage = fetchedPage
                        withContext(queueDispatcher) {
                            Database.internal.withTransaction {
                                Database.clearAlbum(browseId)

                                Database.upsert(
                                    Album(
                                        id = browseId,
                                        title = fetchedPage.title,
                                        thumbnailUrl = fetchedPage.thumbnail?.url,
                                        year = fetchedPage.year,
                                        authorsText = fetchedPage.authors
                                            ?.joinToString("") { it.name ?: "" },
                                        shareUrl = fetchedPage.url,
                                        timestamp = System.currentTimeMillis(),
                                        bookmarkedAt = currentAlbum?.bookmarkedAt ?: album?.bookmarkedAt
                                    ),
                                    fetchedSongs
                                        .map(Innertube.SongItem::asMediaItem)
                                        .onEach(Database::insert)
                                        .mapIndexed { position, mediaItem ->
                                            SongAlbumMap(
                                                songId = mediaItem.mediaId,
                                                albumId = browseId,
                                                position = position
                                            )
                                        }
                                )
                            }
                        }
                    } else if (albumPage != null || currentAlbum?.timestamp != null) {
                        if (isManualRefresh) {
                            context.toast("Couldn't refresh")
                        }
                    } else {
                        hasError = true
                    }
                    isRefreshing = false
                } else {
                    isRefreshing = false
                }
            }
    }

    RouteHandler(listenToGlobalEmitter = true) {
        globalRoutes()

        host {
            val headerContent: @Composable (textButton: (@Composable () -> Unit)?) -> Unit =
                { textButton ->
                    if (album?.timestamp == null && !hasError) {
                        HeaderPlaceholder(
                            modifier = Modifier
                                .shimmer()
                        )
                    } else {
                        val (colorPalette) = LocalAppearance.current
                        val context = LocalContext.current

                        Header(title = album?.title ?: "Album") {
                            textButton?.invoke()

                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                            )

                            HeaderIconButton(
                                icon = if (album?.bookmarkedAt == null) {
                                    R.drawable.bookmark_outline
                                } else {
                                    R.drawable.bookmark
                                },
                                color = colorPalette.accent,
                                enabled = album != null,
                                contentDescription = if (album?.bookmarkedAt == null) "Bookmark album" else "Remove bookmark",
                                onClick = {
                                    val bookmarkedAt =
                                        if (album?.bookmarkedAt == null) System.currentTimeMillis() else null

                                    query {
                                        album
                                            ?.copy(bookmarkedAt = bookmarkedAt)
                                            ?.let(Database::update)
                                    }
                                }
                            )

                            HeaderIconButton(
                                icon = R.drawable.share_social,
                                color = colorPalette.text,
                                contentDescription = "Share album",
                                onClick = {
                                    (album?.shareUrl ?: "https://music.youtube.com/browse/$browseId").let { url ->
                                        val sendIntent = Intent().apply {
                                            action = Intent.ACTION_SEND
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, url)
                                        }

                                        try {
                                            context.startActivity(
                                                Intent.createChooser(
                                                    sendIntent,
                                                    null
                                                )
                                            )
                                        } catch (_: ActivityNotFoundException) {
                                            context.toast("Couldn't find an application to share")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

            val thumbnailContent =
                adaptiveThumbnailContent(album?.timestamp == null && !hasError, album?.thumbnailUrl)

            Scaffold(
                topIconButtonId = R.drawable.chevron_back,
                topIconContentDescription = "Back",
                onTopIconButtonClick = pop,
                tabIndex = tabIndex,
                onTabChanged = { tabIndex = it },
                activeIconFor = { index ->
                    when (index) {
                        0 -> R.drawable.musical_notes
                        1 -> R.drawable.album_versions
                        else -> R.drawable.musical_notes
                    }
                },
                tabColumnContent = { Item ->
                    Item(0, "Songs", R.drawable.musical_notes)
                    Item(1, "Other versions", R.drawable.album_versions)
                }
            ) { currentTabIndex ->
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
                saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
                    when (currentTabIndex) {
                        0 -> AlbumSongs(
                            browseId = browseId,
                            headerContent = headerContent,
                            thumbnailContent = thumbnailContent,
                            hasError = hasError,
                            onRetry = {
                                hasError = false
                                forceRefresh = true
                                retryCount++
                            }
                        )

                        1 -> {
                            val thumbnailSizeDp = 108.dp
                            val thumbnailSizePx = thumbnailSizeDp.px

                            ItemsPage(
                                tag = "album/$browseId/alternatives",
                                headerContent = headerContent,
                                initialPlaceholderCount = 1,
                                continuationPlaceholderCount = 1,
                                emptyItemsText = "This album doesn't have any alternative version",
                                itemsPageProvider = albumPage?.let { page ->
                                    ({
                                        Result.success(
                                            Innertube.ItemsPage(
                                                items = page.otherVersions,
                                                continuation = null
                                            )
                                        )
                                    })
                                },
                                hasParentError = hasError,
                                onRetryParent = {
                                    hasError = false
                                    forceRefresh = true
                                    retryCount++
                                },
                                itemContent = { album ->
                                    AlbumItem(
                                        album = album,
                                        thumbnailSizePx = thumbnailSizePx,
                                        thumbnailSizeDp = thumbnailSizeDp,
                                        modifier = Modifier
                                            .clickable { albumRoute(album.key) }
                                    )
                                },
                                itemPlaceholderContent = {
                                    AlbumItemPlaceholder(thumbnailSizeDp = thumbnailSizeDp)
                                }
                            )
                        }
                    }
                }
                }
            }
        }
    }
}
