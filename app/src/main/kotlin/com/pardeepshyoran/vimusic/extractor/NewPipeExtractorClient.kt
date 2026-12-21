package com.pardeepshyoran.vimusic.extractor

import android.content.Context
import android.util.Log
import com.pardeepshyoran.vimusic.BuildConfig
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock

private val YOUTUBE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
private val YOUTUBE_PATH_PREFIXES = setOf("shorts", "embed", "live", "v")

/**
 * Extracts and validates a canonical 11-character YouTube video ID from a raw
 * ID or YouTube/youtu.be URL (`v=`, `youtu.be/`, `/shorts/`, `/embed/`, `/live/`, `/v/`).
 */
fun extractYouTubeVideoId(input: String?): String? {
    val raw = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (YOUTUBE_VIDEO_ID_REGEX.matches(raw)) return raw

    val uri = runCatching {
        val candidate = if ("://" in raw) raw else "https://$raw"
        URI(candidate)
    }.getOrNull() ?: return null

    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
    val isYouTubeHost = host == "youtu.be" ||
        host == "youtube.com" ||
        host.endsWith(".youtube.com") ||
        host == "youtube-nocookie.com" ||
        host.endsWith(".youtube-nocookie.com")
    if (!isYouTubeHost) return null

    val segments = uri.rawPath.orEmpty()
        .split('/')
        .filter { it.isNotEmpty() }

    if (host == "youtu.be") {
        val id = segments.firstOrNull()?.takeIf { YOUTUBE_VIDEO_ID_REGEX.matches(it) }
        return id
    }

    uri.rawQuery.orEmpty()
        .split('&')
        .asSequence()
        .mapNotNull { param ->
            val idx = param.indexOf('=')
            if (idx <= 0) null else param.substring(0, idx) to param.substring(idx + 1)
        }
        .firstOrNull { (key, _) -> key == "v" }
        ?.second
        ?.let { value -> runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value) }
        ?.takeIf { YOUTUBE_VIDEO_ID_REGEX.matches(it) }
        ?.let { return it }

    if (segments.size >= 2 && segments[0].lowercase(Locale.ROOT) in YOUTUBE_PATH_PREFIXES) {
        val id = segments[1]
        if (YOUTUBE_VIDEO_ID_REGEX.matches(id)) return id
    }

    return null
}

object NewPipeExtractorClient {
    @Volatile
    private var initialized = false
    private val initializationLock = Any()
    private val lock = ReentrantLock()
    private val downloaderLock = Any()
    private val inFlightAudioResolutionsLock = Any()
    private val inFlightAudioResolutions = mutableMapOf<String, FutureTask<NewPipeAudioResult>>()
    private val appContextRef = AtomicReference<Context?>()

    @Volatile
    private var sharedSystemDownloader: Downloader? = null
    private var lastSuccessfulDnsIndex: Int? = null

    fun ensureInitialized(context: Context) {
        appContextRef.set(context.applicationContext)
        ensureInitialized()
    }

    fun ensureInitialized() {
        if (initialized) return
        synchronized(initializationLock) {
            if (initialized) return
            configureDownloader(NewPipeDnsTarget.System)
            initialized = true
        }
    }

    @Throws(IOException::class, ExtractionException::class)
    fun resolveAudioStream(videoId: String): NewPipeAudioResult {
        val normalizedId = extractYouTubeVideoId(videoId) ?: videoId
        ensureInitialized()
        return awaitAudioResolution(
            videoId = normalizedId,
            task = audioResolutionTask(normalizedId),
            timeoutSeconds = PLAYBACK_RESOLVE_TIMEOUT_SECONDS
        )
    }

    /** Opportunistic preload that never waits behind an active playback resolve. */
    fun preloadAudioStream(videoId: String): NewPipeAudioResult? {
        val normalizedId = extractYouTubeVideoId(videoId) ?: return null
        ensureInitialized()
        val task = synchronized(inFlightAudioResolutionsLock) {
            inFlightAudioResolutions[normalizedId]
                ?: if (lock.isLocked) null else audioResolutionTaskLocked(normalizedId)
        } ?: return null

        return runCatching {
            awaitAudioResolution(
                videoId = normalizedId,
                task = task,
                timeoutSeconds = PRELOAD_RESOLVE_TIMEOUT_SECONDS
            )
        }.getOrNull()
    }

    private fun audioResolutionTask(videoId: String): FutureTask<NewPipeAudioResult> =
        synchronized(inFlightAudioResolutionsLock) {
            audioResolutionTaskLocked(videoId)
        }

    private fun audioResolutionTaskLocked(videoId: String): FutureTask<NewPipeAudioResult> =
        inFlightAudioResolutions[videoId] ?: FutureTask {
            lock.lockInterruptibly()
            try {
                resolveAudioStreamWithFallback(videoId)
            } finally {
                lock.unlock()
            }
        }.also { task ->
            inFlightAudioResolutions[videoId] = task
            RESOLVER_EXECUTOR.execute {
                try {
                    task.run()
                } finally {
                    synchronized(inFlightAudioResolutionsLock) {
                        inFlightAudioResolutions.remove(videoId, task)
                    }
                }
            }
        }

    @Throws(IOException::class, ExtractionException::class)
    private fun awaitAudioResolution(
        videoId: String,
        task: FutureTask<NewPipeAudioResult>,
        timeoutSeconds: Long
    ): NewPipeAudioResult = try {
        task.get(timeoutSeconds, TimeUnit.SECONDS)
    } catch (error: TimeoutException) {
        task.cancel(true)
        synchronized(inFlightAudioResolutionsLock) {
            inFlightAudioResolutions.remove(videoId, task)
        }
        throw IOException("NewPipe stream resolution timed out for $videoId", error)
    } catch (error: CancellationException) {
        throw IOException("NewPipe stream resolution cancelled for $videoId", error)
    } catch (error: ExecutionException) {
        val cause = error.cause ?: error
        when (cause) {
            is IOException -> throw cause
            is ExtractionException -> throw cause
            else -> throw IOException("NewPipe stream resolution failed for $videoId", cause)
        }
    } catch (error: InterruptedException) {
        task.cancel(true)
        synchronized(inFlightAudioResolutionsLock) {
            inFlightAudioResolutions.remove(videoId, task)
        }
        Thread.currentThread().interrupt()
        throw IOException("NewPipe stream resolution interrupted for $videoId", error)
    }

    private fun resolveAudioStreamWithFallback(videoId: String): NewPipeAudioResult {
        var firstError: Throwable? = null
        var lastError: Throwable? = null

        fun recordRetryableFailure(error: Throwable, dnsTarget: NewPipeDnsTarget) {
            if (error.isThreadInterruption()) {
                Thread.currentThread().interrupt()
                throw error
            }
            if (!error.isRetriableNetworkFailure()) throw error
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Audio stream resolve failed videoId=$videoId dnsTarget=${dnsTarget.label}", error)
            } else {
                Log.w(TAG, "Audio stream resolve failed error=${error::class.java.simpleName} dnsTarget=${dnsTarget.label}")
            }
            if (firstError == null) firstError = error
            lastError = error
        }

        var switchedFromSystem = false
        try {
            dnsFallbackTargets().forEach { dnsTarget ->
                if (dnsTarget != NewPipeDnsTarget.System) {
                    switchedFromSystem = true
                }
                try {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Resolving audio stream videoId=$videoId dnsTarget=${dnsTarget.label}")
                    }
                    val result = resolveAudioStream(videoId, dnsTarget)
                    if (dnsTarget is NewPipeDnsTarget.Resolved) {
                        lastSuccessfulDnsIndex = dnsTarget.index
                    }
                    return result
                } catch (error: IOException) {
                    recordRetryableFailure(error, dnsTarget)
                } catch (error: ExtractionException) {
                    recordRetryableFailure(error, dnsTarget)
                }
            }
        } finally {
            if (switchedFromSystem) {
                configureDownloader(NewPipeDnsTarget.System)
            }
        }

        lastError?.let { error ->
            firstError?.takeIf { it !== error }?.let(error::addSuppressed)
            throw error
        }

        throw ExtractionException("No DNS fallback targets configured")
    }

    private fun Throwable.isThreadInterruption(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is InterruptedException) return true
            if (current is InterruptedIOException && Thread.currentThread().isInterrupted) return true
            current = current.cause
        }
        return false
    }

    private fun Throwable.isRetriableNetworkFailure(): Boolean =
        generateSequence(this) { error -> error.cause }.any { error ->
            error is UnknownHostException ||
                error is SocketTimeoutException ||
                error is ConnectException ||
                error is NoRouteToHostException ||
                error is SocketException ||
                error is EOFException
        }

    @Throws(IOException::class, ExtractionException::class)
    private fun resolveAudioStream(videoId: String, dnsTarget: NewPipeDnsTarget): NewPipeAudioResult {
        configureDownloader(dnsTarget)

        val url = "https://www.youtube.com/watch?v=$videoId"
        val service = ServiceList.YouTube as YoutubeService
        val streamInfo = StreamInfo.getInfo(service, url)
        val canonicalId = extractYouTubeVideoId(streamInfo.id) ?: streamInfo.id
        if (canonicalId != videoId) {
            throw ExtractionException(
                "Resolved video ID '$canonicalId' does not match requested '$videoId'"
            )
        }

        val isLiveStream = streamInfo.isLiveStream()
        val progressiveAudioStreams = getPlayableAudioStreams(streamInfo, allowLiveAdaptive = false)
        val progressiveMuxedStreams = if (progressiveAudioStreams.isEmpty()) {
            getPlayableMuxedVideoStreams(streamInfo, allowLiveAdaptive = false)
        } else {
            emptyList()
        }

        val audioStreams = if (progressiveAudioStreams.isNotEmpty() || progressiveMuxedStreams.isNotEmpty() || !isLiveStream) {
            progressiveAudioStreams
        } else {
            getPlayableAudioStreams(streamInfo, allowLiveAdaptive = true)
        }
        val audioStream = selectDefaultAudioStream(audioStreams)
        val videoStream = when {
            audioStream != null -> null
            progressiveMuxedStreams.isNotEmpty() -> selectDefaultMuxedVideoStream(progressiveMuxedStreams)
            isLiveStream -> selectDefaultMuxedVideoStream(getPlayableMuxedVideoStreams(streamInfo, allowLiveAdaptive = true))
            else -> null
        }
        val liveManifestUrl = if (audioStream == null && videoStream == null && isLiveStream) {
            streamInfo.dashMpdUrl?.takeIf { it.isNotBlank() }
                ?: streamInfo.hlsUrl?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        if (audioStream == null && videoStream == null && liveManifestUrl == null) {
            throw ExtractionException(
                "No playable audio stream found for $videoId; " +
                    "audio=${streamInfo.audioStreams?.size ?: 0} " +
                    "video=${streamInfo.videoStreams?.size ?: 0} " +
                    "errors=${streamInfo.errors?.joinToString { it.message.orEmpty() }.orEmpty()}"
            )
        }

        return NewPipeAudioResult(
            streamInfo = streamInfo,
            audioStreams = audioStreams,
            audioStream = audioStream,
            videoStream = videoStream,
            liveManifestUrl = liveManifestUrl
        )
    }

    private fun configureDownloader(dnsTarget: NewPipeDnsTarget) {
        val downloader = createDownloader(dnsTarget)
        NewPipe.init(
            downloader,
            Localization.DEFAULT,
            ContentCountry.DEFAULT
        )
    }

    private fun createDownloader(dnsTarget: NewPipeDnsTarget): Downloader {
        val context = appContextRef.get()
        return if (dnsTarget == NewPipeDnsTarget.System) {
            synchronized(downloaderLock) {
                sharedSystemDownloader ?: NewPipeDownloader.createForTarget(dnsTarget, context)
                    .also { sharedSystemDownloader = it }
            }
        } else {
            NewPipeDownloader.createForTarget(dnsTarget, context)
        }
    }

    private fun StreamInfo.isLiveStream(): Boolean =
        streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM

    private fun getPlayableAudioStreams(
        streamInfo: StreamInfo,
        allowLiveAdaptive: Boolean = false
    ): List<AudioStream> = filterPlayableAudioStreams(streamInfo.audioStreams, allowLiveAdaptive)

    internal fun filterPlayableAudioStreams(
        streams: List<AudioStream>?,
        allowLiveAdaptive: Boolean = false
    ): List<AudioStream> =
        streams
            ?.filter { stream ->
                stream.isUrl &&
                    stream.deliveryMethod.isSupported(allowLiveAdaptive) &&
                    stream.isPlayable()
            }
            .orEmpty()

    private fun getPlayableMuxedVideoStreams(
        streamInfo: StreamInfo,
        allowLiveAdaptive: Boolean = false
    ): List<VideoStream> = filterPlayableMuxedVideoStreams(streamInfo.videoStreams, allowLiveAdaptive)

    internal fun filterPlayableMuxedVideoStreams(
        streams: List<VideoStream>?,
        allowLiveAdaptive: Boolean = false
    ): List<VideoStream> =
        streams
            ?.filter { stream ->
                !stream.isVideoOnly() &&
                    stream.isUrl &&
                    stream.deliveryMethod.isSupported(allowLiveAdaptive) &&
                    stream.isPlayable()
            }
            .orEmpty()

    private fun DeliveryMethod.isSupported(allowLiveAdaptive: Boolean): Boolean =
        this == DeliveryMethod.PROGRESSIVE_HTTP ||
            (allowLiveAdaptive && (this == DeliveryMethod.DASH || this == DeliveryMethod.HLS))

    private fun Stream.isPlayable(): Boolean {
        if (deliveryMethod == DeliveryMethod.TORRENT) return false
        if (deliveryMethod == DeliveryMethod.HLS && format == MediaFormat.OPUS) return false
        return content.isNotBlank()
    }

    internal fun selectDefaultAudioStream(streams: List<AudioStream>?): AudioStream? {
        if (streams.isNullOrEmpty()) return null
        return streams.maxWithOrNull(audioStreamComparator)
    }

    private val audioStreamComparator = compareBy<AudioStream> { stream ->
        stream.format.audioQualityRank()
    }.thenBy { stream ->
        stream.averageBitrate.takeIf { it > 0 } ?: stream.bitrate
    }

    internal fun selectDefaultMuxedVideoStream(streams: List<VideoStream>): VideoStream? =
        streams.minWithOrNull(
            compareBy<VideoStream> { stream ->
                stream.bitrate.takeIf { it > 0 } ?: Int.MAX_VALUE
            }.thenBy { stream ->
                stream.itag
            }
        )

    private fun MediaFormat?.audioQualityRank() = when (this) {
        MediaFormat.MP3 -> 0
        MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> 1
        MediaFormat.M4A -> 2
        else -> -1
    }

    private fun dnsFallbackTargets(): List<NewPipeDnsTarget> {
        val startIndex = lastSuccessfulDnsIndex
            ?.plus(1)
            ?.mod(DNS_RESOLVED_ADDRESS_ATTEMPTS)
            ?: 0

        val resolvedTargets = (0 until DNS_RESOLVED_ADDRESS_ATTEMPTS).map { offset ->
            NewPipeDnsTarget.Resolved((startIndex + offset) % DNS_RESOLVED_ADDRESS_ATTEMPTS)
        }

        return listOf(NewPipeDnsTarget.System) + resolvedTargets
    }

    private const val TAG = "NewPipeExtractorClient"
    private const val DNS_RESOLVED_ADDRESS_ATTEMPTS = 4
    private const val PLAYBACK_RESOLVE_TIMEOUT_SECONDS = 45L
    private const val PRELOAD_RESOLVE_TIMEOUT_SECONDS = 5L
    private val RESOLVER_EXECUTOR = Executors.newCachedThreadPool()
}

data class NewPipeAudioResult(
    val streamInfo: StreamInfo,
    val audioStreams: List<AudioStream>,
    val audioStream: AudioStream?,
    val videoStream: VideoStream?,
    val liveManifestUrl: String? = null
)
