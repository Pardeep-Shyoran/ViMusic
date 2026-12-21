package com.pardeepshyoran.vimusic.extractor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import com.pardeepshyoran.vimusic.utils.poTokenEnabledKey
import com.pardeepshyoran.vimusic.utils.preferences
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.InnertubeClientRequestInfo
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object NewPipePoTokenProvider : PoTokenProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    private val appContext = AtomicReference<Context?>()
    private val generatorLock = Any()
    private val cleanupExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "poToken-cleanup").apply { isDaemon = true }
    }
    private var generator: PoTokenGenerator? = null
    private var clientTokens: ClientTokenState? = null
    private var retryAfterMs = 0L

    fun init(context: Context) {
        appContext.set(context.applicationContext)
    }

    fun initialize(context: Context) = init(context)

    fun isEnabled(context: Context? = appContext.get()): Boolean {
        val ctx = context ?: return true
        return ctx.preferences.getBoolean(poTokenEnabledKey, true)
    }

    override fun getWebClientPoToken(videoId: String): PoTokenResult? {
        val context = appContext.get() ?: return null
        if (!isEnabled(context)) {
            Log.d(TAG, "poToken generation disabled by preference")
            return null
        }

        synchronized(generatorLock) {
            if (System.currentTimeMillis() < retryAfterMs) return null
        }

        return runCatching {
            generatePoToken(context, videoId, forceRecreate = false)
        }.recoverCatching { error ->
            if (error.isThreadInterruption()) {
                if (error is InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                throw error
            }
            Log.w(TAG, "Failed to create Web poToken; retrying with a new WebView", error)
            generatePoToken(context, videoId, forceRecreate = true)
        }.onFailure { error ->
            if (error.isThreadInterruption()) {
                if (error is InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                Log.d(TAG, "Web poToken generation interrupted", error)
            } else {
                synchronized(generatorLock) {
                    retryAfterMs = System.currentTimeMillis() + RETRY_COOLDOWN_MILLIS
                }
                Log.w(TAG, "Web poToken unavailable; retrying after cooldown", error)
            }
        }.getOrNull()
    }

    fun clearCachedGenerator() {
        synchronized(generatorLock) {
            try {
                generator?.close()
            } catch (error: Throwable) {
                Log.w(TAG, "Failed to close cached poToken generator", error)
            }
            generator = null
            clientTokens = null
            retryAfterMs = 0L
        }
    }

    internal fun clearDeadGeneratorAsync(deadGenerator: PoTokenGenerator) {
        cleanupExecutor.execute {
            synchronized(generatorLock) {
                if (generator === deadGenerator) {
                    generator = null
                    clientTokens = null
                    retryAfterMs = 0L
                }
            }
            try {
                deadGenerator.close()
            } catch (error: Throwable) {
                Log.w(TAG, "Failed to close dead poToken generator", error)
            }
        }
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

    private fun generatePoToken(
        context: Context,
        videoId: String,
        forceRecreate: Boolean,
    ): PoTokenResult = synchronized(generatorLock) {
        if (forceRecreate || generator == null || generator?.isExpired() == true) {
            try {
                generator?.close()
            } catch (error: Throwable) {
                Log.w(TAG, "Failed to close expired poToken generator", error)
            }
            generator = null
            clientTokens = null
            generator = WebViewPoTokenGenerator.create(context, client) { dead ->
                clearDeadGeneratorAsync(dead)
            }
        }

        val activeGenerator = checkNotNull(generator)
        val activeTokens = clientTokens ?: run {
            val requestInfo = InnertubeClientRequestInfo.ofWebClient().also {
                it.clientInfo.clientVersion = YoutubeParsingHelper.getClientVersion()
            }
            val visitorData = YoutubeParsingHelper.getVisitorDataFromInnertube(
                requestInfo,
                NewPipe.getPreferredLocalization(),
                NewPipe.getPreferredContentCountry(),
                YoutubeParsingHelper.getYouTubeHeaders(),
                YoutubeParsingHelper.YOUTUBEI_V1_URL,
                null,
                false
            )
            ClientTokenState(
                visitorData = visitorData,
                streamingPoToken = activeGenerator.generatePoToken(visitorData),
            ).also { clientTokens = it }
        }
        retryAfterMs = 0L

        PoTokenResult(
            activeTokens.visitorData,
            activeGenerator.generatePoToken(videoId),
            activeTokens.streamingPoToken,
        )
    }

    private data class ClientTokenState(
        val visitorData: String,
        val streamingPoToken: String,
    )

    private const val TAG = "NewPipePoTokenProvider"
    private const val RETRY_COOLDOWN_MILLIS = 30_000L
}

internal interface PoTokenGenerator : Closeable {
    fun generatePoToken(identifier: String): String
    fun isExpired(): Boolean
}

internal class PoTokenCallbackState {
    private val lock = Any()
    private var tokenLatch: CountDownLatch? = null
    private var expectedTokenIdentifier: String? = null
    private var tokenResult: String? = null
    private var tokenError: Throwable? = null
    private var terminalError: Throwable? = null

    fun begin(identifier: String): CountDownLatch = synchronized(lock) {
        terminalError?.let { throw it }
        val latch = CountDownLatch(1)
        tokenLatch = latch
        expectedTokenIdentifier = identifier
        tokenResult = null
        tokenError = null
        latch
    }

    fun onResult(identifier: String, encodedToken: String) {
        synchronized(lock) {
            if (identifier != expectedTokenIdentifier) return
            tokenResult = encodedToken
            tokenError = null
            tokenLatch?.countDown()
        }
    }

    fun onError(identifier: String, error: Throwable) {
        synchronized(lock) {
            if (identifier != expectedTokenIdentifier) return
            tokenResult = null
            tokenError = error
            tokenLatch?.countDown()
        }
    }

    fun failAll(error: Throwable) {
        synchronized(lock) {
            if (terminalError == null) {
                terminalError = error
            }
            tokenError = tokenError ?: error
            tokenResult = null
            tokenLatch?.countDown()
        }
    }

    fun consumeResult(latch: CountDownLatch): String = synchronized(lock) {
        try {
            tokenError?.let { throw it }
            terminalError?.let { throw it }
            tokenResult ?: throw PoTokenException("poToken result is empty")
        } finally {
            clearLocked(latch)
        }
    }

    fun clear(latch: CountDownLatch) {
        synchronized(lock) {
            clearLocked(latch)
        }
    }

    private fun clearLocked(latch: CountDownLatch) {
        if (tokenLatch === latch) {
            tokenLatch = null
            expectedTokenIdentifier = null
            tokenResult = null
            tokenError = null
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
private class WebViewPoTokenGenerator private constructor(
    context: Context,
    private val client: OkHttpClient,
    private val onRenderProcessGoneCallback: (PoTokenGenerator) -> Unit,
) : PoTokenGenerator {
    private val webView = WebView(context)
    private var expiresAtMs = 0L
    private val initLatch = CountDownLatch(1)
    private val initError = AtomicReference<Throwable?>()
    private val generationLock = Any()
    private val lifecycleLock = Any()
    private var inFlightGenerations = 0
    private var closed = false
    private var closePending = false
    private val renderProcessGone = AtomicBoolean(false)
    private val callbackState = PoTokenCallbackState()

    init {
        webView.settings.apply {
            javaScriptEnabled = true
            userAgentString = USER_AGENT
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            domStorageEnabled = false
        }
        webView.addJavascriptInterface(this, JS_INTERFACE)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = true

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse = WebResourceResponse(
                "text/plain",
                "utf-8",
                403,
                "Forbidden",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0))
            )

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    detail?.didCrash()
                } else {
                    null
                }
                val error = PoTokenException("WebView render process gone (didCrash=$didCrash)")
                renderProcessGone.set(true)
                failInitialization(error)
                callbackState.failAll(error)
                onRenderProcessGoneCallback(this@WebViewPoTokenGenerator)
                return true
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                if (consoleMessage.message().contains("Uncaught")) {
                    failInitialization(PoTokenException(consoleMessage.message()))
                }
                return super.onConsoleMessage(consoleMessage)
            }
        }
    }

    fun initialize(context: Context) {
        val html = context.assets.open("po_token.html").bufferedReader().use { it.readText() }
        webView.loadDataWithBaseURL(
            "https://www.youtube.com",
            html.replaceFirst("</script>", "\n$JS_INTERFACE.downloadAndRunBotguard()</script>"),
            "text/html",
            "utf-8",
            null
        )
    }

    @JavascriptInterface
    fun downloadAndRunBotguard() {
        try {
            val responseBody = botguardPost(
                "https://www.youtube.com/api/jnn/v1/Create",
                "[ \"$REQUEST_KEY\" ]"
            )
            val challengeData = parseChallengeData(responseBody)
            runOnMain {
                webView.evaluateJavascript(
                    """try {
                        data = $challengeData
                        runBotGuard(data).then(function (result) {
                            this.webPoSignalOutput = result.webPoSignalOutput
                            $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                        }, function (error) {
                            $JS_INTERFACE.onInitializationError(error + "\n" + error.stack)
                        })
                    } catch (error) {
                        $JS_INTERFACE.onInitializationError(error + "\n" + error.stack)
                    }""",
                    null
                )
            }
        } catch (error: Throwable) {
            failInitialization(error)
        }
    }

    @JavascriptInterface
    fun onRunBotguardResult(botguardResponse: String) {
        try {
            val responseBody = botguardPost(
                "https://www.youtube.com/api/jnn/v1/GenerateIT",
                buildBotguardGenerateItRequestBody(REQUEST_KEY, botguardResponse)
            )
            val (integrityToken, expiresInSeconds) = parseIntegrityTokenData(responseBody)
            expiresAtMs = System.currentTimeMillis() + (expiresInSeconds - 600).coerceAtLeast(60) * 1000
            runOnMain {
                webView.evaluateJavascript("this.integrityToken = $integrityToken") {
                    initLatch.countDown()
                }
            }
        } catch (error: Throwable) {
            failInitialization(error)
        }
    }

    @JavascriptInterface
    fun onInitializationError(error: String) {
        failInitialization(PoTokenException(error))
    }

    @JavascriptInterface
    fun onObtainPoTokenResult(identifier: String, poTokenU8: String) {
        runCatching { u8ToBase64(poTokenU8) }
            .onSuccess { encoded -> callbackState.onResult(identifier, encoded) }
            .onFailure { error -> callbackState.onError(identifier, error) }
    }

    @JavascriptInterface
    fun onObtainPoTokenError(identifier: String, error: String) {
        callbackState.onError(identifier, PoTokenException(error))
    }

    override fun generatePoToken(identifier: String): String = synchronized(generationLock) {
        synchronized(lifecycleLock) {
            if (closed || renderProcessGone.get()) {
                throw PoTokenException("poToken WebView is closed")
            }
            inFlightGenerations++
        }
        try {
            generatePoTokenLocked(identifier)
        } finally {
            val destroyNow = synchronized(lifecycleLock) {
                inFlightGenerations--
                if (inFlightGenerations == 0 && closePending) {
                    closePending = false
                    true
                } else {
                    false
                }
            }
            if (destroyNow) {
                destroyWebView()
            }
        }
    }

    private fun generatePoTokenLocked(identifier: String): String {
        val latch = callbackState.begin(identifier)
        try {
            runOnMain {
                if (isClosedOrDead()) return@runOnMain
                val escapedIdentifier = JsonWriter.string(identifier)
                webView.evaluateJavascript(
                    """(() => { try {
                        const identifier = $escapedIdentifier
                        const u8Identifier = ${stringToU8(identifier)}
                        const poTokenU8 = obtainPoToken(webPoSignalOutput, integrityToken, u8Identifier)
                        let poTokenU8String = ""
                        for (let i = 0; i < poTokenU8.length; i++) {
                            if (i != 0) poTokenU8String += ","
                            poTokenU8String += poTokenU8[i]
                        }
                        $JS_INTERFACE.onObtainPoTokenResult(identifier, poTokenU8String)
                    } catch (error) {
                        $JS_INTERFACE.onObtainPoTokenError($escapedIdentifier, error + "\n" + error.stack)
                    } })()""",
                    null
                )
            }

            if (!latch.await(TOKEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw PoTokenException("Timed out while generating poToken")
            }

            return callbackState.consumeResult(latch)
        } finally {
            callbackState.clear(latch)
        }
    }

    private fun isClosedOrDead(): Boolean =
        renderProcessGone.get() || synchronized(lifecycleLock) { closed }

    override fun isExpired(): Boolean =
        isClosedOrDead() || System.currentTimeMillis() >= expiresAtMs

    override fun close() {
        val closeError = PoTokenException("poToken WebView closed")
        failInitialization(closeError)
        callbackState.failAll(closeError)
        val destroyNow = synchronized(lifecycleLock) {
            if (closed) return
            closed = true
            if (inFlightGenerations == 0) {
                true
            } else {
                closePending = true
                false
            }
        }
        if (destroyNow) {
            destroyWebView()
        }
    }

    private fun destroyWebView() {
        runOnMain {
            if (!renderProcessGone.get()) {
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.clearCache(true)
                webView.onPause()
            }
            webView.removeAllViews()
            webView.destroy()
        }
    }

    private fun botguardPost(url: String, body: String): String {
        val response = client.newCall(
            Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json+protobuf".toMediaType()))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("x-goog-api-key", GOOGLE_API_KEY)
                .header("x-user-agent", "grpc-web-javascript/0.1")
                .build()
        ).execute()

        response.use {
            if (!it.isSuccessful) {
                throw PoTokenException("BotGuard request failed: HTTP ${it.code}")
            }
            return it.body.string()
        }
    }

    private fun failInitialization(error: Throwable) {
        initError.compareAndSet(null, error)
        initLatch.countDown()
    }

    companion object {
        fun create(
            context: Context,
            client: OkHttpClient,
            onRenderProcessGoneCallback: (PoTokenGenerator) -> Unit = {},
        ): WebViewPoTokenGenerator {
            val ref = AtomicReference<WebViewPoTokenGenerator?>()
            runOnMain {
                ref.set(
                    WebViewPoTokenGenerator(context, client, onRenderProcessGoneCallback).also {
                        it.initialize(context)
                    }
                )
            }

            val generator = requireNotNull(ref.get()) {
                "Failed to create WebView poToken generator"
            }

            try {
                if (!generator.initLatch.await(INIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    throw PoTokenException("Timed out while initializing poToken WebView")
                }

                generator.initError.get()?.let { throw it }
            } catch (error: Throwable) {
                try {
                    generator.close()
                } catch (closeError: Throwable) {
                    Log.w("NewPipePoTokenProvider", "Failed to close failed poToken WebView", closeError)
                }
                throw error
            }

            return generator
        }

        private fun runOnMain(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                block()
            } else {
                val latch = CountDownLatch(1)
                val error = AtomicReference<Throwable?>()
                Handler(Looper.getMainLooper()).post {
                    try {
                        block()
                    } catch (t: Throwable) {
                        error.set(t)
                    }
                    latch.countDown()
                }
                if (!latch.await(MAIN_THREAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    throw PoTokenException("Timed out waiting for main thread")
                }
                error.get()?.let { throw it }
            }
        }

        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val JS_INTERFACE = "PoTokenWebView"
        private const val INIT_TIMEOUT_SECONDS = 30L
        private const val TOKEN_TIMEOUT_SECONDS = 15L
        private const val MAIN_THREAD_TIMEOUT_SECONDS = 10L
    }
}

internal class PoTokenException(message: String) : RuntimeException(message)

private fun parseChallengeData(rawChallengeData: String): String {
    val scrambled = JsonParser.array().from(rawChallengeData)
    val challengeData = if (scrambled.size > 1 && scrambled.isString(1)) {
        JsonParser.array().from(descramble(scrambled.getString(1)))
    } else {
        scrambled.getArray(0)
    }

    return JsonWriter.string(
        JsonObject.builder()
            .value("messageId", challengeData.getString(0))
            .`object`("interpreterJavascript")
            .value(
                "privateDoNotAccessOrElseSafeScriptWrappedValue",
                challengeData.getArray(1, null)?.firstOrNull { it is String }
            )
            .value(
                "privateDoNotAccessOrElseTrustedResourceUrlWrappedValue",
                challengeData.getArray(2, null)?.firstOrNull { it is String }
            )
            .end()
            .value("interpreterHash", challengeData.getString(3))
            .value("program", challengeData.getString(4))
            .value("globalName", challengeData.getString(5))
            .value("clientExperimentsStateBlob", challengeData.getString(7))
            .done()
    )
}

private fun parseIntegrityTokenData(rawIntegrityTokenData: String): Pair<String, Long> {
    val integrityTokenData = JsonParser.array().from(rawIntegrityTokenData)
    return base64ToU8(integrityTokenData.getString(0)) to integrityTokenData.getLong(1)
}

private fun stringToU8(identifier: String): String = newUint8Array(identifier.toByteArray())

internal fun buildBotguardGenerateItRequestBody(
    requestKey: String,
    botguardResponse: String
): String = "[ ${JsonWriter.string(requestKey)}, ${JsonWriter.string(botguardResponse)} ]"

internal fun parsePoTokenU8Bytes(poToken: String): ByteArray {
    val trimmed = poToken.trim()
    require(trimmed.isNotEmpty()) { "poTokenU8 is empty" }
    val parts = trimmed.split(",")
    val bytes = ByteArray(parts.size)
    for (i in parts.indices) {
        val part = parts[i].trim()
        val value = part.toIntOrNull()
            ?: throw IllegalArgumentException("Invalid poToken byte at index $i: '$part'")
        require(value in 0..255) { "poToken byte out of range at index $i: $value" }
        bytes[i] = value.toByte()
    }
    return bytes
}

private fun u8ToBase64(poToken: String): String =
    Base64.encodeToString(
        parsePoTokenU8Bytes(poToken),
        Base64.NO_WRAP or Base64.URL_SAFE
    ).trimEnd('=')

private fun descramble(scrambledChallenge: String): String =
    base64ToByteArray(scrambledChallenge)
        .map { (it + 97).toByte() }
        .toByteArray()
        .decodeToString()

private fun base64ToU8(base64: String): String = newUint8Array(base64ToByteArray(base64))

private fun newUint8Array(contents: ByteArray): String =
    "new Uint8Array([" + contents.joinToString(separator = ",") { it.toUByte().toString() } + "])"

private fun base64ToByteArray(base64: String): ByteArray =
    Base64.decode(
        base64
            .replace('-', '+')
            .replace('_', '/')
            .replace('.', '='),
        Base64.DEFAULT
    )
