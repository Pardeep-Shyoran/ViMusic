@file:Suppress("TooGenericExceptionCaught")

package com.pardeepshyoran.vimusic.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dev.kathttp3.KatHttp3Client
import dev.kathttp3.KatHttp3ClientConfig
import dev.kathttp3.KatHttp3Exception
import dev.kathttp3.KatHttp3Header
import dev.kathttp3.KatHttp3Request
import dev.kathttp3.KatHttp3Response
import dev.kathttp3.KatHttp3RetryPolicy
import dev.kathttp3.PolicyRetryInterceptor
import dev.kathttp3.QuicTransportException
import dev.kathttp3.TlsHandshakeException
import dev.kathttp3.decodeContent
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.extractor.NewPipeDownloader
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.EOFException
import java.io.IOException
import java.math.BigInteger
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

@RequiresApi(Build.VERSION_CODES.O)
class KatHttp3Downloader(
    private val fallback: Downloader,
    applicationContext: Context? = null,
    private val isHttp3Enabled: () -> Boolean = { BuildConfig.HTTP3_ENABLED },
) : Downloader() {
    private val appContext = applicationContext?.applicationContext ?: applicationContext

    private val client by lazy {
        KatHttp3Client(
            config = KatHttp3ClientConfig(
                connectTimeoutMillis = 4_000,
                handshakeTimeoutMillis = 4_000,
                responseHeadersTimeoutMillis = 8_000,
                readTimeoutMillis = 10_000,
                callTimeoutMillis = 12_000,
                queueTimeoutMillis = 500,
                enable0Rtt = false,
                qlogEnabled = false,
                insecureCert = false,
                interceptors = listOf(
                    PolicyRetryInterceptor(
                        KatHttp3RetryPolicy(
                            maxAttempts = 1,
                            retryIdempotentMethods = true,
                            initialBackoffMillis = 250,
                            maxBackoffMillis = 1_000,
                        )
                    )
                )
            ),
            applicationContext = appContext
        )
    }

    override fun execute(request: Request): Response {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            !isHttp3Enabled() ||
            request.isVisitorIdRequest() ||
            !Http3OriginPolicy.shouldAttemptHttp3(request.url())
        ) {
            return executeStandard(request)
        }

        return try {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "HTTP/3 request ${request.httpMethod()} ${request.url()}")
            }
            val headers = requestHeaders(request)
            val katRequest = KatHttp3Request(
                method = request.httpMethod(),
                url = request.url(),
                headers = headers,
                body = request.dataToSend()
            )
            val rawResponse = runBlocking { client.execute(katRequest) }
            Http3OriginPolicy.recordHttp3Response(
                request.url(),
                rawResponse.status,
                rawResponse.headers.map { it.name to it.value }
            )
            if (rawResponse.status == HTTP_TOO_MANY_REQUESTS) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val decoded = try {
                rawResponse.decodeContent()
            } catch (decodeError: Exception) {
                throw IncompleteHttp3ResponseException("HTTP/3 response decode failed", decodeError)
            }
            if (decoded.status !in 200..299) {
                val target = if (BuildConfig.DEBUG) {
                    request.url()
                } else {
                    "host=${runCatching { Uri.parse(request.url()).host }.getOrNull()}"
                }
                Log.w(TAG, "HTTP/3 ${decoded.status} $target")
            }
            decoded.toNewPipeResponse(request.url())
        } catch (error: ReCaptchaException) {
            throw error
        } catch (error: Exception) {
            if (!error.isHttp3TransportFailure()) throw error
            Http3OriginPolicy.recordHttp3Failure(request.url(), error)
            val detail = if (BuildConfig.DEBUG) {
                request.url()
            } else {
                "host=${runCatching { Uri.parse(request.url()).host }.getOrNull()} error=${error::class.java.simpleName}"
            }
            Log.i(TAG, "HTTP/3 unavailable; falling back to standard downloader: $detail")
            executeStandard(request)
        }
    }

    private fun executeStandard(request: Request): Response = fallback.execute(request).also { response ->
        Http3OriginPolicy.recordOriginResponse(
            request.url(),
            response.responseHeaders().flatMap { (name, values) -> values.map { name to it } }
        )
    }

    private fun Request.isVisitorIdRequest(): Boolean =
        httpMethod().equals("POST", ignoreCase = true) &&
            url().substringBefore('?').endsWith("/visitor_id")

    private fun requestHeaders(request: Request): List<KatHttp3Header> {
        val headers = linkedMapOf(
            "user-agent" to mutableListOf(NewPipeDownloader.USER_AGENT),
            "accept-encoding" to mutableListOf("identity")
        )
        request.headers().forEach { (name, values) ->
            val normalizedName = name.lowercase(Locale.ROOT)
            if (normalizedName != "accept-encoding" && normalizedName != "content-length") {
                headers[normalizedName] = values.toMutableList()
            }
        }
        return sanitizeHttp3Headers(
            headers = headers.flatMap { (name, values) -> values.map { name to it } },
            contentLength = request.dataToSend()?.size?.toLong()
        )
    }

    private fun KatHttp3Response.toNewPipeResponse(requestUrl: String): Response =
        Response(
            status,
            "",
            headers.groupBy(KatHttp3Header::name, KatHttp3Header::value),
            body.decodeToString(),
            requestUrl
        )

    private companion object {
        const val TAG = "KatHttp3Downloader"
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}

internal class IncompleteHttp3ResponseException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

internal fun sanitizeHttp3Headers(
    headers: Iterable<Pair<String, String>>,
    defaultAcceptEncoding: String? = null,
    contentLength: Long? = null,
): List<KatHttp3Header> = buildList {
    headers.forEach { (name, value) ->
        val normalized = name.lowercase(Locale.ROOT)
        if (normalized in HTTP3_FORBIDDEN_REQUEST_HEADERS ||
            normalized == CONTENT_LENGTH_HEADER ||
            normalized.any { it <= ' ' || it == ':' } ||
            value.any { it == '\r' || it == '\n' }
        ) {
            return@forEach
        }
        add(KatHttp3Header(normalized, value))
    }
    if (defaultAcceptEncoding != null && none { it.name.equals(ACCEPT_ENCODING_HEADER, ignoreCase = true) }) {
        add(KatHttp3Header(ACCEPT_ENCODING_HEADER, defaultAcceptEncoding))
    }
    contentLength?.let { add(KatHttp3Header(CONTENT_LENGTH_HEADER, it.toString())) }
}

internal fun Throwable.isHttp3TransportFailure(): Boolean =
    isNetworkUnreachable() || generateSequence(this) { it.cause }
        .any { error ->
            error is TimeoutCancellationException ||
                error is IncompleteHttp3ResponseException ||
                error is ConnectException ||
                error is NoRouteToHostException ||
                error is SocketException ||
                error is SocketTimeoutException ||
                error is UnknownHostException ||
                error is EOFException ||
                error is KatHttp3Exception.RequestQueueTimeout ||
                error is KatHttp3Exception.RequestQueueFull ||
                error is KatHttp3Exception.Dns ||
                error is KatHttp3Exception.Timeout ||
                error is KatHttp3Exception.NetworkLost ||
                error is KatHttp3Exception.ConnectionWorkerLimit ||
                error is KatHttp3Exception.ConsumerStallTimeout ||
                error is KatHttp3Exception.Closed ||
                error is KatHttp3Exception.Native ||
                error is QuicTransportException ||
                error is TlsHandshakeException ||
                error.hasTransportFailureMessage()
        }

private fun Throwable.hasTransportFailureMessage(): Boolean {
    val msg = message ?: return false
    return msg.contains("ECONNREFUSED", ignoreCase = true) ||
        msg.contains("EHOSTUNREACH", ignoreCase = true) ||
        msg.contains("ECONNRESET", ignoreCase = true) ||
        msg.contains("Connection refused", ignoreCase = true) ||
        msg.contains("No route to host", ignoreCase = true) ||
        msg.contains("Connection reset", ignoreCase = true)
}

internal fun Throwable.hasTlsHandshakeFailure(): Boolean =
    generateSequence(this) { it.cause }.any { it is TlsHandshakeException }

internal fun Throwable.isNetworkUnreachable(): Boolean =
    generateSequence(this) { it.cause }.any { error ->
        (error is KatHttp3Exception.Native && kotlin.math.abs(error.code) == ENETUNREACH) ||
            error.message?.contains("Network is unreachable", ignoreCase = true) == true
    }

internal fun Throwable.unreachableAddressFamily(): AddressFamilyFallbackDnsResolver.AddressFamily? =
    generateSequence(this) { it.cause }
        .mapNotNull { error ->
            val match = UNREACHABLE_ADDRESS_PATTERN.find(error.message.orEmpty()) ?: return@mapNotNull null
            val address = match.groupValues[1].removeSurrounding("[", "]")
            when {
                IPV4_ADDRESS_PATTERN.matches(address) -> AddressFamilyFallbackDnsResolver.AddressFamily.Ipv4
                ':' in address -> AddressFamilyFallbackDnsResolver.AddressFamily.Ipv6
                else -> null
            }
        }
        .firstOrNull()

internal object Http3OriginPolicy {
    private val lock = Any()
    private val origins = mutableMapOf<HttpOrigin, OriginState>()
    private var initialized = false
    private var activeNetwork: Network? = null
    private var connectivityManager: ConnectivityManager? = null

    fun initialize(context: Context) {
        val connectivity = ContextCompat.getSystemService(
            context.applicationContext,
            ConnectivityManager::class.java
        ) ?: return

        synchronized(lock) {
            if (initialized) return
            initialized = true
            connectivityManager = connectivity
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                activeNetwork = connectivity.activeNetwork
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            registerDefaultNetworkCallback(connectivity)
        }
    }

    fun shouldAttemptHttp3(url: String): Boolean = origin(url)?.let { origin ->
        refreshLegacyDefaultNetwork()
        synchronized(lock) {
            val state = origins[origin] ?: return false
            val now = SystemClock.elapsedRealtime()
            state.alternative.expiresAtElapsedMillis > now && state.brokenUntilElapsedMillis <= now
        }
    } ?: false

    fun recordOriginResponse(url: String, headers: Iterable<Pair<String, String>>) {
        val origin = origin(url) ?: return
        synchronized(lock) { updateAltSvcLocked(origin, headers) }
    }

    fun recordHttp3Response(url: String, status: Int, headers: Iterable<Pair<String, String>>) {
        val origin = origin(url) ?: return
        synchronized(lock) {
            if (status == HTTP_MISDIRECTED_REQUEST) {
                origins.remove(origin)
                return
            }
            updateAltSvcLocked(origin, headers)
            origins[origin]?.let { state ->
                state.consecutiveFailures = 0
                state.brokenUntilElapsedMillis = 0
            }
        }
    }

    fun recordHttp3Failure(url: String, failure: Throwable) {
        if (!failure.isHttp3TransportFailure()) return
        val origin = origin(url) ?: return
        synchronized(lock) {
            val state = origins[origin] ?: return
            state.consecutiveFailures = (state.consecutiveFailures + 1).coerceAtMost(MAX_FAILURES)
            val cooldown = if (failure.hasTlsHandshakeFailure()) {
                TLS_FAILURE_COOLDOWN_MILLIS
            } else {
                FAILURE_COOLDOWNS_MILLIS[state.consecutiveFailures - 1]
            }
            state.brokenUntilElapsedMillis = SystemClock.elapsedRealtime() + cooldown
        }
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private fun registerDefaultNetworkCallback(connectivity: ConnectivityManager) {
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = onNetworkChanged(network)

                override fun onLost(network: Network) {
                    synchronized(lock) {
                        if (activeNetwork == network) onNetworkChangedLocked(null)
                    }
                }
            }
        )
    }

    private fun refreshLegacyDefaultNetwork() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return
        val current = connectivityManager?.activeNetwork
        synchronized(lock) {
            if (current != activeNetwork) onNetworkChangedLocked(current)
        }
    }

    private fun onNetworkChanged(network: Network?) {
        synchronized(lock) { onNetworkChangedLocked(network) }
    }

    private fun onNetworkChangedLocked(network: Network?) {
        if (network == activeNetwork) return
        activeNetwork = network
        origins.values.forEach { state ->
            state.consecutiveFailures = 0
            state.brokenUntilElapsedMillis = 0
        }
    }

    private fun updateAltSvcLocked(origin: HttpOrigin, headers: Iterable<Pair<String, String>>) {
        val altSvcValues = headers
            .filter { (name, _) -> name.equals(ALT_SVC_HEADER, ignoreCase = true) }
            .map { (_, value) -> value.trim() }
            .filter { it.isNotEmpty() }
        if (altSvcValues.isEmpty()) return

        if (altSvcValues.any { it.equals("clear", ignoreCase = true) }) {
            origins.remove(origin)
            return
        }

        val now = SystemClock.elapsedRealtime()
        val parsed = altSvcValues
            .flatMap { parseAltSvcHeader(it, now) }
            .firstOrNull { alt ->
                alt.protocolId == HTTP3_ALPN &&
                    (alt.host == null || alt.host == origin.host) &&
                    alt.port == origin.port
            }

        if (parsed == null) {
            origins.remove(origin)
            return
        }

        val existing = origins[origin]
        origins[origin] = OriginState(
            alternative = parsed,
            consecutiveFailures = existing?.consecutiveFailures ?: 0,
            brokenUntilElapsedMillis = existing?.brokenUntilElapsedMillis ?: 0
        )
    }

    private fun parseAltSvcHeader(
        headerValue: String,
        nowElapsedMillis: Long,
    ): List<AlternativeService> = headerValue.split(',').mapNotNull { entry ->
        val match = ALT_VALUE_REGEX.find(entry.trim()) ?: return@mapNotNull null
        val protocolId = match.groupValues[1].lowercase(Locale.ROOT)
        val authority = match.groupValues[2]
        val params = match.groupValues[3]
        val (host, port) = parseAuthority(authority) ?: return@mapNotNull null
        val maxAgeSeconds = params.split(';')
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("ma=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.toLongOrNull()
            ?: DEFAULT_ALT_SVC_MAX_AGE_SECONDS
        if (maxAgeSeconds <= 0L) return@mapNotNull null
        val maxAgeMillis = BigInteger.valueOf(maxAgeSeconds).multiply(MILLIS_PER_SECOND)
            .min(BigInteger.valueOf(Long.MAX_VALUE - nowElapsedMillis))
            .toLong()
        AlternativeService(
            protocolId = protocolId,
            host = host?.lowercase(Locale.ROOT),
            port = port,
            expiresAtElapsedMillis = nowElapsedMillis + maxAgeMillis
        )
    }

    internal fun parseAuthority(authority: String): Pair<String?, Int>? {
        if (authority.isEmpty()) return null
        val colonIdx = authority.lastIndexOf(':')
        if (colonIdx < 0 || colonIdx < authority.lastIndexOf(']')) return null
        val hostPart = authority.substring(0, colonIdx).takeIf { it.isNotEmpty() }
        val port = authority.substring(colonIdx + 1).toIntOrNull()?.takeIf { it in 1..MAX_PORT } ?: return null
        return hostPart to port
    }

    private fun origin(url: String): HttpOrigin? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        return HttpOrigin(scheme, host, port)
    }

    private data class HttpOrigin(val scheme: String, val host: String, val port: Int)
    private data class AlternativeService(
        val protocolId: String,
        val host: String?,
        val port: Int,
        val expiresAtElapsedMillis: Long,
    )
    private data class OriginState(
        val alternative: AlternativeService,
        var consecutiveFailures: Int = 0,
        var brokenUntilElapsedMillis: Long = 0,
    )

    private const val ALT_SVC_HEADER = "alt-svc"
    private const val HTTP3_ALPN = "h3"
    private const val HTTP_MISDIRECTED_REQUEST = 421
    private const val DEFAULT_ALT_SVC_MAX_AGE_SECONDS = 86_400L
    private const val TLS_FAILURE_COOLDOWN_MILLIS = 30 * 60 * 1_000L
    private const val MAX_FAILURES = 4
    private const val MAX_PORT = 65_535
    private val MILLIS_PER_SECOND = BigInteger.valueOf(1_000L)
    private val FAILURE_COOLDOWNS_MILLIS = longArrayOf(
        5_000L,
        30_000L,
        5 * 60 * 1_000L,
        30 * 60 * 1_000L
    )
    private val ALT_VALUE_REGEX = Regex("([A-Za-z0-9._-]+)\\s*=\\s*\"([^\"]*)\"(.*)")
}

private const val ACCEPT_ENCODING_HEADER = "accept-encoding"
private const val CONTENT_LENGTH_HEADER = "content-length"
private const val ENETUNREACH = 101
private val UNREACHABLE_ADDRESS_PATTERN =
    Regex("connect\\(\\) to (.+):\\d+ failed: Network is unreachable", RegexOption.IGNORE_CASE)
private val IPV4_ADDRESS_PATTERN = Regex("(?:\\d{1,3}\\.){3}\\d{1,3}")
private val HTTP3_FORBIDDEN_REQUEST_HEADERS = setOf(
    "connection",
    "keep-alive",
    "proxy-connection",
    "transfer-encoding",
    "upgrade",
    "host"
)
