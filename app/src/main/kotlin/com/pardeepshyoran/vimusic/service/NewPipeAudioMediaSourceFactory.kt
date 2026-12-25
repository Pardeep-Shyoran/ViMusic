@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import com.pardeepshyoran.vimusic.extractor.AudioStreamPreference
import com.pardeepshyoran.vimusic.extractor.NewPipeAudioResult
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.ResolvedStreamCache
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException

internal fun isStreamFullyCached(cache: Cache, mediaId: String): Boolean {
    val contentLength = ContentMetadata.getContentLength(cache.getContentMetadata(mediaId))
    if (contentLength <= 0L) return false
    return cache.isCached(mediaId, 0L, contentLength)
}

class NewPipeAudioMediaSourceFactory(
    context: Context,
    private val cache: Cache,
    private val downloadCache: Cache? = null,
    upstreamHttpFactory: HttpDataSource.Factory = PlatformTransportFactory.createPlaybackHttpDataSourceFactory(context),
    private val isReadOnlyCache: () -> Boolean = { false },
    private val audioStreamPreferenceProvider: () -> AudioStreamPreference = { AudioStreamPreference() },
    private val onStreamResolved: (mediaId: String, result: NewPipeAudioResult) -> Unit = { _, _ -> }
) : MediaSource.Factory {
    private val appContext = context.applicationContext
    private val preloadedResultsLock = Any()
    private val preloadedResults = object : LinkedHashMap<String, PreloadedAudioResult>(
        PRELOADED_RESULTS_LIMIT,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PreloadedAudioResult>?): Boolean =
            size > PRELOADED_RESULTS_LIMIT
    }

    private val dataSourceFactory: DataSource.Factory = createDataSourceFactory(upstreamHttpFactory)
    private val delegate = DefaultMediaSourceFactory(
        dataSourceFactory,
        DefaultExtractorsFactory()
    )

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val normalizedItem = if (mediaItem.isLocalUri) {
            mediaItem
        } else {
            val normalizedId = extractYouTubeVideoId(mediaItem.mediaId) ?: mediaItem.mediaId
            val preloaded = synchronized(preloadedResultsLock) {
                preloadedResults[audioStreamPreferenceProvider().cacheKey(normalizedId)]
                    ?.takeIf { it.isFresh() }?.result
            }
            mediaItem.buildUpon()
                .setUri(normalizedId)
                .setMimeType(preloaded?.resolvedMimeType())
                .setCustomCacheKey(normalizedId)
                .build()
        }
        return delegate.createMediaSource(normalizedItem)
    }

    override fun getSupportedTypes(): IntArray = delegate.supportedTypes

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider
    ): MediaSource.Factory {
        delegate.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy
    ): MediaSource.Factory {
        delegate.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    fun preloadAudioStream(videoId: String) {
        val normalizedId = extractYouTubeVideoId(videoId) ?: return
        val preference = audioStreamPreferenceProvider()
        val key = preference.cacheKey(normalizedId)
        synchronized(preloadedResultsLock) {
            val existing = preloadedResults[key]
            if (existing != null && existing.isFresh()) return
        }
        val result = NewPipeExtractorClient.preloadAudioStream(normalizedId, preference) ?: return
        val canonicalId = extractYouTubeVideoId(result.streamInfo.id) ?: result.streamInfo.id
        if (canonicalId != normalizedId) return
        synchronized(preloadedResultsLock) {
            preloadedResults[key] = PreloadedAudioResult(
                result = result,
                createdAtMs = System.currentTimeMillis()
            )
        }
    }

    fun invalidatePreloadedStream(videoId: String) {
        val normalizedId = extractYouTubeVideoId(videoId) ?: videoId
        ResolvedStreamCache.invalidate(normalizedId)
        synchronized(preloadedResultsLock) {
            preloadedResults.keys.removeAll { it == normalizedId || it.startsWith("$normalizedId:") }
        }
    }

    fun clearPreloadedStreams() {
        synchronized(preloadedResultsLock) {
            preloadedResults.clear()
        }
    }

    private fun createDataSourceFactory(upstreamHttpFactory: HttpDataSource.Factory): DataSource.Factory {
        val baseUpstreamFactory = DefaultDataSource.Factory(
            appContext,
            YoutubeHttpDataSourceFactory(
                rnParameterEnabled = true,
                upstreamFactory = upstreamHttpFactory
            )
        )

        val resolvingUpstreamFactory = ResolvingDataSource.Factory(baseUpstreamFactory) resolver@{ dataSpec ->
            if (dataSpec.isLocalSpec) return@resolver dataSpec
            if (dataSpec.uri.isNetworkStream) {
                validateYoutubeStreamingUrl(dataSpec.uri.toString())
                return@resolver dataSpec
            }

            val rawKey = dataSpec.key ?: dataSpec.uri.toString()
            val mediaId = extractYouTubeVideoId(rawKey)
                ?: throw VideoIdMismatchException("Invalid YouTube video ID: $rawKey")

            val resolved = resolveAudioResult(mediaId)
            val playbackUri = resolvePlaybackUri(resolved)

            runCatching { onStreamResolved(mediaId, resolved) }
                .onFailure { Log.w(TAG, "onStreamResolved callback failed for $mediaId", it) }

            dataSpec.buildUpon()
                .setUri(playbackUri)
                .setKey(mediaId)
                .build()
        }

        val streamingCacheFactory = CacheDataSource.Factory()
            .setCache(cache.readOnlyWhen(isReadOnlyCache))
            .setUpstreamDataSourceFactory(resolvingUpstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        return if (downloadCache != null) {
            CacheDataSource.Factory()
                .setCache(downloadCache)
                .setCacheWriteDataSinkFactory(null)
                .setUpstreamDataSourceFactory(streamingCacheFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            streamingCacheFactory
        }
    }

    private fun resolveAudioResult(mediaId: String): NewPipeAudioResult {
        val preference = audioStreamPreferenceProvider()
        val key = preference.cacheKey(mediaId)
        val preloaded = synchronized(preloadedResultsLock) {
            preloadedResults.remove(key)?.takeIf { it.isFresh() }?.result
        }
        return preloaded ?: resolveAudioResultUncached(mediaId, preference)
    }

    private fun resolveAudioResultUncached(
        mediaId: String,
        preference: AudioStreamPreference
    ): NewPipeAudioResult {
        val result = try {
            NewPipeExtractorClient.resolveAudioStream(mediaId, preference)
        } catch (error: IOException) {
            throw error
        } catch (error: ExtractionException) {
            throw IOException("NewPipe extraction failed for $mediaId", error)
        }

        val canonicalId = extractYouTubeVideoId(result.streamInfo.id) ?: result.streamInfo.id
        if (canonicalId != mediaId) {
            throw VideoIdMismatchException(
                "Resolved video ID '$canonicalId' does not match requested video ID '$mediaId'"
            )
        }

        return result
    }

    internal fun resolvePlaybackUri(result: NewPipeAudioResult): Uri {
        val isLiveStream = result.streamInfo.streamType == StreamType.LIVE_STREAM ||
            result.streamInfo.streamType == StreamType.AUDIO_LIVE_STREAM
        val rawUrl = result.videoStream?.let { videoStream ->
            if (!videoStream.isUrl || !videoStream.deliveryMethod.isAllowedForPlayback(isLiveStream)) {
                throw PlayableFormatNotFoundException(
                    "Unsupported video stream for playback: delivery=${videoStream.deliveryMethod} itag=${videoStream.itag}"
                )
            }
            videoStream.content
        } ?: result.audioStream?.let { audioStream ->
            if (!audioStream.isUrl || !audioStream.deliveryMethod.isAllowedForPlayback(isLiveStream)) {
                throw PlayableFormatNotFoundException(
                    "Unsupported audio stream for playback: delivery=${audioStream.deliveryMethod} itag=${audioStream.itag}"
                )
            }
            audioStream.content
        } ?: result.liveManifestUrl?.takeIf { isLiveStream && it.isNotBlank() }
            ?: throw PlayableFormatNotFoundException("No audio or muxed video stream available")

        val validatedUrl = validateYoutubeStreamingUrl(rawUrl)
        return validatedUrl.toUri()
    }

    private fun DeliveryMethod.isAllowedForPlayback(isLiveStream: Boolean): Boolean =
        this == DeliveryMethod.PROGRESSIVE_HTTP ||
            (isLiveStream && (this == DeliveryMethod.DASH || this == DeliveryMethod.HLS))

    private fun NewPipeAudioResult.resolvedMimeType(): String? {
        val delivery = videoStream?.deliveryMethod ?: audioStream?.deliveryMethod
        return when {
            delivery == DeliveryMethod.DASH -> MimeTypes.APPLICATION_MPD
            delivery == DeliveryMethod.HLS -> MimeTypes.APPLICATION_M3U8
            liveManifestUrl != null && liveManifestUrl == streamInfo.dashMpdUrl -> MimeTypes.APPLICATION_MPD
            liveManifestUrl != null && liveManifestUrl == streamInfo.hlsUrl -> MimeTypes.APPLICATION_M3U8
            else -> null
        }
    }

    private val MediaItem.isLocalUri: Boolean
        get() = localConfiguration?.uri?.scheme in LOCAL_SCHEMES

    private val DataSpec.isLocalSpec: Boolean
        get() = uri.scheme in LOCAL_SCHEMES

    private val Uri.isNetworkStream: Boolean
        get() = scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)

    private data class PreloadedAudioResult(
        val result: NewPipeAudioResult,
        val createdAtMs: Long
    ) {
        fun isFresh(): Boolean = System.currentTimeMillis() - createdAtMs <= PRELOADED_RESULT_TTL_MS
    }

    private companion object {
        const val TAG = "NewPipeAudioMediaSource"
        const val PRELOADED_RESULTS_LIMIT = 12
        const val PRELOADED_RESULT_TTL_MS = 10 * 60 * 1000L
        val LOCAL_SCHEMES = setOf("file", "content", "android.resource")
    }
}
