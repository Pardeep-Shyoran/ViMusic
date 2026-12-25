@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.extractor.AudioStreamPreference
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.ResolvedStreamCache
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.utils.preferences
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class UnsupportedDownloadStreamException(message: String) : IOException(message)

/**
 * Pure range planner separated for unit testing.
 * Returns non-overlapping chunked inclusive [LongRange]s covering `[0, totalLength - 1]`
 * minus any already-cached ranges.
 */
internal fun planMissingRanges(
    totalLength: Long,
    cachedRanges: List<LongRange>,
    chunkSize: Long,
): List<LongRange> {
    if (totalLength <= 0L || chunkSize <= 0L) return emptyList()
    val maxIndex = totalLength - 1L

    val mergedCached = cachedRanges
        .filter { !it.isEmpty() && it.last >= 0L && it.first <= maxIndex }
        .map { it.first.coerceAtLeast(0L)..it.last.coerceAtMost(maxIndex) }
        .sortedBy { it.first }
        .fold(mutableListOf<LongRange>()) { acc, range ->
            val prev = acc.lastOrNull()
            if (prev == null || range.first > prev.last + 1L) {
                acc.add(range)
            } else if (range.last > prev.last) {
                acc[acc.lastIndex] = prev.first..range.last
            }
            acc
        }

    val gaps = mutableListOf<LongRange>()
    var cursor = 0L
    for (cached in mergedCached) {
        if (cached.first > cursor) {
            gaps.add(cursor..(cached.first - 1L))
        }
        cursor = maxOf(cursor, cached.last + 1L)
        if (cursor > maxIndex) break
    }
    if (cursor <= maxIndex) {
        gaps.add(cursor..maxIndex)
    }

    val chunks = mutableListOf<LongRange>()
    for (gap in gaps) {
        var pos = gap.first
        while (pos <= gap.last) {
            val end = minOf(pos + chunkSize - 1L, gap.last)
            chunks.add(pos..end)
            pos = end + 1L
        }
    }
    return chunks
}

internal fun parseTotalLengthFromContentRange(headerValue: String?): Long? {
    if (headerValue.isNullOrBlank()) return null
    val slashIdx = headerValue.lastIndexOf('/')
    if (slashIdx < 0 || slashIdx + 1 >= headerValue.length) return null
    val totalStr = headerValue.substring(slashIdx + 1).trim()
    if (totalStr == "*") return null
    return totalStr.toLongOrNull()?.takeIf { it > 0L }
}

class YoutubeChunkedDownloaderFactory(
    private val context: Context,
    private val downloadCache: Cache,
    private val streamingCacheProvider: () -> Cache?,
    private val upstreamHttpFactory: HttpDataSource.Factory,
) : DownloaderFactory {
    private val appContext = context.applicationContext
    private val youtubeHttpFactory = YoutubeHttpDataSourceFactory(
        rnParameterEnabled = true,
        upstreamFactory = upstreamHttpFactory,
    )

    override fun createDownloader(request: DownloadRequest): Downloader =
        YoutubeChunkedDownloader(
            appContext = appContext,
            request = request,
            downloadCache = downloadCache,
            streamingCacheProvider = streamingCacheProvider,
            youtubeHttpFactory = youtubeHttpFactory,
        )
}

class YoutubeChunkedDownloader(
    private val appContext: Context,
    private val request: DownloadRequest,
    private val downloadCache: Cache,
    private val streamingCacheProvider: () -> Cache?,
    private val youtubeHttpFactory: YoutubeHttpDataSourceFactory,
) : Downloader {

    private val isCanceled = AtomicBoolean(false)
    private val activeSources: MutableSet<DataSource> =
        Collections.newSetFromMap(IdentityHashMap())
    private val currentThread = AtomicReference<Thread?>()

    @Throws(IOException::class, InterruptedException::class)
    override fun download(progressListener: Downloader.ProgressListener?) {
        currentThread.set(Thread.currentThread())
        try {
            if (isCanceled.get() || Thread.interrupted()) throw InterruptedException()

            val mediaId = extractYouTubeVideoId(request.customCacheKey ?: request.id)
                ?: extractYouTubeVideoId(request.uri.toString())
                ?: throw VideoIdMismatchException("Invalid YouTube video ID: ${request.id}")

            val preference = OfflineDownloadStore.parseDownloadPreference(
                request.uri,
                appContext.preferences,
            )

            // Resolve URL & content length (hits ResolvedStreamCache first)
            val resolvedUriRef = AtomicReference<Uri>()
            var knownContentLength = resolveStreamAndLength(
                mediaId = mediaId,
                preference = preference,
                outUri = resolvedUriRef,
            )

            // Check existing cached spans in downloadCache
            val cachedRanges = cachedRangesIn(downloadCache, mediaId).toMutableList()
            var bytesInDownloadCache = cachedRanges.sumOf { it.last - it.first + 1L }

            // Reuse any contiguous spans already present in streaming playback cache
            val streamingCache = streamingCacheProvider()
            if (streamingCache != null && streamingCache !== downloadCache) {
                val streamCopied = copyAvailableFromStreamingCache(
                    mediaId = mediaId,
                    streamingCache = streamingCache,
                    knownContentLength = knownContentLength,
                    progressListener = progressListener,
                    alreadyCachedBytes = bytesInDownloadCache,
                )
                bytesInDownloadCache = streamCopied.bytesInDownloadCache
                if (streamCopied.discoveredContentLength != null && knownContentLength <= 0L) {
                    knownContentLength = streamCopied.discoveredContentLength
                }
            }

            if (knownContentLength > 0L) {
                recordContentLength(mediaId, knownContentLength)
                val updatedCached = cachedRangesIn(downloadCache, mediaId)
                bytesInDownloadCache = updatedCached.sumOf { it.last - it.first + 1L }
                if (bytesInDownloadCache >= knownContentLength) {
                    emitProgress(progressListener, knownContentLength, knownContentLength)
                    return
                }

                val missingChunks = planMissingRanges(
                    totalLength = knownContentLength,
                    cachedRanges = updatedCached,
                    chunkSize = CHUNK_SIZE_BYTES,
                )
                downloadChunksWithPrefetch(
                    mediaId = mediaId,
                    preference = preference,
                    resolvedUriRef = resolvedUriRef,
                    totalLength = knownContentLength,
                    chunks = missingChunks,
                    initialBytesDownloaded = bytesInDownloadCache,
                    progressListener = progressListener,
                )
                return
            }

            // Fallback when contentLength is unknown: fetch chunk-by-chunk sequentially until EOF
            downloadUnknownLength(
                mediaId = mediaId,
                preference = preference,
                resolvedUriRef = resolvedUriRef,
                startOffset = bytesInDownloadCache,
                progressListener = progressListener,
            )
        } finally {
            closeAllActiveSources()
            currentThread.set(null)
        }
    }

    override fun cancel() {
        isCanceled.set(true)
        closeAllActiveSources()
        currentThread.get()?.interrupt()
    }

    override fun remove() {
        val mediaId = extractYouTubeVideoId(request.customCacheKey ?: request.id) ?: request.id
        runCatching { downloadCache.removeResource(mediaId) }
        ResolvedStreamCache.invalidate(mediaId)
    }

    private fun resolveStreamAndLength(
        mediaId: String,
        preference: AudioStreamPreference,
        outUri: AtomicReference<Uri>,
    ): Long {
        NewPipeExtractorClient.ensureInitialized(appContext)
        val resolved = NewPipeExtractorClient.resolveAudioStream(mediaId, preference)
        val progressiveAudio = resolved.audioStream?.takeIf {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val progressiveVideo = resolved.videoStream?.takeIf {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        val selectedUrl = progressiveAudio?.content
            ?: progressiveVideo?.content
            ?: throw UnsupportedDownloadStreamException(
                "Stream only available as DASH/HLS"
            )
        outUri.set(validateYoutubeStreamingUrl(selectedUrl).toUri())

        val declaredLength = progressiveAudio?.itagItem?.contentLength
            ?.takeIf { it > 0L }
            ?: C.LENGTH_UNSET.toLong()
        if (declaredLength > 0L) return declaredLength

        val cachedLength = downloadCache.getContentMetadata(mediaId)
            .get(androidx.media3.datasource.cache.ContentMetadata.KEY_CONTENT_LENGTH, C.LENGTH_UNSET.toLong())
        if (cachedLength > 0L) return cachedLength

        // Probe total length via a small byte-range request (falls back cleanly if server omits Content-Range)
        return probeContentLength(outUri.get())
    }

    private fun probeContentLength(uri: Uri): Long {
        checkCanceled()
        val dataSource = youtubeHttpFactory.createDataSource()
        trackSource(dataSource)
        return try {
            val spec = DataSpec.Builder()
                .setUri(uri)
                .setPosition(0L)
                .setLength(1L)
                .build()
            val openedLength = dataSource.open(spec)
            val contentRangeHeader = dataSource.responseHeaders.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
            parseTotalLengthFromContentRange(contentRangeHeader)
                ?: openedLength.takeIf { it > 1L }
                ?: C.LENGTH_UNSET.toLong()
        } catch (_: IOException) {
            C.LENGTH_UNSET.toLong()
        } finally {
            untrackAndClose(dataSource)
        }
    }

    private data class StreamCopyResult(
        val bytesInDownloadCache: Long,
        val discoveredContentLength: Long?,
    )

    private fun copyAvailableFromStreamingCache(
        mediaId: String,
        streamingCache: Cache,
        knownContentLength: Long,
        progressListener: Downloader.ProgressListener?,
        alreadyCachedBytes: Long,
    ): StreamCopyResult {
        val streamLength = streamingCache.getContentMetadata(mediaId)
            .get(androidx.media3.datasource.cache.ContentMetadata.KEY_CONTENT_LENGTH, C.LENGTH_UNSET.toLong())
            .takeIf { it > 0L }
        val effectiveTotal = if (knownContentLength > 0L) knownContentLength else streamLength ?: C.LENGTH_UNSET.toLong()

        val streamCachedSpans = cachedRangesIn(streamingCache, mediaId)
        if (streamCachedSpans.isEmpty()) {
            return StreamCopyResult(alreadyCachedBytes, streamLength)
        }

        val downloadCachedSpans = cachedRangesIn(downloadCache, mediaId)
        val missingFromDownload = if (effectiveTotal > 0L) {
            planMissingRanges(effectiveTotal, downloadCachedSpans, CHUNK_SIZE_BYTES)
        } else {
            emptyList()
        }

        val rangesToCopy = if (missingFromDownload.isNotEmpty()) {
            intersectRanges(missingFromDownload, streamCachedSpans)
        } else if (effectiveTotal <= 0L) {
            streamCachedSpans
        } else {
            emptyList()
        }

        if (rangesToCopy.isEmpty()) {
            return StreamCopyResult(alreadyCachedBytes, streamLength)
        }

        val readSource = CacheDataSource.Factory()
            .setCache(streamingCache)
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
            .createDataSource()
        val sink = CacheDataSink(downloadCache, CacheDataSink.DEFAULT_FRAGMENT_SIZE)
        var totalBytes = alreadyCachedBytes
        val buffer = ByteArray(COPY_BUFFER_SIZE)

        var hadError = false
        for (range in rangesToCopy) {
            if (hadError) break
            checkCanceled()
            var pos = range.first
            while (pos <= range.last) {
                checkCanceled()
                val remaining = range.last - pos + 1L
                val span = downloadCache.startReadWrite(mediaId, pos, remaining)
                if (span.isCached) {
                    val skip = if (span.length > 0L) {
                        minOf(remaining, span.position + span.length - pos)
                    } else {
                        1L
                    }.coerceAtLeast(1L)
                    pos += skip
                    continue
                }
                val writableLength = if (span.length == C.LENGTH_UNSET.toLong() || span.length <= 0L) {
                    remaining
                } else {
                    minOf(remaining, span.position + span.length - pos)
                }.coerceAtLeast(1L)
                val spec = DataSpec.Builder()
                    .setUri(request.uri)
                    .setKey(mediaId)
                    .setPosition(pos)
                    .setLength(writableLength)
                    .build()
                var copiedForSpan = 0L
                var reachedEof = false
                try {
                    readSource.open(spec)
                    var sinkOpened = false
                    var writeFailed = false
                    try {
                        while (copiedForSpan < writableLength) {
                            checkCanceled()
                            val toRead = minOf(buffer.size.toLong(), writableLength - copiedForSpan).toInt()
                            val read = readSource.read(buffer, 0, toRead)
                            if (read == C.RESULT_END_OF_INPUT) {
                                reachedEof = true
                                break
                            }
                            if (read > 0) {
                                if (!sinkOpened) {
                                    sink.open(spec)
                                    sinkOpened = true
                                }
                                sink.write(buffer, 0, read)
                                copiedForSpan += read
                                totalBytes += read
                                emitProgress(progressListener, effectiveTotal, totalBytes)
                            }
                        }
                    } catch (error: Throwable) {
                        writeFailed = true
                        throw error
                    } finally {
                        if (sinkOpened) {
                            if (writeFailed) {
                                runCatching { sink.close() }
                            } else {
                                sink.close()
                            }
                        }
                    }
                } catch (error: IOException) {
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "Skipping partial streaming-cache copy for $mediaId", error)
                    }
                    hadError = true
                    break
                } finally {
                    runCatching { readSource.close() }
                    downloadCache.releaseHoleSpan(span)
                }
                if (reachedEof) break
                pos += copiedForSpan.coerceAtLeast(1L)
            }
        }

        return StreamCopyResult(totalBytes, streamLength)
    }

    private fun downloadChunksWithPrefetch(
        mediaId: String,
        preference: AudioStreamPreference,
        resolvedUriRef: AtomicReference<Uri>,
        totalLength: Long,
        chunks: List<LongRange>,
        initialBytesDownloaded: Long,
        progressListener: Downloader.ProgressListener?,
    ) {
        if (chunks.isEmpty()) return

        val bytesDownloaded = AtomicLong(initialBytesDownloaded)
        val hasRefreshedUrl = AtomicBoolean(false)
        val sink = CacheDataSink(downloadCache, CacheDataSink.DEFAULT_FRAGMENT_SIZE)
        val pending = ArrayDeque<Pair<LongRange, Future<ByteArray>>>()
        val iterator = chunks.iterator()

        fun submitNext() {
            if (!iterator.hasNext() || isCanceled.get()) return
            val chunk = iterator.next()
            val future = CHUNK_EXECUTOR.submit(Callable {
                fetchChunkWithRetries(
                    mediaId = mediaId,
                    preference = preference,
                    resolvedUriRef = resolvedUriRef,
                    hasRefreshedUrl = hasRefreshedUrl,
                    range = chunk,
                )
            })
            pending.addLast(chunk to future)
        }

        try {
            repeat(MAX_CONCURRENT_CHUNKS) { submitNext() }

            while (pending.isNotEmpty()) {
                checkCanceled()
                val (chunk, future) = pending.removeFirst()
                val bytes = try {
                    future.get()
                } catch (error: java.util.concurrent.ExecutionException) {
                    val cause = error.cause
                    when (cause) {
                        is InterruptedException -> throw cause
                        is IOException -> throw cause
                        else -> throw IOException("Chunk download failed", cause ?: error)
                    }
                }

                // Start fetching the next chunk while we flush this buffer to disk
                submitNext()

                checkCanceled()
                writeBytesToCache(
                    sink = sink,
                    mediaId = mediaId,
                    startPosition = chunk.first,
                    bytes = bytes,
                )

                val current = bytesDownloaded.addAndGet(bytes.size.toLong()).coerceAtMost(totalLength)
                emitProgress(progressListener, totalLength, current)
            }
        } finally {
            while (pending.isNotEmpty()) {
                pending.removeFirst().second.cancel(true)
            }
        }
    }

    private fun downloadUnknownLength(
        mediaId: String,
        preference: AudioStreamPreference,
        resolvedUriRef: AtomicReference<Uri>,
        startOffset: Long,
        progressListener: Downloader.ProgressListener?,
    ) {
        val hasRefreshedUrl = AtomicBoolean(false)
        val sink = CacheDataSink(downloadCache, CacheDataSink.DEFAULT_FRAGMENT_SIZE)
        var offset = startOffset
        var totalLength = C.LENGTH_UNSET.toLong()

        while (true) {
            checkCanceled()
            val end = offset + CHUNK_SIZE_BYTES - 1L
            val result = fetchChunkOrEof(
                mediaId = mediaId,
                preference = preference,
                resolvedUriRef = resolvedUriRef,
                hasRefreshedUrl = hasRefreshedUrl,
                range = offset..end,
            )
            if (result.discoveredTotalLength != null && result.discoveredTotalLength > 0L) {
                totalLength = result.discoveredTotalLength
                recordContentLength(mediaId, totalLength)
            }
            if (result.bytes.isEmpty()) break

            writeBytesToCache(
                sink = sink,
                mediaId = mediaId,
                startPosition = offset,
                bytes = result.bytes,
            )
            offset += result.bytes.size
            emitProgress(progressListener, totalLength, offset)

            if (totalLength > 0L && offset >= totalLength) break
            if (result.bytes.size.toLong() < CHUNK_SIZE_BYTES && result.eofReached) break
        }
    }

    private data class FetchedUnknownChunk(
        val bytes: ByteArray,
        val discoveredTotalLength: Long?,
        val eofReached: Boolean,
    )

    private fun fetchChunkWithRetries(
        mediaId: String,
        preference: AudioStreamPreference,
        resolvedUriRef: AtomicReference<Uri>,
        hasRefreshedUrl: AtomicBoolean,
        range: LongRange,
    ): ByteArray = fetchChunkOrEof(
        mediaId = mediaId,
        preference = preference,
        resolvedUriRef = resolvedUriRef,
        hasRefreshedUrl = hasRefreshedUrl,
        range = range,
    ).bytes

    private fun fetchChunkOrEof(
        mediaId: String,
        preference: AudioStreamPreference,
        resolvedUriRef: AtomicReference<Uri>,
        hasRefreshedUrl: AtomicBoolean,
        range: LongRange,
    ): FetchedUnknownChunk {
        var attempt = 0
        while (true) {
            checkCanceled()
            val uri = resolvedUriRef.get()
            val expectedLength = range.last - range.first + 1L
            val dataSource = youtubeHttpFactory.createDataSource()
            trackSource(dataSource)
            try {
                val spec = DataSpec.Builder()
                    .setUri(uri)
                    .setPosition(range.first)
                    .setLength(expectedLength)
                    .build()
                val opened = dataSource.open(spec)
                val contentRangeHeader = dataSource.responseHeaders.entries
                    .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                    ?.value
                    ?.firstOrNull()
                val discoveredTotal = parseTotalLengthFromContentRange(contentRangeHeader)
                    ?: if (range.first == 0L && opened > 0L && contentRangeHeader == null) opened else null

                val output = ByteArrayOutputStream(expectedLength.coerceAtMost(CHUNK_SIZE_BYTES).toInt())
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var totalRead = 0L
                var eof = false
                while (totalRead < expectedLength) {
                    checkCanceled()
                    val toRead = minOf(buffer.size.toLong(), expectedLength - totalRead).toInt()
                    val read = dataSource.read(buffer, 0, toRead)
                    if (read == C.RESULT_END_OF_INPUT) {
                        eof = true
                        break
                    }
                    if (read > 0) {
                        output.write(buffer, 0, read)
                        totalRead += read
                    }
                }
                return FetchedUnknownChunk(
                    bytes = output.toByteArray(),
                    discoveredTotalLength = discoveredTotal,
                    eofReached = eof,
                )
            } catch (error: InterruptedException) {
                throw error
            } catch (error: InterruptedIOException) {
                if (isCanceled.get() || Thread.currentThread().isInterrupted) {
                    throw InterruptedException()
                }
                if (attempt >= MAX_CHUNK_RETRIES) throw error
                sleepBackoff(attempt++)
            } catch (error: IOException) {
                if (isCanceled.get()) throw InterruptedException()
                val code = (error as? InvalidResponseCodeException)?.responseCode
                    ?: (error.cause as? InvalidResponseCodeException)?.responseCode

                if (code == 416) {
                    return FetchedUnknownChunk(ByteArray(0), null, eofReached = true)
                }

                if ((code == 403 || code == 404 || code == 410) && hasRefreshedUrl.compareAndSet(false, true)) {
                    ResolvedStreamCache.invalidate(mediaId)
                    resolveStreamAndLength(mediaId, preference, resolvedUriRef)
                    continue
                }

                if (error is UnsupportedDownloadStreamException || attempt >= MAX_CHUNK_RETRIES) {
                    throw error
                }
                sleepBackoff(attempt++)
            } finally {
                untrackAndClose(dataSource)
            }
        }
    }

    private fun writeBytesToCache(
        sink: CacheDataSink,
        mediaId: String,
        startPosition: Long,
        bytes: ByteArray,
    ) {
        if (bytes.isEmpty()) return
        var offset = 0
        while (offset < bytes.size) {
            checkCanceled()
            val position = startPosition + offset
            val remaining = (bytes.size - offset).toLong()
            val span = downloadCache.startReadWrite(mediaId, position, remaining)
            if (span.isCached) {
                val skip = if (span.length > 0L) {
                    minOf(remaining, span.position + span.length - position)
                } else {
                    1L
                }.coerceAtLeast(1L)
                offset += skip.toInt()
                continue
            }
            val writableLength = if (span.length == C.LENGTH_UNSET.toLong() || span.length <= 0L) {
                remaining
            } else {
                minOf(remaining, span.position + span.length - position)
            }.coerceAtLeast(1L)
            val writeCount = writableLength.toInt().coerceAtMost(bytes.size - offset)
            val writeSpec = DataSpec.Builder()
                .setUri(request.uri)
                .setKey(mediaId)
                .setPosition(position)
                .setLength(writeCount.toLong())
                .build()
            var sinkOpened = false
            var writeFailed = false
            try {
                sink.open(writeSpec)
                sinkOpened = true
                sink.write(bytes, offset, writeCount)
            } catch (error: Throwable) {
                writeFailed = true
                throw error
            } finally {
                if (sinkOpened) {
                    if (writeFailed) {
                        runCatching { sink.close() }
                    } else {
                        sink.close()
                    }
                }
                downloadCache.releaseHoleSpan(span)
            }
            offset += writeCount
        }
    }

    private fun recordContentLength(mediaId: String, totalLength: Long) {
        if (totalLength <= 0L) return
        val mutations = ContentMetadataMutations()
        ContentMetadataMutations.setContentLength(mutations, totalLength)
        runCatching { downloadCache.applyContentMetadataMutations(mediaId, mutations) }
    }

    private fun cachedRangesIn(cache: Cache, mediaId: String): List<LongRange> =
        cache.getCachedSpans(mediaId).mapNotNull { span ->
            if (!span.isCached || span.length <= 0L) null
            else span.position..(span.position + span.length - 1L)
        }

    private fun intersectRanges(targets: List<LongRange>, available: List<LongRange>): List<LongRange> {
        val result = mutableListOf<LongRange>()
        for (target in targets) {
            for (avail in available) {
                val start = maxOf(target.first, avail.first)
                val end = minOf(target.last, avail.last)
                if (start <= end) {
                    result.add(start..end)
                }
            }
        }
        return result
    }

    private fun emitProgress(
        listener: Downloader.ProgressListener?,
        contentLength: Long,
        bytesDownloaded: Long,
    ) {
        if (listener == null) return
        val percent = if (contentLength > 0L) {
            ((bytesDownloaded.toDouble() / contentLength.toDouble()) * 100.0)
                .toFloat()
                .coerceIn(0f, 100f)
        } else {
            C.PERCENTAGE_UNSET.toFloat()
        }
        listener.onProgress(contentLength, bytesDownloaded, percent)
    }

    private fun sleepBackoff(attempt: Int) {
        val delayMs = when (attempt) {
            0 -> 400L
            1 -> 1_000L
            else -> 2_000L
        }
        Thread.sleep(delayMs)
    }

    private fun checkCanceled() {
        if (isCanceled.get() || Thread.interrupted()) {
            throw InterruptedException()
        }
    }

    private fun trackSource(source: DataSource) {
        synchronized(activeSources) {
            activeSources.add(source)
        }
    }

    private fun untrackAndClose(source: DataSource) {
        synchronized(activeSources) {
            activeSources.remove(source)
        }
        runCatching { source.close() }
    }

    private fun closeAllActiveSources() {
        val snapshot = synchronized(activeSources) {
            activeSources.toList().also { activeSources.clear() }
        }
        snapshot.forEach { runCatching { it.close() } }
    }

    private companion object {
        const val TAG = "YoutubeChunkedDownloader"
        const val CHUNK_SIZE_BYTES = 1L * 1024 * 1024 // 1 MB
        const val COPY_BUFFER_SIZE = 64 * 1024 // 64 KB
        const val MAX_CONCURRENT_CHUNKS = 2
        const val MAX_CHUNK_RETRIES = 3

        val CHUNK_EXECUTOR = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "yt-dl-chunk").apply { isDaemon = true }
        }
    }
}
