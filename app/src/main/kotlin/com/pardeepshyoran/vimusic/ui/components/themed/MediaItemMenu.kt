package com.pardeepshyoran.vimusic.ui.components.themed

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.enums.PlaylistSortBy
import com.pardeepshyoran.vimusic.enums.SortOrder
import com.pardeepshyoran.vimusic.models.Format
import com.pardeepshyoran.vimusic.models.Info
import com.pardeepshyoran.vimusic.models.Playlist
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.models.SongPlaylistMap
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.service.OfflineDownloadService
import com.pardeepshyoran.vimusic.service.OfflineDownloadStore
import com.pardeepshyoran.vimusic.SongListenStats
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.transaction
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.screens.albumRoute
import com.pardeepshyoran.vimusic.ui.screens.artistRoute
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.favoritesIcon
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.utils.ListeningStatsMath
import com.pardeepshyoran.vimusic.utils.addNext
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.downloadAudioQualityKey
import com.pardeepshyoran.vimusic.utils.enqueue
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.formatAsDuration
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.thumbnail
import com.pardeepshyoran.vimusic.utils.toast
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class MediaItemMenuPage {
    Main,
    Playlists,
    SongInfo,
    DownloadQuality
}

@OptIn(UnstableApi::class)
@ExperimentalAnimationApi
@Composable
fun InHistoryMediaItemMenu(
    onDismiss: () -> Unit,
    song: Song,
    modifier: Modifier = Modifier
) {
    val binder = LocalPlayerServiceBinder.current

    var isHiding by remember {
        mutableStateOf(false)
    }

    if (isHiding) {
        ConfirmationDialog(
            text = "Do you really want to hide this song? Its playback time and cache will be wiped.\nThis action is irreversible.",
            onDismiss = { isHiding = false },
            onConfirm = {
                onDismiss()
                query {
                    // Not sure we can to this here
                    binder?.cache?.removeResource(song.id)
                    Database.incrementTotalPlayTimeMs(song.id, -song.totalPlayTimeMs)
                }
            }
        )
    }

    NonQueuedMediaItemMenu(
        mediaItem = song.asMediaItem,
        onDismiss = onDismiss,
        onHideFromDatabase = { isHiding = true },
        modifier = modifier
    )
}

@ExperimentalAnimationApi
@Composable
fun InPlaylistMediaItemMenu(
    onDismiss: () -> Unit,
    playlistId: Long,
    positionInPlaylist: Int,
    song: Song,
    modifier: Modifier = Modifier
) {
    NonQueuedMediaItemMenu(
        mediaItem = song.asMediaItem,
        onDismiss = onDismiss,
        onRemoveFromPlaylist = {
            transaction {
                Database.move(playlistId, positionInPlaylist, Int.MAX_VALUE)
                Database.delete(SongPlaylistMap(song.id, playlistId, Int.MAX_VALUE))
            }
        },
        modifier = modifier
    )
}

@ExperimentalAnimationApi
@Composable
fun NonQueuedMediaItemMenu(
    onDismiss: () -> Unit,
    mediaItem: MediaItem,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onHideFromDatabase: (() -> Unit)? = null,
    onRemoveFromQuickPicks: (() -> Unit)? = null,
) {
    val binder = LocalPlayerServiceBinder.current

    BaseMediaItemMenu(
        mediaItem = mediaItem,
        onDismiss = onDismiss,
        onStartRadio = {
            binder?.stopRadio()
            binder?.player?.forcePlay(mediaItem)
            binder?.setupRadio(
                NavigationEndpoint.Endpoint.Watch(
                    videoId = mediaItem.mediaId,
                    playlistId = mediaItem.mediaMetadata.extras?.getString("playlistId")
                )
            )
        },
        onPlayNext = { binder?.player?.addNext(mediaItem) },
        onEnqueue = { binder?.player?.enqueue(mediaItem) },
        onRemoveFromPlaylist = onRemoveFromPlaylist,
        onHideFromDatabase = onHideFromDatabase,
        onRemoveFromQuickPicks = onRemoveFromQuickPicks,
        modifier = modifier
    )
}

@ExperimentalAnimationApi
@Composable
fun QueuedMediaItemMenu(
    onDismiss: () -> Unit,
    mediaItem: MediaItem,
    indexInQueue: Int?,
    modifier: Modifier = Modifier
) {
    val binder = LocalPlayerServiceBinder.current

    BaseMediaItemMenu(
        mediaItem = mediaItem,
        onDismiss = onDismiss,
        onRemoveFromQueue = if (indexInQueue != null) ({
            val player = binder?.player
            if (player != null) {
                val count = player.mediaItemCount
                val targetIndex = when {
                    indexInQueue in 0 until count &&
                        player.getMediaItemAt(indexInQueue).mediaId == mediaItem.mediaId -> indexInQueue
                    else -> (0 until count).firstOrNull { index ->
                        player.getMediaItemAt(index).mediaId == mediaItem.mediaId
                    }
                }
                if (targetIndex != null) {
                    player.removeMediaItem(targetIndex)
                }
            }
        }) else null,
        modifier = modifier
    )
}

@ExperimentalAnimationApi
@Composable
fun BaseMediaItemMenu(
    onDismiss: () -> Unit,
    mediaItem: MediaItem,
    modifier: Modifier = Modifier,
    onGoToEqualizer: (() -> Unit)? = null,
    onShowSleepTimer: (() -> Unit)? = null,
    onStartRadio: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onEnqueue: (() -> Unit)? = null,
    onRemoveFromQueue: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onHideFromDatabase: (() -> Unit)? = null,
    onRemoveFromQuickPicks: (() -> Unit)? = null,
    onShowLyrics: (() -> Unit)? = null,
    onShowPlaybackSettings: (() -> Unit)? = null,
    onEnterPipMode: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    MediaItemMenu(
        mediaItem = mediaItem,
        onDismiss = onDismiss,
        onGoToEqualizer = onGoToEqualizer,
        onShowSleepTimer = onShowSleepTimer,
        onStartRadio = onStartRadio,
        onPlayNext = onPlayNext,
        onEnqueue = onEnqueue,
        onAddToPlaylist = { playlist, position ->
            transaction {
                Database.insert(mediaItem)
                Database.insert(
                    SongPlaylistMap(
                        songId = mediaItem.mediaId,
                        playlistId = Database.insert(playlist).takeIf { it != -1L } ?: playlist.id,
                        position = position
                    )
                )
            }
        },
        onHideFromDatabase = onHideFromDatabase,
        onRemoveFromPlaylist = onRemoveFromPlaylist,
        onRemoveFromQueue = onRemoveFromQueue,
        onGoToAlbum = albumRoute::global,
        onGoToArtist = artistRoute::global,
        onRemoveFromQuickPicks = onRemoveFromQuickPicks,
        onShowLyrics = onShowLyrics,
        onShowPlaybackSettings = onShowPlaybackSettings,
        onEnterPipMode = onEnterPipMode,
        onShare = {
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "https://music.youtube.com/watch?v=${mediaItem.mediaId}"
                )
            }

            try {
                context.startActivity(Intent.createChooser(sendIntent, null))
            } catch (_: ActivityNotFoundException) {
                context.toast("Couldn't find an application to share")
            }
        },
        modifier = modifier
    )
}

@OptIn(UnstableApi::class)
@ExperimentalAnimationApi
@Composable
fun MediaItemMenu(
    onDismiss: () -> Unit,
    mediaItem: MediaItem,
    modifier: Modifier = Modifier,
    onGoToEqualizer: (() -> Unit)? = null,
    onShowSleepTimer: (() -> Unit)? = null,
    onStartRadio: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onEnqueue: (() -> Unit)? = null,
    onHideFromDatabase: (() -> Unit)? = null,
    onRemoveFromQueue: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onAddToPlaylist: ((Playlist, Int) -> Unit)? = null,
    onGoToAlbum: ((String) -> Unit)? = null,
    onGoToArtist: ((String) -> Unit)? = null,
    onRemoveFromQuickPicks: (() -> Unit)? = null,
    onShowLyrics: (() -> Unit)? = null,
    onShowPlaybackSettings: (() -> Unit)? = null,
    onEnterPipMode: (() -> Unit)? = null,
    onShare: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val binder = LocalPlayerServiceBinder.current

    var currentPage by remember {
        mutableStateOf(MediaItemMenuPage.Main)
    }

    var height by remember {
        mutableStateOf(0.dp)
    }

    var albumInfo by remember(mediaItem.mediaId) {
        mutableStateOf(
            mediaItem.mediaMetadata.extras?.getString("albumId")
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { albumId -> Info(albumId, null) }
        )
    }

    var artistsInfo by remember(mediaItem.mediaId) {
        mutableStateOf(
            mediaItem.mediaMetadata.extras?.getStringArrayList("artistNames")?.let { artistNames ->
                mediaItem.mediaMetadata.extras?.getStringArrayList("artistIds")?.let { artistIds ->
                    artistNames.zip(artistIds)
                        .filter { (_, authorId) -> authorId.isNotBlank() && authorId != "null" }
                        .map { (authorName, authorId) -> Info(authorId, authorName) }
                        .takeIf { it.isNotEmpty() }
                }
            }
        )
    }

    var likedAt by remember(mediaItem.mediaId) {
        mutableStateOf<Long?>(null)
    }

    var songRecord by remember(mediaItem.mediaId) {
        mutableStateOf<Song?>(null)
    }

    var songFormat by remember(mediaItem.mediaId) {
        mutableStateOf<Format?>(null)
    }

    var cachedBytes by remember(mediaItem.mediaId) {
        mutableLongStateOf(0L)
    }

    var listenStats by remember(mediaItem.mediaId) {
        mutableStateOf(SongListenStats())
    }

    var albumYear by remember(mediaItem.mediaId) {
        mutableStateOf<String?>(null)
    }

    var remoteMetadata by remember(mediaItem.mediaId) {
        mutableStateOf(NewPipeExtractorClient.getCachedSongMetadata(mediaItem.mediaId))
    }

    val downloads by OfflineDownloadStore.downloads.collectAsState()
    val normalizedId = extractYouTubeVideoId(mediaItem.mediaId) ?: mediaItem.mediaId
    val downloadSnapshot = downloads[normalizedId] ?: downloads[mediaItem.mediaId]

    var defaultDownloadQuality by rememberPreference(downloadAudioQualityKey, AudioQuality.High)
    var defaultDownloadCodec by rememberPreference(preferredAudioCodecKey, AudioCodec.Auto)

    LaunchedEffect(mediaItem.mediaId) {
        withContext(Dispatchers.IO) {
            if (albumInfo == null) {
                albumInfo = Database.songAlbumInfo(mediaItem.mediaId)
                    ?.takeIf { it.id.isNotBlank() && it.id != "null" }
            }
            if (artistsInfo.isNullOrEmpty()) {
                artistsInfo = Database.songArtistInfo(mediaItem.mediaId)
                    .filter { it.id.isNotBlank() && it.id != "null" }
            }

            Database.likedAt(mediaItem.mediaId).collect { likedAt = it }
        }
    }

    LaunchedEffect(mediaItem.mediaId) {
        withContext(Dispatchers.IO) {
            Database.format(mediaItem.mediaId).collect { songFormat = it }
        }
    }

    LaunchedEffect(mediaItem.mediaId, currentPage) {
        if (currentPage == MediaItemMenuPage.SongInfo) {
            withContext(Dispatchers.IO) {
                cachedBytes = binder?.cache?.getCachedBytes(mediaItem.mediaId, 0, -1) ?: 0L
                val albumId = albumInfo?.id ?: Database.songAlbumInfo(mediaItem.mediaId)?.id
                if (!albumId.isNullOrBlank() && albumId != "null") {
                    Database.album(albumId).let { flow ->
                        launch {
                            flow.collect { album -> albumYear = album?.year?.takeIf { it.isNotBlank() } }
                        }
                    }
                }
                if (remoteMetadata == null) {
                    launch {
                        remoteMetadata = NewPipeExtractorClient.fetchSongMetadata(context, mediaItem.mediaId)
                    }
                }
                launch {
                    Database.songListenStats(mediaItem.mediaId).collect { listenStats = it }
                }
                Database.song(mediaItem.mediaId).collect { songRecord = it }
            }
        }
    }

    val songInfoSummary = remember(songFormat, context) {
        buildSongFormatSummary(songFormat, context)
    }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = {
            val animationSpec = tween<IntOffset>(400)
            val slideDirection = if (targetState == MediaItemMenuPage.Main) {
                AnimatedContentTransitionScope.SlideDirection.Right
            } else {
                AnimatedContentTransitionScope.SlideDirection.Left
            }

            slideIntoContainer(slideDirection, animationSpec) togetherWith
                    slideOutOfContainer(slideDirection, animationSpec)
        }
    ) { page ->
        when (page) {
            MediaItemMenuPage.Playlists -> {
                val playlistPreviews by remember {
                    Database.playlistPreviews(PlaylistSortBy.DateAdded, SortOrder.Descending)
                }.collectAsState(initial = emptyList(), context = Dispatchers.IO)

                var isCreatingNewPlaylist by rememberSaveable {
                    mutableStateOf(false)
                }

                if (isCreatingNewPlaylist && onAddToPlaylist != null) {
                    TextFieldDialog(
                        hintText = "Enter the playlist name",
                        onDismiss = { isCreatingNewPlaylist = false },
                        onDone = { text ->
                            onDismiss()
                            onAddToPlaylist(Playlist(name = text), 0)
                        }
                    )
                }

                BackHandler {
                    currentPage = MediaItemMenuPage.Main
                }

                Menu(
                    modifier = modifier
                        .let { if (height > 0.dp) it.requiredHeight(height) else it }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = { currentPage = MediaItemMenuPage.Main },
                            icon = R.drawable.chevron_back,
                            color = colorPalette.textSecondary,
                            contentDescription = "Back",
                            modifier = Modifier
                                .padding(all = 4.dp)
                                .size(20.dp)
                        )

                        if (onAddToPlaylist != null) {
                            SecondaryTextButton(
                                text = "New playlist",
                                onClick = { isCreatingNewPlaylist = true },
                                alternative = true
                            )
                        }
                    }

                    onAddToPlaylist?.let { onAddToPlaylist ->
                        playlistPreviews.forEach { playlistPreview ->
                            MenuEntry(
                                icon = R.drawable.playlist,
                                text = playlistPreview.playlist.name,
                                secondaryText = "${playlistPreview.songCount} songs",
                                onClick = {
                                    onDismiss()
                                    onAddToPlaylist(playlistPreview.playlist, playlistPreview.songCount)
                                }
                            )
                        }
                    }
                }
            }

            MediaItemMenuPage.SongInfo -> {
                BackHandler {
                    currentPage = MediaItemMenuPage.Main
                }

                val titleText = mediaItem.mediaMetadata.title?.toString().orEmpty()
                    .ifBlank { songRecord?.title.orEmpty() }
                val artistText = mediaItem.mediaMetadata.artist?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: songRecord?.artistsText
                    ?: artistsInfo?.mapNotNull { it.name }?.joinToString(", ")
                val albumTitle = mediaItem.mediaMetadata.albumTitle?.toString()
                    ?.takeIf { it.isNotBlank() }
                val durationText = mediaItem.mediaMetadata.extras?.getString("durationText")
                    ?.takeIf { it.isNotBlank() }
                    ?: songRecord?.durationText?.takeIf { it.isNotBlank() }
                val shareUrl = "https://music.youtube.com/watch?v=${mediaItem.mediaId}"

                val codecLabel = formatCodecLabel(songFormat?.mimeType)
                val storageStatus = when {
                    downloadSnapshot?.isCompleted == true -> {
                        val size = downloadSnapshot.contentLength.takeIf { it > 0L }
                            ?: downloadSnapshot.bytesDownloaded.takeIf { it > 0L }
                        if (size != null) {
                            "Saved offline (${Formatter.formatShortFileSize(context, size)})"
                        } else {
                            "Saved offline"
                        }
                    }
                    downloadSnapshot?.isDownloading == true -> {
                        val pct = downloadSnapshot.percentDownloaded.takeIf { it >= 0f }?.roundToInt()
                        if (pct != null) "Downloading ($pct%)" else "Downloading..."
                    }
                    downloadSnapshot?.isQueued == true -> "Queued (waiting for network)"
                    cachedBytes > 0L -> {
                        val sizeStr = Formatter.formatShortFileSize(context, cachedBytes)
                        val pct = songFormat?.contentLength?.takeIf { it > 0L }?.let { total ->
                            ((cachedBytes.toFloat() / total) * 100f).roundToInt().coerceIn(0, 100)
                        }
                        if (pct != null) "Cached ($sizeStr • $pct%)" else "Cached ($sizeStr)"
                    }
                    else -> "Not cached"
                }

                val dateFormatter = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
                val likedDateText = likedAt?.let { timestamp ->
                    runCatching { dateFormatter.format(Date(timestamp)) }.getOrNull()
                } ?: "No"
                val releaseDateText = remoteMetadata?.uploadDateEpochMs?.let { epochMs ->
                    runCatching { dateFormatter.format(Date(epochMs)) }.getOrNull()
                } ?: remoteMetadata?.textualUploadDate ?: albumYear
                val firstPlayedText = listenStats.firstPlayedAt?.let { timestamp ->
                    runCatching { dateFormatter.format(Date(timestamp)) }.getOrNull()
                }
                val lastPlayedText = listenStats.lastPlayedAt?.let { timestamp ->
                    runCatching { dateFormatter.format(Date(timestamp)) }.getOrNull()
                }
                val viewsText = remoteMetadata?.viewCount?.let(::formatCompactCount)
                val likesText = remoteMetadata?.likeCount?.let(::formatCompactCount)

                Menu(
                    modifier = modifier
                        .let { if (height > 0.dp) it.requiredHeight(height) else it }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { currentPage = MediaItemMenuPage.Main },
                                icon = R.drawable.chevron_back,
                                color = colorPalette.textSecondary,
                                contentDescription = "Back",
                                modifier = Modifier
                                    .padding(all = 4.dp)
                                    .size(20.dp)
                            )

                            BasicText(
                                text = "Song info",
                                style = typography.s.semiBold
                            )
                        }

                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("song_url", shareUrl))
                                    )
                                    context.toast("Song link copied")
                                }
                            },
                            icon = R.drawable.copy,
                            color = colorPalette.text,
                            contentDescription = "Copy song link",
                            modifier = Modifier
                                .padding(all = 4.dp)
                                .size(20.dp)
                        )
                    }

                    Spacer(
                        modifier = Modifier
                            .alpha(0.5f)
                            .align(Alignment.CenterHorizontally)
                            .background(colorPalette.textDisabled)
                            .height(1.dp)
                            .fillMaxWidth(1f)
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        BasicText(
                            text = "DETAILS",
                            style = typography.xxs.semiBold.color(colorPalette.accent)
                        )
                        if (titleText.isNotBlank()) {
                            SongInfoRow(label = "Title", value = titleText)
                        }
                        artistText?.takeIf { it.isNotBlank() }?.let {
                            SongInfoRow(label = "Artist", value = it)
                        }
                        albumTitle?.let {
                            SongInfoRow(label = "Album", value = it)
                        }
                        releaseDateText?.let {
                            SongInfoRow(label = "Release date", value = it)
                        }
                        durationText?.let {
                            SongInfoRow(label = "Duration", value = it)
                        }
                        viewsText?.let {
                            SongInfoRow(label = "Views", value = it)
                        }
                        likesText?.let {
                            SongInfoRow(label = "Likes", value = it)
                        }
                        remoteMetadata?.uploaderName?.let {
                            SongInfoRow(label = "Channel", value = it)
                        }
                        remoteMetadata?.category?.let {
                            SongInfoRow(label = "Category", value = it)
                        }
                        if (remoteMetadata?.isLive == true) {
                            SongInfoRow(label = "Type", value = "Live stream")
                        }
                        SongInfoRow(
                            label = "Video ID",
                            value = mediaItem.mediaId,
                            onClick = {
                                coroutineScope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("video_id", mediaItem.mediaId))
                                    )
                                    context.toast("Video ID copied")
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = "YOUR STATS",
                            style = typography.xxs.semiBold.color(colorPalette.accent)
                        )
                        SongInfoRow(
                            label = "Total listens",
                            value = listenStats.listenCount.toString()
                        )
                        songRecord?.takeIf { it.totalPlayTimeMs > 0L }?.let { song ->
                            SongInfoRow(
                                label = "Play time",
                                value = ListeningStatsMath.formatDuration(song.totalPlayTimeMs)
                            )
                        }
                        firstPlayedText?.let {
                            SongInfoRow(label = "First played", value = it)
                        }
                        lastPlayedText?.let {
                            SongInfoRow(label = "Last played", value = it)
                        }
                        SongInfoRow(label = "Liked", value = likedDateText)

                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(
                            text = "AUDIO & STORAGE",
                            style = typography.xxs.semiBold.color(colorPalette.accent)
                        )
                        codecLabel?.let {
                            SongInfoRow(label = "Codec", value = it)
                        }
                        songFormat?.itag?.let {
                            SongInfoRow(label = "Itag", value = it.toString())
                        }
                        songFormat?.bitrate?.takeIf { it > 0L }?.let {
                            SongInfoRow(label = "Bitrate", value = "${it / 1000} kbps")
                        }
                        songFormat?.contentLength?.takeIf { it > 0L }?.let {
                            SongInfoRow(label = "File size", value = Formatter.formatShortFileSize(context, it))
                        }
                        songFormat?.loudnessDb?.let {
                            SongInfoRow(label = "Loudness", value = String.format(Locale.US, "%.2f dB", it))
                        }
                        SongInfoRow(label = "Storage", value = storageStatus)
                    }
                }
            }

            MediaItemMenuPage.DownloadQuality -> {
                BackHandler {
                    currentPage = MediaItemMenuPage.Main
                }

                var selectedQuality by remember(defaultDownloadQuality) {
                    mutableStateOf(
                        if (defaultDownloadQuality == AudioQuality.Auto) AudioQuality.High else defaultDownloadQuality
                    )
                }
                var selectedCodec by remember(defaultDownloadCodec) {
                    mutableStateOf(defaultDownloadCodec)
                }
                var rememberAsDefault by remember { mutableStateOf(false) }

                Menu(
                    modifier = modifier
                        .let { if (height > 0.dp) it.requiredHeight(height) else it }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { currentPage = MediaItemMenuPage.Main },
                                icon = R.drawable.chevron_back,
                                color = colorPalette.textSecondary,
                                contentDescription = "Back",
                                modifier = Modifier
                                    .padding(all = 4.dp)
                                    .size(20.dp)
                            )

                            BasicText(
                                text = "Download quality",
                                style = typography.s.semiBold
                            )
                        }

                        SecondaryTextButton(
                            text = "Download",
                            onClick = {
                                if (rememberAsDefault) {
                                    defaultDownloadQuality = selectedQuality
                                    defaultDownloadCodec = selectedCodec
                                }
                                onDismiss()
                                OfflineDownloadService.downloadSong(
                                    context = context,
                                    mediaItem = mediaItem,
                                    quality = selectedQuality,
                                    codec = selectedCodec,
                                )
                            }
                        )
                    }

                    Spacer(
                        modifier = Modifier
                            .alpha(0.5f)
                            .align(Alignment.CenterHorizontally)
                            .background(colorPalette.textDisabled)
                            .height(1.dp)
                            .fillMaxWidth(1f)
                    )

                    DownloadQualitySelectorBody(
                        selectedQuality = selectedQuality,
                        onQualitySelected = { selectedQuality = it },
                        selectedCodec = selectedCodec,
                        onCodecSelected = { selectedCodec = it },
                        rememberAsDefault = rememberAsDefault,
                        onRememberAsDefaultChanged = { rememberAsDefault = it },
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                    )
                }
            }

            MediaItemMenuPage.Main -> {
            Menu(
                modifier = modifier
                    .onPlaced { height = with(density) { it.size.height.toDp() } }
            ) {
                val thumbnailSizeDp = Dimensions.thumbnails.song
                val thumbnailSizePx = thumbnailSizeDp.px

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(end = 12.dp)
                ) {
                    SongItem(
                        thumbnailUrl = mediaItem.mediaMetadata.artworkUri.thumbnail(thumbnailSizePx)
                            ?.toString(),
                        title = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                        authors = mediaItem.mediaMetadata.artist?.toString().orEmpty(),
                        duration = null,
                        thumbnailSizeDp = thumbnailSizeDp,
                        modifier = Modifier
                            .weight(1f)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            icon = if (likedAt == null) R.drawable.heart_outline else R.drawable.heart,
                            color = if (likedAt == null) colorPalette.text else colorPalette.favoritesIcon,
                            onClick = {
                                query {
                                    if (Database.like(
                                            mediaItem.mediaId,
                                            if (likedAt == null) System.currentTimeMillis() else null
                                        ) == 0
                                    ) {
                                        Database.insert(mediaItem, Song::toggleLike)
                                    }
                                }
                            },
                            contentDescription = if (likedAt == null) "Like" else "Unlike",
                            modifier = Modifier
                                .padding(all = 4.dp)
                                .size(20.dp)
                        )

                        IconButton(
                            icon = R.drawable.share_social,
                            color = colorPalette.text,
                            onClick = onShare,
                            contentDescription = "Share",
                            modifier = Modifier
                                .padding(all = 4.dp)
                                .size(20.dp)
                        )
                    }
                }

                Spacer(
                    modifier = Modifier
                        .height(8.dp)
                )

                Spacer(
                    modifier = Modifier
                        .alpha(0.5f)
                        .align(Alignment.CenterHorizontally)
                        .background(colorPalette.textDisabled)
                        .height(1.dp)
                        .fillMaxWidth(1f)
                )

                Spacer(
                    modifier = Modifier
                        .height(8.dp)
                )

                onStartRadio?.let { onStartRadio ->
                    MenuEntry(
                        icon = R.drawable.radio,
                        text = "Start radio",
                        onClick = {
                            onDismiss()
                            onStartRadio()
                        }
                    )
                }

                onPlayNext?.let { onPlayNext ->
                    MenuEntry(
                        icon = R.drawable.queue_play_next,
                        text = "Play next",
                        onClick = {
                            onDismiss()
                            onPlayNext()
                        }
                    )
                }

                onEnqueue?.let { onEnqueue ->
                    MenuEntry(
                        icon = R.drawable.enqueue,
                        text = "Enqueue",
                        onClick = {
                            onDismiss()
                            onEnqueue()
                        }
                    )
                }

                onGoToEqualizer?.let { onGoToEqualizer ->
                    MenuEntry(
                        icon = R.drawable.equalizer,
                        text = "Equalizer",
                        onClick = {
                            onDismiss()
                            onGoToEqualizer()
                        }
                    )
                }

                onShowLyrics?.let { onShowLyrics ->
                    MenuEntry(
                        icon = R.drawable.lyrics,
                        text = "Lyrics",
                        onClick = {
                            onDismiss()
                            onShowLyrics()
                        }
                    )
                }

                onShowPlaybackSettings?.let { onShowPlaybackSettings ->
                    MenuEntry(
                        icon = R.drawable.speed,
                        text = "Speed, pitch & boost",
                        onClick = {
                            onDismiss()
                            onShowPlaybackSettings()
                        }
                    )
                }

                onEnterPipMode?.let { onEnterPipMode ->
                    MenuEntry(
                        icon = R.drawable.pip,
                        text = "Picture-in-picture",
                        onClick = {
                            onDismiss()
                            onEnterPipMode()
                        }
                    )
                }

                onShowSleepTimer?.let { onShowSleepTimer ->
                    val binder = LocalPlayerServiceBinder.current
                    val (_, typography) = LocalAppearance.current

                    val sleepTimerMillisLeft by (binder?.sleepTimerMillisLeft
                        ?: flowOf(null))
                        .collectAsState(initial = null)
                    val sleepAfterCurrentTrack by (binder?.sleepAfterCurrentTrack
                        ?: flowOf(false))
                        .collectAsState(initial = false)

                    val trailingLabel = when {
                        sleepAfterCurrentTrack -> "End of track"
                        sleepTimerMillisLeft != null -> "${formatAsDuration(sleepTimerMillisLeft ?: 0L)} left"
                        else -> null
                    }

                    val isSleepTimerActive = sleepAfterCurrentTrack || sleepTimerMillisLeft != null

                    MenuEntry(
                        icon = if (isSleepTimerActive) R.drawable.alarm_on else R.drawable.alarm,
                        text = "Sleep timer",
                        onClick = {
                            onDismiss()
                            onShowSleepTimer()
                        },
                        trailingContent = trailingLabel?.let { label ->
                            {
                                BasicText(
                                    text = label,
                                    style = typography.xxs.medium,
                                    modifier = Modifier
                                        .glassSurface(
                                            shape = RoundedCornerShape(16.dp),
                                            elevation = GlassElevation.Subtle,
                                            solidColor = colorPalette.background0
                                        )
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .animateContentSize()
                                )
                            }
                        }
                    )
                }

                run {
                    val isRemovableOrActive = downloadSnapshot?.isCompleted == true ||
                        downloadSnapshot?.isDownloading == true ||
                        downloadSnapshot?.isQueued == true

                    val (downloadLabel, secondaryLabel) = when {
                        downloadSnapshot == null -> {
                            val qualityName = defaultDownloadQuality.displayName.substringBefore(" ")
                            "Download" to "Quality: $qualityName"
                        }
                        downloadSnapshot.isCompleted -> "Remove download" to "Saved offline"
                        downloadSnapshot.isDownloading -> {
                            val pct = downloadSnapshot.percentDownloaded.takeIf { it >= 0f }?.roundToInt()
                            "Cancel download" to if (pct != null) "Downloading ($pct%)" else "Downloading..."
                        }
                        downloadSnapshot.isQueued -> "Cancel download" to if (OfflineDownloadStore.isWaitingForUnmeteredWifi(context)) {
                            "Waiting for Wi-Fi"
                        } else {
                            "Queued"
                        }
                        downloadSnapshot.isFailed -> "Retry download" to (downloadSnapshot.failureMessage ?: "Download failed")
                        else -> "Download" to null
                    }

                    val downloadIcon = when {
                        downloadSnapshot?.isCompleted == true -> R.drawable.download_off
                        downloadSnapshot?.isDownloading == true || downloadSnapshot?.isQueued == true -> R.drawable.close
                        downloadSnapshot?.isFailed == true -> R.drawable.refresh
                        else -> R.drawable.download
                    }

                    MenuEntry(
                        icon = downloadIcon,
                        text = downloadLabel,
                        secondaryText = secondaryLabel,
                        onClick = {
                            if (isRemovableOrActive) {
                                onDismiss()
                                OfflineDownloadService.removeDownload(context, mediaItem.mediaId)
                            } else {
                                currentPage = MediaItemMenuPage.DownloadQuality
                            }
                        },
                        trailingContent = if (!isRemovableOrActive) {
                            {
                                Image(
                                    painter = painterResource(R.drawable.chevron_forward),
                                    contentDescription = null,
                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                        colorPalette.textSecondary
                                    ),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        }
                    )
                }

                if (onAddToPlaylist != null) {
                    MenuEntry(
                        icon = R.drawable.playlist_add,
                        text = "Add to playlist",
                        onClick = { currentPage = MediaItemMenuPage.Playlists },
                        trailingContent = {
                            Image(
                                painter = painterResource(R.drawable.chevron_forward),
                                contentDescription = null,
                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                    colorPalette.textSecondary
                                ),
                                modifier = Modifier
                                    .size(16.dp)
                            )
                        }
                    )
                }

                onGoToAlbum?.let { onGoToAlbum ->
                    albumInfo?.let { (albumId) ->
                        MenuEntry(
                            icon = R.drawable.disc,
                            text = "Go to album",
                            onClick = {
                                onDismiss()
                                onGoToAlbum(albumId)
                            }
                        )
                    }
                }

                onGoToArtist?.let { onGoToArtist ->
                    artistsInfo?.forEach { (authorId, authorName) ->
                        MenuEntry(
                            icon = R.drawable.person,
                            text = "More from $authorName",
                            onClick = {
                                onDismiss()
                                onGoToArtist(authorId)
                            }
                        )
                    }
                }

                MenuEntry(
                    icon = R.drawable.information,
                    text = "Song info",
                    secondaryText = songInfoSummary,
                    onClick = { currentPage = MediaItemMenuPage.SongInfo },
                    trailingContent = {
                        Image(
                            painter = painterResource(R.drawable.chevron_forward),
                            contentDescription = null,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                colorPalette.textSecondary
                            ),
                            modifier = Modifier
                                .size(16.dp)
                        )
                    }
                )

                onRemoveFromQueue?.let { onRemoveFromQueue ->
                    MenuEntry(
                        icon = R.drawable.playlist_remove,
                        text = "Remove from queue",
                        onClick = {
                            onDismiss()
                            onRemoveFromQueue()
                        }
                    )
                }

                onRemoveFromPlaylist?.let { onRemoveFromPlaylist ->
                    MenuEntry(
                        icon = R.drawable.remove_circle_outline,
                        text = "Remove from playlist",
                        onClick = {
                            onDismiss()
                            onRemoveFromPlaylist()
                        }
                    )
                }

                onHideFromDatabase?.let { onHideFromDatabase ->
                    MenuEntry(
                        icon = R.drawable.visibility_off,
                        text = "Hide",
                        onClick = onHideFromDatabase
                    )
                }

                onRemoveFromQuickPicks?.let {
                    MenuEntry(
                        icon = R.drawable.visibility_off,
                        text = "Hide from \"Quick picks\"",
                        onClick = {
                            onDismiss()
                            onRemoveFromQuickPicks()
                        }
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun SongInfoRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    val (_, typography) = LocalAppearance.current

    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        BasicText(
            text = label,
            style = typography.xs.secondary,
            modifier = Modifier.weight(0.36f)
        )
        BasicText(
            text = value,
            style = typography.xs.medium.copy(textAlign = TextAlign.End),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.64f)
        )
    }
}

private fun formatCodecLabel(mimeType: String?): String? {
    val raw = mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val lower = raw.lowercase(Locale.ROOT)
    return when {
        "opus" in lower -> "OPUS"
        "mp4a" in lower || "aac" in lower || lower.contains("audio/mp4") -> "AAC (M4A)"
        "mpeg" in lower || "mp3" in lower -> "MP3"
        "vorbis" in lower -> "Vorbis"
        "flac" in lower -> "FLAC"
        else -> raw.substringBefore(';').uppercase(Locale.ROOT)
    }
}

private fun formatCompactCount(count: Long): String {
    return when {
        count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
        count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
        else -> count.toString()
    }
}

private fun buildSongFormatSummary(
    format: Format?,
    context: android.content.Context,
): String? {
    if (format == null) return null
    val parts = buildList {
        formatCodecLabel(format.mimeType)?.let(::add)
        format.bitrate?.takeIf { it > 0L }?.let { add("${it / 1000} kbps") }
        format.contentLength?.takeIf { it > 0L }?.let {
            add(Formatter.formatShortFileSize(context, it))
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}
