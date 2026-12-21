package com.pardeepshyoran.vimusic.extractor

import android.content.Context
import android.util.Log
import com.pardeepshyoran.vimusic.service.PlatformTransportFactory
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-wide NewPipe [Downloader] singleton backed by OkHttp 5.5.1 (with
 * optional HTTP/3 transport delegation in the `http3` product flavor) and
 * IPv4/IPv6 DNS fallback support.
 */
object NewPipeDownloader : Downloader() {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    private const val TAG = "NewPipeDownloader"

    private val appContext = AtomicReference<Context?>()
    private val delegateLock = Any()
    private val clientsByTarget = ConcurrentHashMap<NewPipeDnsTarget, OkHttpClient>()
    private val fallbackOkHttpDownloader by lazy {
        OkHttpNewPipeDownloader(client(NewPipeDnsTarget.System))
    }

    @Volatile
    private var systemDownloader: Downloader? = null

    fun init(context: Context): NewPipeDownloader {
        val applicationContext = context.applicationContext
        appContext.set(applicationContext)
        NewPipeExtractorClient.ensureInitialized(applicationContext)
        synchronized(delegateLock) {
            systemDownloader = PlatformTransportFactory.createNewPipeSystemDownloader(
                context = applicationContext,
                fallback = fallbackOkHttpDownloader
            )
        }
        return this
    }

    fun initialize(context: Context): NewPipeDownloader = init(context)

    override fun execute(request: Request): Response {
        val activeDownloader = systemDownloader ?: synchronized(delegateLock) {
            systemDownloader ?: PlatformTransportFactory.createNewPipeSystemDownloader(
                context = appContext.get(),
                fallback = fallbackOkHttpDownloader
            ).also { systemDownloader = it }
        }
        return activeDownloader.execute(request)
    }

    fun createForTarget(dnsTarget: NewPipeDnsTarget, context: Context? = appContext.get()): Downloader {
        val okHttpDownloader = OkHttpNewPipeDownloader(client(dnsTarget))
        return if (dnsTarget == NewPipeDnsTarget.System) {
            PlatformTransportFactory.createNewPipeSystemDownloader(context, okHttpDownloader)
        } else {
            okHttpDownloader
        }
    }

    fun client(dnsTarget: NewPipeDnsTarget): OkHttpClient =
        clientsByTarget[dnsTarget] ?: synchronized(clientsByTarget) {
            clientsByTarget.getOrPut(dnsTarget) { buildClient(dnsTarget) }
        }

    private fun buildClient(dnsTarget: NewPipeDnsTarget): OkHttpClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(dnsTarget == NewPipeDnsTarget.System)
        .connectTimeout(if (dnsTarget == NewPipeDnsTarget.System) 10 else 4, TimeUnit.SECONDS)
        .readTimeout(if (dnsTarget == NewPipeDnsTarget.System) 10 else 8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .dns { hostname ->
            when (dnsTarget) {
                NewPipeDnsTarget.System -> InetAddress.getAllByName(hostname).toList()
                is NewPipeDnsTarget.Resolved -> resolveAddresses(hostname, dnsTarget.index)
            }
        }
        .build()

    internal fun resolveAddresses(
        hostname: String,
        index: Int,
        lookup: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): List<InetAddress> {
        val addresses = lookup(hostname).toList()
        if (addresses.isEmpty()) {
            throw UnknownHostException("No addresses resolved for $hostname")
        }
        val ipv4 = addresses.filterIsInstance<Inet4Address>()
        val ipv6 = addresses.filterIsInstance<Inet6Address>()
        val ordered = ipv4 + ipv6

        val selected = ordered.getOrNull(index) ?: return ordered.also {
            try {
                Log.d(TAG, "Using fallback DNS list hostname=$hostname index=$index addresses=${ordered.size}")
            } catch (_: RuntimeException) {
                // Ignore unmocked android.util.Log in local JVM unit tests.
            }
        }

        return listOf(
            selected.also {
                try {
                    Log.d(TAG, "Resolved DNS hostname=$hostname index=$index address=${it.hostAddress}")
                } catch (_: RuntimeException) {
                    // Ignore unmocked android.util.Log in local JVM unit tests.
                }
            }
        )
    }
}

class OkHttpNewPipeDownloader(
    private val client: OkHttpClient
) : Downloader() {
    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val dataToSend = request.dataToSend()
        val body = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            method == "POST" || method == "PUT" || method == "PATCH" ->
                ByteArray(0).toRequestBody(null)
            else -> null
        }

        val httpRequest = okhttp3.Request.Builder()
            .url(request.url())
            .method(method, body)
            .addHeader("User-Agent", NewPipeDownloader.USER_AGENT)
            .addHeader("Connection", "close")
            .addHeader("Cache-Control", "no-cache")
            .apply {
                request.headers().forEach { (name, values) ->
                    removeHeader(name)
                    values.forEach { value -> addHeader(name, value) }
                }
            }
            .build()

        client.newCall(httpRequest).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }

            val responseBody = response.body.string()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBody,
                response.request.url.toString()
            )
        }
    }
}

sealed interface NewPipeDnsTarget {
    val label: String

    data object System : NewPipeDnsTarget {
        override val label = "system"
    }

    data class Resolved(
        val index: Int
    ) : NewPipeDnsTarget {
        override val label = "resolved[$index]"
    }
}
