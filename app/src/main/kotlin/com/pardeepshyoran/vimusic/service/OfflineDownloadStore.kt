@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.scheduler.Requirements
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.extractor.AudioStreamPreference
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.utils.NetworkStatus
import com.pardeepshyoran.vimusic.utils.downloadAudioQualityKey
import com.pardeepshyoran.vimusic.utils.downloadOnMobileDataKey
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.schabi.newpipe.extractor.stream.DeliveryMethod

data class DownloadSnapshot(
    val id: String,
    val state: Int,
    val percentDownloaded: Float,
    val bytesDownloaded: Long,
    val contentLength: Long,
    val failureReason: Int,
    val stopReason: Int,
) {
    val isCompleted: Boolean get() = state == Download.STATE_COMPLETED
    val isDownloading: Boolean get() = state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING
    val isQueued: Boolean get() = state == Download.STATE_QUEUED
    val isFailed: Boolean get() = state == Download.STATE_FAILED
    val isStopped: Boolean get() = state == Download.STATE_STOPPED
}

private fun Download.toSnapshot(): DownloadSnapshot = DownloadSnapshot(
    id = request.id,
    state = state,
    percentDownloaded = percentDownloaded,
    bytesDownloaded = bytesDownloaded,
    contentLength = contentLength,
    failureReason = failureReason,
    stopReason = stopReason,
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
    private const val MAX_PARALLEL_DOWNLOADS = 2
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
            val dataSourceFactory = createDownloadDataSourceFactory(appContext, downloadCache)
            val databaseProvider = sharedDatabaseProvider(appContext)

            val manager = DownloadManager(
                appContext,
                databaseProvider,
                downloadCache,
                dataSourceFactory,
                Executors.newFixedThreadPool(MAX_PARALLEL_DOWNLOADS)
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
                            if (finalException != null) {
                                Log.w(TAG, "Download error for ${download.request.id}", finalException)
                            }
                            refreshSnapshot(downloadManager)
                        }

                        override fun onDownloadRemoved(
                            downloadManager: DownloadManager,
                            download: Download
                        ) {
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
        val allowMobile = preferences.getBoolean(downloadOnMobileDataKey, false)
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

    fun refreshSnapshot(downloadManager: DownloadManager) {
        snapshotExecutor.execute {
            val map = LinkedHashMap<String, DownloadSnapshot>()
            runCatching {
                downloadManager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) {
                        val download = cursor.download
                        map[download.request.id] = download.toSnapshot()
                    }
                }
            }.onFailure {
                Log.w(TAG, "Failed to read download index", it)
            }
            _downloads.value = map
        }
    }

    private fun createDownloadDataSourceFactory(
        appContext: Context,
        downloadCache: Cache
    ): DataSource.Factory {
        val upstreamHttpFactory = PlatformTransportFactory.createPlaybackHttpDataSourceFactory(appContext)
        val baseUpstream = DefaultDataSource.Factory(
            appContext,
            YoutubeHttpDataSourceFactory(
                rnParameterEnabled = true,
                upstreamFactory = upstreamHttpFactory
            )
        )

        val resolvingFactory = ResolvingDataSource.Factory(baseUpstream) resolver@{ dataSpec ->
            val scheme = dataSpec.uri.scheme
            if (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) {
                validateYoutubeStreamingUrl(dataSpec.uri.toString())
                return@resolver dataSpec
            }

            val rawKey = dataSpec.key ?: dataSpec.uri.toString()
            val mediaId = extractYouTubeVideoId(rawKey)
                ?: throw VideoIdMismatchException("Invalid YouTube video ID: $rawKey")

            NewPipeExtractorClient.ensureInitialized(appContext)
            val preference = parseDownloadPreference(dataSpec.uri, appContext.preferences)
            val resolved = NewPipeExtractorClient.resolveAudioStream(mediaId, preference)
            val rawUrl = resolved.audioStream?.takeIf {
                it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }?.content ?: resolved.videoStream?.takeIf {
                it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }?.content ?: throw PlayableFormatNotFoundException(
                "No progressive HTTP downloadable stream for $mediaId"
            )
            val playbackUri: Uri = validateYoutubeStreamingUrl(rawUrl).toUri()

            dataSpec.buildUpon()
                .setUri(playbackUri)
                .setKey(mediaId)
                .build()
        }

        return CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(resolvingFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun getCurrentPreferenceKeys(): Set<String> = setOf(
        downloadAudioQualityKey,
        preferredAudioCodecKey,
        downloadOnMobileDataKey,
    )
}
