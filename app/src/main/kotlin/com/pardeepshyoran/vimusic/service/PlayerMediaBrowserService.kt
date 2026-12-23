package com.pardeepshyoran.vimusic.service

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.models.Album
import com.pardeepshyoran.vimusic.models.PlaylistPreview
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.xmlpull.v1.XmlPullParser
import java.security.MessageDigest

internal fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString(separator = "") { "%02x".format(it) }
}

internal fun parseAllowedMediaBrowserCallers(
    parser: XmlPullParser,
    includeDebugCallers: Boolean = false
): Map<String, Set<String>> {
    val allowed = mutableMapOf<String, MutableSet<String>>()
    var eventType = parser.eventType
    while (eventType != XmlPullParser.END_DOCUMENT) {
        if (eventType == XmlPullParser.START_TAG && parser.name == "signing_certificate") {
            val releaseAttr = parser.getAttributeValue(null, "release")?.trim()
            val isReleaseEntry = releaseAttr == null || releaseAttr.equals("true", ignoreCase = true)
            if (isReleaseEntry || includeDebugCallers) {
                val pkg = parser.getAttributeValue(null, "package")?.trim().orEmpty()
                val sha256 = parser.getAttributeValue(null, "sha256")
                    ?.replace(":", "")
                    ?.trim()
                    ?.lowercase()
                    .orEmpty()
                if (pkg.isNotEmpty() && sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' }) {
                    allowed.getOrPut(pkg) { mutableSetOf() }.add(sha256)
                }
            }
        }
        eventType = parser.next()
    }
    return allowed.mapValues { (_, digests) -> digests.toSet() }
}

internal fun isCallerAllowedByDigest(
    packageName: String,
    packagesForUid: Array<out String>?,
    signingCertDigests: Collection<String>,
    allowedCallers: Map<String, Set<String>>
): Boolean {
    val expectedDigests = allowedCallers[packageName] ?: return false
    if (packagesForUid == null || packageName !in packagesForUid) return false
    return signingCertDigests.any { it.lowercase() in expectedDigests }
}

@OptIn(UnstableApi::class)
class PlayerMediaBrowserService : MediaLibraryService(), ServiceConnection {
    private val serviceJob = SupervisorJob()
    private val coroutineScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private var lastSongs = emptyList<Song>()

    private var bound = false
    private var playerBinder: PlayerService.Binder? = null
    @Volatile
    private var binderDeferred = CompletableDeferred<PlayerService.Binder>()

    private lateinit var placeholderPlayer: PlaceholderPlayer
    private var mediaLibrarySession: MediaLibrarySession? = null
    private var allowedCallers: Map<String, Set<String>> = emptyMap()

    override fun onCreate() {
        super.onCreate()

        allowedCallers = runCatching {
            val parser = resources.getXml(R.xml.allowed_media_browser_callers)
            try {
                parseAllowedMediaBrowserCallers(parser, includeDebugCallers = BuildConfig.DEBUG)
            } finally {
                parser.close()
            }
        }.getOrDefault(emptyMap())

        placeholderPlayer = PlaceholderPlayer()
        mediaLibrarySession = MediaLibrarySession.Builder(
            this,
            placeholderPlayer,
            AutoSessionCallback()
        ).build()

        bindService(intent<PlayerService>(), this, Context.BIND_AUTO_CREATE)
    }

    override fun onDestroy() {
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        if (::placeholderPlayer.isInitialized) {
            placeholderPlayer.release()
        }
        if (bound) {
            try {
                unbindService(this)
            } catch (_: Throwable) {
            }
            bound = false
        }
        playerBinder = null
        serviceJob.cancel()
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return if (isCallerTrusted(controllerInfo)) mediaLibrarySession else null
    }

    override fun onServiceConnected(className: ComponentName, service: IBinder) {
        if (service is PlayerService.Binder) {
            bound = true
            playerBinder = service
            mediaLibrarySession?.setPlayer(service.player)
            binderDeferred.complete(service)
        }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        bound = false
        playerBinder = null
        binderDeferred = CompletableDeferred()
        if (::placeholderPlayer.isInitialized) {
            mediaLibrarySession?.setPlayer(placeholderPlayer)
        }
    }

    private fun isCallerTrusted(controller: MediaSession.ControllerInfo): Boolean {
        if (controller.isTrusted ||
            controller.uid == Process.myUid() ||
            controller.uid == Process.SYSTEM_UID
        ) {
            return true
        }
        return isCallerCertificateAllowed(controller.packageName, controller.uid)
    }

    private fun isCallerCertificateAllowed(packageName: String, uid: Int): Boolean {
        if (packageName.isBlank() || allowedCallers[packageName].isNullOrEmpty()) {
            return false
        }

        val packagesForUid = runCatching { packageManager.getPackagesForUid(uid) }.getOrNull()
        val signingDigests = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo ?: return@runCatching emptyList()
                val signatures = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signatures?.map { sha256Hex(it.toByteArray()) }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                val info = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                info.signatures?.map { sha256Hex(it.toByteArray()) }.orEmpty()
            }
        }.getOrDefault(emptyList())

        return isCallerAllowedByDigest(
            packageName = packageName,
            packagesForUid = packagesForUid,
            signingCertDigests = signingDigests,
            allowedCallers = allowedCallers
        )
    }

    private fun uriFor(@DrawableRes id: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(resources.getResourcePackageName(id))
        .appendPath(resources.getResourceTypeName(id))
        .appendPath(resources.getResourceEntryName(id))
        .build()

    private fun browsableItem(
        mediaId: String,
        title: String,
        iconUri: Uri?,
        mediaType: Int
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(iconUri)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .build()
        )
        .build()

    private fun playableActionItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        iconUri: Uri?,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_PLAYLIST
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(iconUri)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(mediaType)
                .build()
        )
        .build()

    private val rootLibraryMediaItem
        get() = browsableItem(
            mediaId = MediaId.root,
            title = "ViMusic",
            iconUri = uriFor(R.drawable.auto_app_icon),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        )

    private val shuffleBrowserMediaItem
        get() = playableActionItem(
            mediaId = MediaId.shuffle,
            title = "Shuffle",
            iconUri = uriFor(R.drawable.auto_shuffle),
            mediaType = MediaMetadata.MEDIA_TYPE_MUSIC
        )

    private val songsBrowserMediaItem
        get() = browsableItem(
            mediaId = MediaId.songs,
            title = "Songs",
            iconUri = uriFor(R.drawable.auto_musical_notes),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        )

    private val playlistsBrowserMediaItem
        get() = browsableItem(
            mediaId = MediaId.playlists,
            title = "Playlists",
            iconUri = uriFor(R.drawable.auto_playlist),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
        )

    private val albumsBrowserMediaItem
        get() = browsableItem(
            mediaId = MediaId.albums,
            title = "Albums",
            iconUri = uriFor(R.drawable.auto_disc),
            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
        )

    private val favoritesBrowserMediaItem
        get() = playableActionItem(
            mediaId = MediaId.favorites,
            title = "Favorites",
            iconUri = uriFor(R.drawable.auto_heart),
            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
        )

    private val offlineBrowserMediaItem
        get() = playableActionItem(
            mediaId = MediaId.offline,
            title = "Offline",
            iconUri = uriFor(R.drawable.auto_offline),
            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
        )

    private val Song.asBrowserMediaItem
        get() = MediaItem.Builder()
            .setMediaId(MediaId.forSong(id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artistsText)
                    .setSubtitle(artistsText)
                    .setArtworkUri(thumbnailUrl?.toUri())
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()

    private val PlaylistPreview.asBrowserMediaItem
        get() = playableActionItem(
            mediaId = MediaId.forPlaylist(playlist.id),
            title = playlist.name,
            subtitle = "$songCount songs",
            iconUri = uriFor(R.drawable.auto_playlist),
            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
        )

    private val Album.asBrowserMediaItem
        get() = playableActionItem(
            mediaId = MediaId.forAlbum(id),
            title = title ?: "",
            subtitle = authorsText,
            iconUri = thumbnailUrl?.toUri(),
            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM
        )

    private suspend fun resolveSongsForMediaId(
        mediaId: String,
        cache: Cache?
    ): Pair<List<Song>, Int> {
        val data = mediaId.split('/')
        var index = 0
        val songs = when (data.getOrNull(0)) {
            MediaId.shuffle -> {
                val pool = lastSongs.ifEmpty {
                    Database.songsByPlayTimeDesc().first().take(30).also { lastSongs = it }
                }
                pool.shuffled()
            }

            MediaId.songs -> {
                val songId = data.getOrNull(1)
                if (songId != null) {
                    val pool = lastSongs.ifEmpty {
                        Database.songsByPlayTimeDesc().first().take(30).also { lastSongs = it }
                    }
                    val foundIndex = pool.indexOfFirst { it.id == songId }
                    if (foundIndex >= 0) {
                        index = foundIndex
                        pool
                    } else {
                        listOfNotNull(Database.song(songId).first())
                    }
                } else {
                    emptyList()
                }
            }

            MediaId.favorites -> Database.favorites().first().shuffled()

            MediaId.offline -> {
                OfflineDownloadStore.sharedDownloadManager(this)
                val seenIds = LinkedHashSet<String>()
                val offlineSongs = mutableListOf<Song>()

                OfflineDownloadStore.downloads.value.values
                    .filter(DownloadSnapshot::isCompleted)
                    .forEach { snapshot ->
                        val normalizedId = extractYouTubeVideoId(snapshot.id) ?: snapshot.id
                        if (normalizedId in seenIds) return@forEach
                        val song = Database.song(snapshot.id).first()
                            ?: if (normalizedId != snapshot.id) Database.song(normalizedId).first() else null
                        if (song != null) {
                            val songNormalizedId = extractYouTubeVideoId(song.id) ?: song.id
                            if (seenIds.add(songNormalizedId)) {
                                seenIds.add(normalizedId)
                                offlineSongs.add(song)
                            }
                        }
                    }

                if (cache != null) {
                    Database.songsWithContentLength()
                        .first()
                        .forEach { songWithLength ->
                            val song = songWithLength.song
                            val normalizedId = extractYouTubeVideoId(song.id) ?: song.id
                            if (normalizedId in seenIds) return@forEach
                            val length = songWithLength.contentLength?.takeIf { it > 0L }
                                ?: ContentMetadata.getContentLength(cache.getContentMetadata(song.id))
                                    .takeIf { it > 0L }
                            if (length != null && cache.isCached(song.id, 0, length)) {
                                seenIds.add(normalizedId)
                                offlineSongs.add(song)
                            }
                        }
                }

                offlineSongs.shuffled()
            }

            MediaId.playlists -> data
                .getOrNull(1)
                ?.toLongOrNull()
                ?.let(Database::playlistWithSongs)
                ?.first()
                ?.songs
                ?.shuffled()
                .orEmpty()

            MediaId.albums -> data
                .getOrNull(1)
                ?.let(Database::albumSongs)
                ?.first()
                .orEmpty()

            else -> listOfNotNull(Database.song(mediaId).first())
        }
        return songs to index.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
    }

    private inner class AutoSessionCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (!isCallerTrusted(controller)) {
                return MediaSession.ConnectionResult.reject()
            }
            return super.onConnect(session, controller)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (!isCallerTrusted(browser)) {
                return Futures.immediateFuture(
                    LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
                )
            }
            val rootParams = LibraryParams.Builder()
                .setExtras(
                    Bundle().apply {
                        putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
                    }
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootLibraryMediaItem, rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (!isCallerTrusted(browser)) {
                return Futures.immediateFuture(
                    LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
                )
            }

            val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            coroutineScope.launch {
                try {
                    val items: List<MediaItem> = when (parentId) {
                        MediaId.root -> listOf(
                            songsBrowserMediaItem,
                            playlistsBrowserMediaItem,
                            albumsBrowserMediaItem
                        )

                        MediaId.songs -> Database
                            .songsByPlayTimeDesc()
                            .first()
                            .take(30)
                            .also { lastSongs = it }
                            .map { it.asBrowserMediaItem }
                            .toMutableList()
                            .apply {
                                if (isNotEmpty()) add(0, shuffleBrowserMediaItem)
                            }

                        MediaId.playlists -> Database
                            .playlistPreviewsByDateAddedDesc()
                            .first()
                            .map { it.asBrowserMediaItem }
                            .toMutableList()
                            .apply {
                                add(0, favoritesBrowserMediaItem)
                                add(1, offlineBrowserMediaItem)
                            }

                        MediaId.albums -> Database
                            .albumsByRowIdDesc()
                            .first()
                            .map { it.asBrowserMediaItem }

                        else -> emptyList()
                    }

                    val paged = if (page >= 0 && pageSize > 0 && pageSize < Int.MAX_VALUE) {
                        val fromIndex = (page.toLong() * pageSize.toLong())
                            .coerceAtMost(items.size.toLong())
                            .toInt()
                        val toIndex = (fromIndex.toLong() + pageSize.toLong())
                            .coerceAtMost(items.size.toLong())
                            .toInt()
                        items.subList(fromIndex, toIndex)
                    } else {
                        items
                    }

                    future.set(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
                } catch (e: CancellationException) {
                    future.cancel(false)
                    throw e
                } catch (_: Throwable) {
                    future.set(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
                }
            }
            return future
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (!isCallerTrusted(browser)) {
                return Futures.immediateFuture(
                    LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
                )
            }

            val staticItem = when (mediaId) {
                MediaId.root -> rootLibraryMediaItem
                MediaId.songs -> songsBrowserMediaItem
                MediaId.playlists -> playlistsBrowserMediaItem
                MediaId.albums -> albumsBrowserMediaItem
                MediaId.favorites -> favoritesBrowserMediaItem
                MediaId.offline -> offlineBrowserMediaItem
                MediaId.shuffle -> shuffleBrowserMediaItem
                else -> null
            }
            if (staticItem != null) {
                return Futures.immediateFuture(LibraryResult.ofItem(staticItem, null))
            }

            val songId = mediaId.removePrefix("${MediaId.songs}/")
            val future = SettableFuture.create<LibraryResult<MediaItem>>()
            coroutineScope.launch {
                try {
                    val song = lastSongs.firstOrNull { it.id == songId }
                        ?: Database.song(songId).first()
                    if (song != null) {
                        future.set(LibraryResult.ofItem(song.asBrowserMediaItem, null))
                    } else {
                        future.set(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                    }
                } catch (e: CancellationException) {
                    future.cancel(false)
                    throw e
                } catch (_: Throwable) {
                    future.set(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
                }
            }
            return future
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            if (!isCallerTrusted(controller)) {
                return Futures.immediateFailedFuture(SecurityException("Untrusted media caller"))
            }

            val future = SettableFuture.create<List<MediaItem>>()
            coroutineScope.launch {
                try {
                    val binder = playerBinder ?: withTimeoutOrNull(3_000L) { binderDeferred.await() }
                    val resolved = mutableListOf<MediaItem>()
                    for (item in mediaItems) {
                        val (songs, _) = resolveSongsForMediaId(item.mediaId, binder?.cache)
                        if (songs.isNotEmpty()) {
                            resolved.addAll(songs.map(Song::asMediaItem))
                        }
                    }
                    if (mediaItems.isNotEmpty() && resolved.isEmpty()) {
                        future.setException(IllegalArgumentException("No resolvable media items"))
                    } else {
                        future.set(resolved)
                    }
                } catch (e: CancellationException) {
                    future.cancel(false)
                    throw e
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (!isCallerTrusted(controller)) {
                return Futures.immediateFailedFuture(SecurityException("Untrusted media caller"))
            }

            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            coroutineScope.launch {
                try {
                    val binder = playerBinder ?: withTimeoutOrNull(3_000L) { binderDeferred.await() }
                    val firstId = mediaItems.firstOrNull()?.mediaId
                    if (firstId != null && mediaItems.size == 1) {
                        val (songs, resolvedIndex) = resolveSongsForMediaId(firstId, binder?.cache)
                        if (songs.isNotEmpty()) {
                            future.set(
                                MediaSession.MediaItemsWithStartPosition(
                                    songs.map(Song::asMediaItem),
                                    resolvedIndex,
                                    if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
                                )
                            )
                            return@launch
                        }
                    }

                    val resolved = mediaItems.flatMap { item ->
                        val (songs, _) = resolveSongsForMediaId(item.mediaId, binder?.cache)
                        songs.map(Song::asMediaItem)
                    }
                    if (mediaItems.isNotEmpty() && resolved.isEmpty()) {
                        future.setException(IllegalArgumentException("No resolvable media items"))
                    } else {
                        future.set(
                            MediaSession.MediaItemsWithStartPosition(
                                resolved,
                                startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0)),
                                startPositionMs
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    future.cancel(false)
                    throw e
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }
    }

    private class PlaceholderPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder().build()
    }

    private object MediaId {
        const val root = "root"
        const val songs = "songs"
        const val playlists = "playlists"
        const val albums = "albums"

        const val favorites = "favorites"
        const val offline = "offline"
        const val shuffle = "shuffle"

        fun forSong(id: String) = "songs/$id"
        fun forPlaylist(id: Long) = "playlists/$id"
        fun forAlbum(id: String) = "albums/$id"
    }
}
