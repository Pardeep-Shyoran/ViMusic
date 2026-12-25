@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.scheduler.Requirements
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.extractor.AudioStreamPreference
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.utils.NetworkStatus
import com.pardeepshyoran.vimusic.utils.downloadAudioQualityKey
import com.pardeepshyoran.vimusic.utils.downloadOnMobileDataKey
import com.pardeepshyoran.vimusic.utils.exportDownloadsToDeviceKey
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import com.pardeepshyoran.vimusic.utils.toast
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DownloadSnapshot(
    val id: String,
    val state: Int,
    val percentDownloaded: Float,
    val bytesDownloaded: Long,
    val contentLength: Long,
    val failureReason: Int,
    val stopReason: Int,
    val failureMessage: String? = null,
) {
    val isCompleted: Boolean get() = state == Download.STATE_COMPLETED
    val isDownloading: Boolean get() = state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING
    val isQueued: Boolean get() = state == Download.STATE_QUEUED
    val isFailed: Boolean get() = state == Download.STATE_FAILED
    val isStopped: Boolean get() = state == Download.STATE_STOPPED
}

private fun Download.toSnapshot(failureMessage: String?): DownloadSnapshot = DownloadSnapshot(
    id = request.id,
    state = state,
    percentDownloaded = percentDownloaded,
    bytesDownloaded = bytesDownloaded,
    contentLength = contentLength,
    failureReason = failureReason,
    stopReason = stopReason,
    failureMessage = failureMessage,
)

private class DownloadDatabaseProvider(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION),
    DatabaseProvider {

    override fun onCreate(db: SQLiteDatabase) = Unit

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private companion object {
        const val DATABASE_NAME = "downloads.db"
        const val DATABASE_VERSION = 1
    }
}

object OfflineDownloadStore {
    private const val TAG = "OfflineDownloadStore"
    private const val DOWNLOADS_DIR_NAME = "downloads"
    private const val MAX_PARALLEL_DOWNLOADS = 3
    private const val FAILURE_TOAST_COOLDOWN_MS = 4_000L
    private const val DOWNLOAD_SCHEME = "vimusic"
    private const val DOWNLOAD_AUTHORITY = "download"
    private const val QUERY_QUALITY = "q"
    private const val QUERY_CODEC = "c"

    fun buildDownloadUri(
        mediaId: String,
        quality: AudioQuality? = null,
        codec: AudioCodec? = null,
    ): Uri = Uri.Builder()
        .scheme(DOWNLOAD_SCHEME)
        .authority(DOWNLOAD_AUTHORITY)
        .appendPath(mediaId)
        .apply {
            if (quality != null) appendQueryParameter(QUERY_QUALITY, quality.name)
            if (codec != null) appendQueryParameter(QUERY_CODEC, codec.name)
        }
        .build()

    fun parseDownloadPreference(uri: Uri, prefs: SharedPreferences): AudioStreamPreference {
        val quality = uri.getQueryParameter(QUERY_QUALITY)
            ?.let { raw -> AudioQuality.entries.firstOrNull { it.name == raw } }
            ?: NetworkStatus.downloadQuality(prefs)
        val codec = uri.getQueryParameter(QUERY_CODEC)
            ?.let { raw -> AudioCodec.entries.firstOrNull { it.name == raw } }
            ?: NetworkStatus.preferredCodec(prefs)
        return AudioStreamPreference(quality = quality, codec = codec)
    }

    private val lock = Any()
    private val snapshotExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "offline-download-snapshot").apply { isDaemon = true }
    }
    private val exportExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "offline-download-export").apply { isDaemon = true }
    }
    private val failureMessages = ConcurrentHashMap<String, String>()
    private val lastFailureToastMs = AtomicLong(0L)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var streamingCacheRef: Cache? = null

    fun attachStreamingCache(cache: Cache) {
        streamingCacheRef = cache
    }

    @Volatile
    private var downloadDbProviderInstance: DownloadDatabaseProvider? = null

    @Volatile
    private var downloadCacheInstance: SimpleCache? = null

    @Volatile
    private var downloadManagerInstance: DownloadManager? = null

    @Volatile
    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val _downloads = MutableStateFlow<Map<String, DownloadSnapshot>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadSnapshot>> = _downloads.asStateFlow()

    fun downloadDirectory(context: Context): File =
        context.applicationContext.filesDir.resolve(DOWNLOADS_DIR_NAME).apply { mkdirs() }

    private fun sharedDatabaseProvider(context: Context): DownloadDatabaseProvider {
        downloadDbProviderInstance?.let { return it }
        return synchronized(lock) {
            downloadDbProviderInstance?.let { return@synchronized it }
            DownloadDatabaseProvider(context.applicationContext)
                .also { downloadDbProviderInstance = it }
        }
    }

    fun sharedDownloadCache(context: Context): SimpleCache {
        downloadCacheInstance?.let { return it }
        return synchronized(lock) {
            downloadCacheInstance?.let { return@synchronized it }
            val appContext = context.applicationContext
            SimpleCache(
                downloadDirectory(appContext),
                NoOpCacheEvictor(),
                sharedDatabaseProvider(appContext)
            ).also { downloadCacheInstance = it }
        }
    }

    fun sharedDownloadManager(context: Context): DownloadManager {
        downloadManagerInstance?.let { return it }
        return synchronized(lock) {
            downloadManagerInstance?.let { return@synchronized it }
            val appContext = context.applicationContext
            val downloadCache = sharedDownloadCache(appContext)
            val databaseProvider = sharedDatabaseProvider(appContext)
            val downloadIndex = DefaultDownloadIndex(databaseProvider)
            val downloaderFactory = YoutubeChunkedDownloaderFactory(
                context = appContext,
                downloadCache = downloadCache,
                streamingCacheProvider = { streamingCacheRef },
                upstreamHttpFactory = PlatformTransportFactory.createDownloadHttpDataSourceFactory(appContext),
            )

            val manager = DownloadManager(
                appContext,
                downloadIndex,
                downloaderFactory,
            )
                .apply {
                    maxParallelDownloads = MAX_PARALLEL_DOWNLOADS
                    requirements = buildRequirements(appContext)
                    addListener(object : DownloadManager.Listener {
                        override fun onInitialized(downloadManager: DownloadManager) {
                            refreshSnapshot(downloadManager)
                        }

                        override fun onDownloadChanged(
                            downloadManager: DownloadManager,
                            download: Download,
                            finalException: Exception?
                        ) {
                            val id = download.request.id
                            when {
                                finalException != null -> {
                                    val friendly = describeDownloadError(finalException)
                                    failureMessages[id] = friendly
                                    if (BuildConfig.DEBUG) {
                                        Log.w(TAG, "Download error for $id", finalException)
                                    } else {
                                        Log.w(TAG, "Download error: ${finalException::class.java.simpleName}")
                                    }
                                    maybeToastFailure(appContext, friendly)
                                }

                                download.state == Download.STATE_COMPLETED -> {
                                    failureMessages.remove(id)
                                    maybeAutoExport(
                                        appContext = appContext,
                                        downloadCache = downloadCache,
                                        mediaId = id,
                                        fallbackTitle = download.request.data
                                            .takeIf { it.isNotEmpty() }
                                            ?.toString(Charsets.UTF_8),
                                    )
                                }

                                download.state == Download.STATE_DOWNLOADING ||
                                    download.state == Download.STATE_QUEUED ||
                                    download.state == Download.STATE_RESTARTING -> {
                                    failureMessages.remove(id)
                                }
                            }
                            refreshSnapshot(downloadManager)
                        }

                        override fun onDownloadRemoved(
                            downloadManager: DownloadManager,
                            download: Download
                        ) {
                            failureMessages.remove(download.request.id)
                            refreshSnapshot(downloadManager)
                        }
                    })
                    refreshSnapshot(this)
                }

            val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                if (key == downloadOnMobileDataKey) {
                    manager.requirements = buildRequirements(prefs)
                }
            }
            appContext.preferences.registerOnSharedPreferenceChangeListener(listener)
            prefListener = listener

            downloadManagerInstance = manager
            manager
        }
    }

    fun buildRequirements(context: Context): Requirements =
        buildRequirements(context.applicationContext.preferences)

    fun buildRequirements(preferences: SharedPreferences): Requirements {
        val allowMobile = preferences.getBoolean(downloadOnMobileDataKey, true)
        return if (allowMobile) {
            Requirements(Requirements.NETWORK)
        } else {
            Requirements(Requirements.NETWORK_UNMETERED)
        }
    }

    fun isDownloaded(mediaId: String): Boolean {
        val normalized = extractYouTubeVideoId(mediaId) ?: mediaId
        return _downloads.value[normalized]?.isCompleted == true || _downloads.value[mediaId]?.isCompleted == true
    }

    fun snapshotFor(mediaId: String): DownloadSnapshot? {
        val normalized = extractYouTubeVideoId(mediaId) ?: mediaId
        return _downloads.value[normalized] ?: _downloads.value[mediaId]
    }

    fun totalBytesUsed(context: Context): Long =
        sharedDownloadCache(context).cacheSpace

    fun isWaitingForUnmeteredWifi(context: Context): Boolean {
        val appContext = context.applicationContext
        val allowMobile = appContext.preferences.getBoolean(downloadOnMobileDataKey, true)
        if (allowMobile) return false
        val cm = appContext.getSystemService<ConnectivityManager>() ?: return false
        val network = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(network) ?: return true
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun maybeAutoExport(
        appContext: Context,
        downloadCache: Cache,
        mediaId: String,
        fallbackTitle: String?,
    ) {
        if (!appContext.preferences.getBoolean(exportDownloadsToDeviceKey, true)) return
        exportExecutor.execute {
            when (val result = DeviceAudioExporter.exportFromCache(appContext, downloadCache, mediaId, fallbackTitle)) {
                is ExportResult.Exported -> {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Exported $mediaId to ${result.location}/${result.fileName}")
                    }
                }
                ExportResult.PermissionRequired -> {
                    mainHandler.post {
                        appContext.toast("Enable storage permission in Settings → Cache to save to Music folder")
                    }
                }
                ExportResult.AlreadyExported, is ExportResult.Failed -> Unit
            }
        }
    }

    private fun maybeToastFailure(appContext: Context, message: String) {
        val now = System.currentTimeMillis()
        val prev = lastFailureToastMs.get()
        if (now - prev < FAILURE_TOAST_COOLDOWN_MS) return
        if (!lastFailureToastMs.compareAndSet(prev, now)) return
        mainHandler.post {
            appContext.toast("Download failed: $message")
        }
    }

    private fun describeDownloadError(error: Throwable): String {
        val root = generateSequence(error) { it.cause }.lastOrNull() ?: error
        return when {
            error is UnsupportedDownloadStreamException || error is PlayableFormatNotFoundException ->
                "DASH/HLS stream not supported"
            root is SocketTimeoutException -> "Connection timed out"
            root is UnknownHostException -> "No internet connection"
            error is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException ->
                "HTTP ${error.responseCode} — tap retry"
            root is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException ->
                "HTTP ${root.responseCode} — tap retry"
            error is androidx.media3.datasource.cache.Cache.CacheException ||
                root is androidx.media3.datasource.cache.Cache.CacheException ->
                "Cache write error"
            error is java.io.IOException || root is java.io.IOException ->
                error.message?.take(48)?.ifBlank { null }
                    ?: root.message?.take(48)?.ifBlank { null }
                    ?: "Network error"
            else ->
                error.message?.take(48)?.ifBlank { null }
                    ?: "Download error (${error::class.java.simpleName})"
        }
    }

    fun refreshSnapshot(downloadManager: DownloadManager) {
        snapshotExecutor.execute {
            val map = LinkedHashMap<String, DownloadSnapshot>()
            runCatching {
                downloadManager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        map[download.request.id] = download.toSnapshot(
                            failureMessage = failureMessages[download.request.id]
                        )
                    }
                }
            }.onFailure {
                Log.w(TAG, "Failed to read download index", it)
            }
            _downloads.value = map
        }
    }

    fun getCurrentPreferenceKeys(): Set<String> = setOf(
        downloadAudioQualityKey,
        preferredAudioCodecKey,
        downloadOnMobileDataKey,
        exportDownloadsToDeviceKey,
    )
}
