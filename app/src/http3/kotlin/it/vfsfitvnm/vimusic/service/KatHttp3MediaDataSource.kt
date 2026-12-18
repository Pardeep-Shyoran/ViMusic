@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@file:Suppress("TooGenericExceptionCaught")

package it.vfsfitvnm.vimusic.service

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.kathttp3.DnsResolver
import dev.kathttp3.KatHttp3Call
import dev.kathttp3.KatHttp3Client
import dev.kathttp3.KatHttp3ClientConfig
import dev.kathttp3.KatHttp3Header
import dev.kathttp3.KatHttp3Request
import dev.kathttp3.KatHttp3StreamEvent
import dev.kathttp3.ResolvedAddress
import it.vfsfitvnm.vimusic.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class KatHttp3MediaDataSource(
    private val clientFactory: () -> KatHttp3Client,
    private val clientInvalidator: ((KatHttp3Client) -> Unit)? = null,
    private val clientReleaser: (KatHttp3Client) -> Unit = {},
    private val addressFamilyFallback: ((String, Throwable) -> Boolean)? = null,
    private val fallbackFactory: HttpDataSource.Factory = DefaultHttpDataSource.Factory(),
    private val isHttp3Enabled: () -> Boolean = { BuildConfig.HTTP3_ENABLED },
) : BaseDataSource(true), HttpDataSource {
    private val sourceId = NEXT_SOURCE_ID.incrementAndGet()
    private val requestProperties = LinkedHashMap<String, String>()
    private var dataSpec: DataSpec? = null
    private var call: KatHttp3Call? = null
    private var collector: Job? = null
    private var activeAttempt: H3Attempt? = null
    @Volatile private var stream: StreamState? = null
    private var currentChunk: ByteArray? = null
    private var currentChunkOffset = 0
    private var fallback: HttpDataSource? = null
    private var responseCode = -1
    private var responseHeaders: Map<String, List<String>> = emptyMap()
    private var responseUri: Uri? = null
    private var opened = false
    private var bytesRemaining = C.LENGTH_UNSET.toLong()
    private var bytesRead = 0L
    private val h3Active = AtomicBoolean(false)

    override fun setRequestProperty(name: String, value: String) {
        requestProperties[name] = value
    }

    override fun clearRequestProperty(name: String) {
        requestProperties.remove(name)
    }

    override fun clearAllRequestProperties() {
        requestProperties.clear()
    }

    override fun getResponseCode(): Int = fallback?.responseCode ?: responseCode

    override fun getResponseHeaders(): Map<String, List<String>> =
        fallback?.responseHeaders ?: responseHeaders

    override fun getUri(): Uri? = fallback?.uri ?: responseUri

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        bytesRead = 0L
        transferInitializing(dataSpec)
        responseUri = dataSpec.uri
        try {
            if (!isHttp3Enabled() || !Http3OriginPolicy.shouldAttemptHttp3(dataSpec.uri.toString())) {
                return openFallback(dataSpec, null)
            }
            var lastError: IOException? = null
            for (attempt in 0 until H3_OPEN_ATTEMPTS) {
                val h3Attempt = H3Attempt(StreamState(), clientReleaser)
                val completion = CompletableDeferred<H3Attempt>()
                h3Attempt.openJob = STREAM_SCOPE.launch {
                    try {
                        val activeClient = clientFactory()
                        h3Attempt.client = activeClient
                        val activeCall = activeClient.executeStreaming(
                            KatHttp3Request(
                                method = dataSpec.methodString(),
                                url = dataSpec.uri.toString(),
                                headers = requestHeaders(dataSpec),
                                body = dataSpec.httpBody
                            )
                        )
                        h3Attempt.call = activeCall
                        h3Attempt.collector = STREAM_SCOPE.launch {
                            try {
                                activeCall.events.collect { event ->
                                    when (event) {
                                        is KatHttp3StreamEvent.Headers ->
                                            h3Attempt.state.onHeaders(event.status, event.headers)
                                        is KatHttp3StreamEvent.Body ->
                                            h3Attempt.state.onBody(event.bytes)
                                    }
                                }
                                h3Attempt.state.onComplete()
                            } catch (error: Throwable) {
                                if (!h3Attempt.state.isClosed) {
                                    h3Attempt.state.onFailure(IOException("HTTP/3 media stream failed", error))
                                }
                            } finally {
                                if (stream === h3Attempt.state) {
                                    releaseH3Transport()
                                }
                                h3Attempt.releaseClient()
                                if (activeAttempt === h3Attempt) activeAttempt = null
                            }
                        }
                        val headers = h3Attempt.state.awaitHeaders(HEADERS_WAIT_MILLIS)
                        h3Attempt.headers = headers
                        h3Attempt.responseError = headers?.let { validateRangeResponse(dataSpec, it) }
                        h3Attempt.hasFirstBody = headers != null && h3Attempt.responseError == null &&
                            (!requiresFirstBody(dataSpec, headers) ||
                                h3Attempt.state.awaitFirstBody(FIRST_BODY_WAIT_MILLIS))
                        completion.complete(h3Attempt)
                    } catch (error: Throwable) {
                        completion.completeExceptionally(error)
                    }
                }

                val result = try {
                    runBlocking {
                        withTimeout(H3_ATTEMPT_DEADLINE_MILLIS) { completion.await() }
                    }
                } catch (error: Exception) {
                    lastError = IOException("HTTP/3 media open watchdog timed out", error)
                    h3Attempt.cancel()
                    null
                }

                val headers = result?.headers
                if (headers != null && result.responseError == null && result.hasFirstBody) {
                    stream = h3Attempt.state
                    call = h3Attempt.call
                    collector = h3Attempt.collector
                    activeAttempt = h3Attempt
                    responseCode = headers.status
                    responseHeaders = headers.headers.groupBy(KatHttp3Header::name, KatHttp3Header::value)
                    Http3OriginPolicy.recordHttp3Response(
                        dataSpec.uri.toString(),
                        headers.status,
                        headers.headers.map { it.name to it.value }
                    )
                    bytesRemaining = requestedLength(dataSpec)
                    opened = true
                    transferStarted(dataSpec)
                    markH3TransportActive()
                    if (h3Attempt.state.isTerminal) {
                        releaseH3Transport()
                    }
                    return contentLength(dataSpec)
                }

                lastError = h3Attempt.responseError ?: h3Attempt.state.failure ?: lastError ?: when {
                    headers == null -> IOException("HTTP/3 headers timed out")
                    headers.status !in 200..299 -> IOException("HTTP/3 returned ${headers.status}")
                    else -> IOException("HTTP/3 response body timed out")
                }
                h3Attempt.cancel()
                if (attempt + 1 < H3_OPEN_ATTEMPTS) {
                    val switchedFamily = lastError.isNetworkUnreachable() &&
                        addressFamilyFallback?.invoke(dataSpec.uri.toString(), lastError) == true
                    if (switchedFamily || lastError.isHttp3TransportFailure()) {
                        clientInvalidator?.let { invalidator -> h3Attempt.client?.let(invalidator) }
                    }
                    if (!switchedFamily) break
                    Thread.sleep(H3_OPEN_RETRY_BACKOFF_MILLIS)
                }
            }
            val failure = checkNotNull(lastError) {
                "HTTP/3 media open attempts exhausted without an error"
            }
            Http3OriginPolicy.recordHttp3Failure(dataSpec.uri.toString(), failure)
            return openFallback(dataSpec, failure)
        } catch (error: Throwable) {
            stopStreaming()
            if (error is HttpDataSource.InvalidResponseCodeException) throw error
            val ioError = error as? IOException ?: IOException("Unable to open HTTP/3 media stream", error)
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                ioError,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        fallback?.let { return readFallback(it, buffer, offset, length) }
        if (bytesRemaining == 0L) {
            stopStreaming()
            return C.RESULT_END_OF_INPUT
        }
        if (dataSpec == null) throw IOException("DataSource is not open")
        val state = stream ?: return C.RESULT_END_OF_INPUT
        while (true) {
            val activeChunk = currentChunk
            if (activeChunk != null && currentChunkOffset < activeChunk.size) {
                val count = readCurrentChunk(activeChunk, buffer, offset, length)
                if (currentChunkOffset == activeChunk.size) {
                    currentChunk = null
                    currentChunkOffset = 0
                }
                return count
            }
            when (val next = state.take()) {
                is StreamItem.Body -> {
                    currentChunk = next.bytes
                    currentChunkOffset = 0
                }
                StreamItem.End -> {
                    if (bytesRemaining > 0L) {
                        return resumeWithFallback(
                            failure = IncompleteHttp3ResponseException(
                                "HTTP/3 response ended with $bytesRemaining bytes remaining"
                            ),
                            buffer = buffer,
                            offset = offset,
                            length = length
                        )
                    }
                    return C.RESULT_END_OF_INPUT
                }
                is StreamItem.Failure -> return resumeWithFallback(
                    failure = next.error,
                    buffer = buffer,
                    offset = offset,
                    length = length
                )
            }
        }
    }

    private fun readCurrentChunk(chunk: ByteArray, buffer: ByteArray, offset: Int, length: Int): Int {
        val requestedLength = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }
        val count = minOf(requestedLength, chunk.size - currentChunkOffset)
        chunk.copyInto(buffer, offset, currentChunkOffset, currentChunkOffset + count)
        currentChunkOffset += count
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= count
        bytesRead += count
        bytesTransferred(count)
        return count
    }

    private fun resumeWithFallback(
        failure: IOException,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val originalSpec = dataSpec ?: throw IOException("DataSource is not open", failure)
        val resumeSpec = originalSpec.subrange(bytesRead)
        Log.i(
            TAG,
            "source=$sourceId HTTP/3 read failed after $bytesRead bytes; resuming over TCP at ${resumeSpec.position}"
        )
        Http3OriginPolicy.recordHttp3Failure(originalSpec.uri.toString(), failure)
        stopStreaming()

        val source = fallbackFactory.createDataSource().also { fallbackSource ->
            requestProperties.forEach(fallbackSource::setRequestProperty)
        }
        try {
            source.open(resumeSpec)
            Http3OriginPolicy.recordOriginResponse(
                originalSpec.uri.toString(),
                source.responseHeaders.flatMap { (name, values) -> values.map { name to it } }
            )
            fallback = source
            return readFallback(source, buffer, offset, length)
        } catch (fallbackFailure: Throwable) {
            try {
                source.close()
            } catch (closeError: Throwable) {
                Log.w(TAG, "Failed to close fallback source", closeError)
            }
            fallbackFailure.addSuppressed(failure)
            if (fallbackFailure is HttpDataSource.InvalidResponseCodeException) {
                throw fallbackFailure
            }
            val ioError = fallbackFailure as? IOException
                ?: IOException("Unable to resume HTTP media stream", fallbackFailure)
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                ioError,
                resumeSpec,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }
    }

    private fun readFallback(
        source: HttpDataSource,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = source.read(buffer, offset, length).also { count ->
        if (count > 0) {
            bytesRead += count
            bytesTransferred(count)
        }
    }

    override fun close() {
        var closeError: Throwable? = null
        try {
            stopStreaming()
            fallback?.close()
        } catch (error: Throwable) {
            closeError = error
        } finally {
            fallback = null
            responseCode = -1
            responseHeaders = emptyMap()
            responseUri = null
            dataSpec = null
            bytesRemaining = C.LENGTH_UNSET.toLong()
            bytesRead = 0L
            currentChunk = null
            currentChunkOffset = 0
            if (opened) {
                opened = false
                transferEnded()
            }
        }
        closeError?.let { error ->
            throw error as? IOException ?: IOException("Failed to close data source", error)
        }
    }

    private fun openFallback(dataSpec: DataSpec, error: IOException?): Long {
        if (error != null) {
            val detail = if (BuildConfig.DEBUG) {
                "${dataSpec.uri}"
            } else {
                "host=${dataSpec.uri.host} error=${error::class.java.simpleName}"
            }
            Log.i(TAG, "HTTP/3 media unavailable; using standard HTTP fallback: $detail")
        }
        stopStreaming()
        val source = fallbackFactory.createDataSource().also { fallbackSource ->
            requestProperties.forEach(fallbackSource::setRequestProperty)
        }
        return try {
            val length = source.open(dataSpec)
            Http3OriginPolicy.recordOriginResponse(
                dataSpec.uri.toString(),
                source.responseHeaders.flatMap { (name, values) -> values.map { name to it } }
            )
            fallback = source
            opened = true
            transferStarted(dataSpec)
            length
        } catch (failure: Throwable) {
            try {
                source.close()
            } catch (closeError: Throwable) {
                Log.w(TAG, "Failed to close fallback source", closeError)
            }
            throw failure
        }
    }

    private fun stopStreaming() {
        stream?.close()
        collector?.cancel()
        collector = null
        try {
            call?.cancel()
        } catch (error: Throwable) {
            Log.w(TAG, "Failed to cancel HTTP/3 call", error)
        }
        call = null
        activeAttempt?.releaseClient()
        activeAttempt = null
        stream = null
        releaseH3Transport()
        currentChunk = null
        currentChunkOffset = 0
        bytesRemaining = C.LENGTH_UNSET.toLong()
    }

    private fun markH3TransportActive() {
        if (h3Active.compareAndSet(false, true)) {
            ACTIVE_H3_SOURCES.incrementAndGet()
        }
    }

    private fun releaseH3Transport() {
        if (h3Active.compareAndSet(true, false)) {
            ACTIVE_H3_SOURCES.decrementAndGet()
        }
    }

    private fun validateRangeResponse(dataSpec: DataSpec, headers: Headers): IOException? {
        if (headers.status !in 200..299) return IOException("HTTP/3 returned ${headers.status}")
        if (headers.status == HTTP_PARTIAL_CONTENT) {
            val contentRange = headers.headers
                .firstOrNull { it.name.equals(CONTENT_RANGE_HEADER, ignoreCase = true) }
                ?.value
                ?: return IOException("HTTP/3 206 response has no Content-Range")
            val responseStart = CONTENT_RANGE_PATTERN.matchEntire(contentRange)
                ?.groupValues
                ?.get(1)
                ?.toLongOrNull()
                ?: return IOException("Invalid HTTP/3 Content-Range: $contentRange")
            return if (responseStart == dataSpec.position) {
                null
            } else {
                IOException("HTTP/3 Content-Range starts at $responseStart, expected ${dataSpec.position}")
            }
        }
        if (dataSpec.position != 0L) {
            return IOException("HTTP/3 ignored Range position=${dataSpec.position}: status=${headers.status}")
        }
        return null
    }

    private fun requestHeaders(dataSpec: DataSpec): List<KatHttp3Header> = sanitizeHttp3Headers(
        headers = (requestProperties + dataSpec.httpRequestHeaders).asSequence().map { it.key to it.value }.asIterable(),
        defaultAcceptEncoding = "identity",
        contentLength = dataSpec.httpBody?.size?.toLong()
    ).toMutableList().apply {
        if ((dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) &&
            none { it.name == "range" }
        ) {
            val rangeEnd = dataSpec.length
                .takeIf { it != C.LENGTH_UNSET.toLong() }
                ?.let { dataSpec.position + it - 1 }
            add(KatHttp3Header("range", "bytes=${dataSpec.position}-${rangeEnd ?: ""}"))
        }
    }

    private fun DataSpec.methodString(): String = when (httpMethod) {
        DataSpec.HTTP_METHOD_POST -> "POST"
        DataSpec.HTTP_METHOD_HEAD -> "HEAD"
        else -> "GET"
    }

    private fun contentLength(dataSpec: DataSpec): Long {
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) return dataSpec.length
        return responseHeaders.entries.firstOrNull { it.key.equals("content-length", ignoreCase = true) }
            ?.value?.firstOrNull()?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
    }

    private fun requestedLength(dataSpec: DataSpec): Long =
        dataSpec.length.takeIf { it != C.LENGTH_UNSET.toLong() } ?: contentLength(dataSpec)

    private fun requiresFirstBody(dataSpec: DataSpec, headers: Headers): Boolean {
        if (dataSpec.httpMethod == DataSpec.HTTP_METHOD_HEAD || dataSpec.length == 0L) return false
        if (headers.status == HTTP_NO_CONTENT || headers.status == HTTP_NOT_MODIFIED) return false
        return headers.headers
            .firstOrNull { it.name.equals(CONTENT_LENGTH_HEADER, ignoreCase = true) }
            ?.value
            ?.toLongOrNull() != 0L
    }

    class Factory(
        context: Context,
        private val isHttp3Enabled: () -> Boolean = { BuildConfig.HTTP3_ENABLED },
    ) : HttpDataSource.Factory {
        private val applicationContext = context.applicationContext
        private var defaultRequestProperties: Map<String, String> = emptyMap()

        override fun createDataSource(): HttpDataSource = KatHttp3MediaDataSource(
            clientFactory = { KatHttp3PlaybackClient.acquire(applicationContext) },
            clientInvalidator = KatHttp3PlaybackClient::invalidate,
            clientReleaser = KatHttp3PlaybackClient::release,
            addressFamilyFallback = KatHttp3PlaybackClient::switchAddressFamily,
            fallbackFactory = KatHttp3PlaybackClient.fallbackFactory,
            isHttp3Enabled = isHttp3Enabled
        ).also { source -> defaultRequestProperties.forEach(source::setRequestProperty) }

        override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): Factory = apply {
            this.defaultRequestProperties = Collections.unmodifiableMap(LinkedHashMap(defaultRequestProperties))
        }
    }

    internal class StreamState {
        private val headers = CompletableDeferred<Headers>()
        private val firstBody = CompletableDeferred<Unit>()
        private val items = Channel<StreamItem>(capacity = 1)
        @Volatile var failure: IOException? = null
            private set
        @Volatile var isClosed = false
            private set
        @Volatile var isTerminal = false
            private set

        fun onHeaders(status: Int, headers: List<KatHttp3Header>) {
            this.headers.complete(Headers(status, headers))
        }

        suspend fun onBody(bytes: ByteArray) {
            if (isClosed || bytes.isEmpty()) return
            firstBody.complete(Unit)
            withTimeout(STREAM_DELIVERY_STALL_MILLIS) {
                items.send(StreamItem.Body(bytes))
            }
        }

        fun onComplete() {
            isTerminal = true
            if (!isClosed) items.close()
        }

        fun onFailure(error: IOException) {
            if (isClosed) return
            isTerminal = true
            failure = error
            headers.completeExceptionally(error)
            firstBody.completeExceptionally(error)
            items.close(error)
        }

        fun awaitHeaders(timeoutMillis: Long): Headers? = try {
            runBlocking { withTimeout(timeoutMillis) { headers.await() } }
        } catch (error: Exception) {
            failure = failure ?: IOException("HTTP/3 headers unavailable", error)
            null
        }

        fun awaitFirstBody(timeoutMillis: Long): Boolean = try {
            runBlocking { withTimeout(timeoutMillis) { firstBody.await() } }
            failure == null
        } catch (error: Exception) {
            failure = failure ?: IOException("HTTP/3 body unavailable", error)
            false
        }

        fun take(): StreamItem = runBlocking {
            val result = items.receiveCatching()
            result.getOrNull()
                ?: result.exceptionOrNull()?.let { error ->
                    StreamItem.Failure(error as? IOException ?: IOException("HTTP/3 media stream failed", error))
                }
                ?: StreamItem.End
        }

        fun close() {
            isClosed = true
            isTerminal = true
            val closedError = IOException("HTTP/3 stream closed")
            headers.completeExceptionally(closedError)
            firstBody.completeExceptionally(closedError)
            items.close()
        }
    }

    internal data class Headers(val status: Int, val headers: List<KatHttp3Header>)

    private class H3Attempt(
        val state: StreamState,
        private val clientReleaser: (KatHttp3Client) -> Unit,
    ) {
        @Volatile var call: KatHttp3Call? = null
        @Volatile var client: KatHttp3Client? = null
        @Volatile var collector: Job? = null
        @Volatile var openJob: Job? = null
        @Volatile var headers: Headers? = null
        @Volatile var hasFirstBody: Boolean = false
        @Volatile var responseError: IOException? = null
        private val clientReleased = AtomicBoolean(false)

        fun cancel() {
            state.close()
            collector?.cancel()
            try {
                call?.cancel()
            } catch (error: Throwable) {
                Log.w(TAG, "Failed to cancel HTTP/3 attempt call", error)
            }
            openJob?.cancel()
            releaseClient()
        }

        fun releaseClient() {
            val activeClient = client ?: return
            if (clientReleased.compareAndSet(false, true)) clientReleaser(activeClient)
        }
    }

    internal sealed interface StreamItem {
        data class Body(val bytes: ByteArray) : StreamItem
        data class Failure(val error: IOException) : StreamItem
        data object End : StreamItem
    }

    private companion object {
        const val TAG = "KatHttp3Media"
        const val H3_OPEN_ATTEMPTS = 2
        const val H3_OPEN_RETRY_BACKOFF_MILLIS = 100L
        const val H3_ATTEMPT_DEADLINE_MILLIS = 6_000L
        const val HEADERS_WAIT_MILLIS = 3_500L
        const val FIRST_BODY_WAIT_MILLIS = 2_500L
        const val STREAM_DELIVERY_STALL_MILLIS = 35_000L
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_NO_CONTENT = 204
        const val HTTP_NOT_MODIFIED = 304
        const val CONTENT_RANGE_HEADER = "content-range"
        const val CONTENT_LENGTH_HEADER = "content-length"
        val CONTENT_RANGE_PATTERN = Regex("bytes\\s+(\\d+)-\\d+/(?:\\d+|\\*)", RegexOption.IGNORE_CASE)
        val NEXT_SOURCE_ID = AtomicLong()
        val ACTIVE_H3_SOURCES = AtomicLong()
        val STREAM_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

internal object KatHttp3PlaybackClient {
    private data class ClientGeneration(
        val client: KatHttp3Client,
        val activeCalls: AtomicInteger = AtomicInteger(),
        var retired: Boolean = false,
    )

    private var current: ClientGeneration? = null
    private val generations = IdentityHashMap<KatHttp3Client, ClientGeneration>()
    private val resolver = AddressFamilyFallbackDnsResolver()
    private val fallbackClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(2, TimeUnit.HOURS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(YoutubeRedirectValidationInterceptor())
        .dns(resolver::lookup)
        .build()

    val fallbackFactory: HttpDataSource.Factory = OkHttpDataSource.Factory(fallbackClient)

    fun acquire(context: Context): KatHttp3Client = synchronized(this) {
        val generation = current ?: ClientGeneration(create(context.applicationContext)).also {
            current = it
            generations[it.client] = it
        }
        generation.activeCalls.incrementAndGet()
        generation.client
    }

    fun release(client: KatHttp3Client) {
        val closeClient = synchronized(this) {
            val generation = generations[client] ?: return@synchronized null
            if (generation.activeCalls.decrementAndGet() < 0) {
                generation.activeCalls.set(0)
            }
            closeRetiredIfIdleLocked(generation)
        }
        try {
            closeClient?.close()
        } catch (error: Throwable) {
            Log.w("KatHttp3Playback", "Failed to close retired HTTP/3 client", error)
        }
    }

    fun invalidate(expected: KatHttp3Client) {
        val closeClient = synchronized(this) {
            val generation = generations[expected]
            if (generation == null || generation.retired) {
                null
            } else {
                generation.retired = true
                if (current === generation) current = null
                closeRetiredIfIdleLocked(generation)
            }
        }
        try {
            closeClient?.close()
        } catch (error: Throwable) {
            Log.w("KatHttp3Playback", "Failed to close invalidated HTTP/3 client", error)
        }
    }

    fun switchAddressFamily(url: String, failure: Throwable): Boolean {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return false
        return runCatching { resolver.switchFamily(host, failure.unreachableAddressFamily()) }
            .getOrDefault(false)
    }

    private fun closeRetiredIfIdleLocked(generation: ClientGeneration): KatHttp3Client? {
        if (!generation.retired || generation.activeCalls.get() != 0) return null
        generations.remove(generation.client)
        return generation.client
    }

    private fun create(context: Context): KatHttp3Client = KatHttp3Client(
        config = KatHttp3ClientConfig(
            connectTimeoutMillis = 4_000,
            requestTimeoutMillis = 2 * 60 * 60 * 1_000L,
            handshakeTimeoutMillis = 4_000,
            responseHeadersTimeoutMillis = 6_000,
            readTimeoutMillis = 30_000,
            callTimeoutMillis = 2 * 60 * 60 * 1_000L,
            consumerStallTimeoutMillis = 30_000,
            maxActiveStreamsPerOrigin = 4,
            maxQueuedRequestsPerOrigin = 16,
            maxStreamingBufferedBodyBytes = 16L * 1024 * 1024,
            maxStreamingBufferedBytesPerStream = 16L * 1024 * 1024,
            maxStreamingBufferedBytesPerConnection = 32L * 1024 * 1024,
            enable0Rtt = true,
            insecureCert = false,
            resolver = resolver
        ),
        applicationContext = context
    )
}

internal class AddressFamilyFallbackDnsResolver(
    private val addressLookup: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
) : DnsResolver {
    enum class AddressFamily { Ipv4, Ipv6 }

    private data class HostState(
        var preferredFamily: AddressFamily,
        val addresses: MutableMap<AddressFamily, List<String>>,
    )

    private val states = mutableMapOf<String, HostState>()

    override fun resolve(host: String, port: Int): List<ResolvedAddress> {
        val platformAddresses = addressLookup(host).toList()
        return synchronized(states) {
            val state = updateHostStateLocked(host, platformAddresses) ?: return@synchronized emptyList()
            val preferred = state.addresses[state.preferredFamily].orEmpty()
            val fallback = if (preferred.isEmpty()) {
                state.addresses[state.preferredFamily.opposite()].orEmpty()
            } else {
                emptyList()
            }
            (preferred + fallback).map { ip ->
                ResolvedAddress(ip, port)
            }
        }
    }

    fun switchFamily(host: String, failedFamily: AddressFamily?): Boolean {
        val platformAddresses = addressLookup(host).toList()
        return synchronized(states) {
            val state = updateHostStateLocked(host, platformAddresses) ?: return@synchronized false
            val oppositeFamily = (failedFamily ?: state.preferredFamily).opposite()
            if (state.addresses[oppositeFamily].isNullOrEmpty()) {
                return@synchronized false
            }
            state.preferredFamily = oppositeFamily
            true
        }
    }

    fun lookup(host: String): List<InetAddress> {
        val platformAddresses = addressLookup(host).toList()
        val preferredFamily = synchronized(states) {
            updateHostStateLocked(host, platformAddresses)?.preferredFamily
        }
        val ordered = if (preferredFamily != null) {
            val (preferred, other) = platformAddresses.partition { it.addressFamily() == preferredFamily }
            preferred + other
        } else {
            platformAddresses
        }
        if (ordered.isEmpty()) throw UnknownHostException("No addresses for $host")
        return ordered
    }

    private fun updateHostStateLocked(host: String, platformAddresses: List<InetAddress>): HostState? {
        val currentAddresses = platformAddresses.byFamily()
        return states[host]?.also { cached ->
            currentAddresses.forEach { (family, addresses) ->
                if (addresses.isNotEmpty()) cached.addresses[family] = addresses
            }
        } ?: HostState(
            preferredFamily = platformAddresses.firstNotNullOfOrNull { it.addressFamily() }
                ?: return null,
            addresses = currentAddresses.toMutableMap()
        ).also { states[host] = it }
    }

    private fun List<InetAddress>.byFamily(): Map<AddressFamily, List<String>> =
        mapNotNull { address ->
            val family = address.addressFamily() ?: return@mapNotNull null
            val ip = address.hostAddress ?: return@mapNotNull null
            family to ip
        }.groupBy({ it.first }, { it.second })

    private fun AddressFamily.opposite(): AddressFamily = when (this) {
        AddressFamily.Ipv4 -> AddressFamily.Ipv6
        AddressFamily.Ipv6 -> AddressFamily.Ipv4
    }

    private fun InetAddress.addressFamily(): AddressFamily? = when (this) {
        is Inet4Address -> AddressFamily.Ipv4
        is Inet6Address -> AddressFamily.Ipv6
        else -> null
    }

    private companion object {
        const val HTTPS_PORT = 443
    }
}
