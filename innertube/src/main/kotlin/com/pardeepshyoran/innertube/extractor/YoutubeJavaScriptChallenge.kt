package com.pardeepshyoran.innertube.extractor

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function

/**
 * Fetches YouTube player JavaScript and safely evaluates signature decipher challenges using Rhino's
 * sandboxed [Context.initSafeStandardObjects] environment.
 */
object YoutubeJavaScriptChallenge {
    private const val IFRAME_API_URL = "https://www.youtube.com/iframe_api"
    private const val EMBED_FALLBACK_URL = "https://www.youtube.com/embed/"
    private const val PLAYER_JS_TTL_MS = 6 * 60 * 60 * 1000L
    private const val RHINO_INSTRUCTION_THRESHOLD = 10_000
    private const val RHINO_MAX_INSTRUCTIONS = 500_000L
    private const val RHINO_TIMEOUT_NANOS = 2_000_000_000L

    private val REGEX_START_CHARS = setOf(
        '=', '(', '[', ',', ':', ';', '!', '&', '|', '?', '{', '}', '\n',
    )
    private val REGEX_START_KEYWORDS = setOf(
        "return", "case", "throw", "typeof", "void", "delete", "in", "instanceof", "new", "else", "do",
    )

    private val PLAYER_ID_REGEX = Regex("""(?:/|\\/)s(?:/|\\/)player(?:/|\\/)([a-zA-Z0-9_-]+)(?:/|\\/)""")
    private val SIGNATURE_TIMESTAMP_REGEX = Regex("""["']?signatureTimestamp["']?\s*:\s*(\d+)""")
    private val DECIPHER_CALL_PATTERNS = listOf(
        Regex("""\b[a-zA-Z0-9_$]+\s*&&\s*\([a-zA-Z0-9_$]+\s*=\s*([a-zA-Z0-9_$]+)\(decodeURIComponent\([a-zA-Z0-9_$]+\)\)"""),
        Regex("""encodeURIComponent\(([a-zA-Z0-9_$]+)\(decodeURIComponent\("""),
        Regex("""\.set\([^,]+,\s*encodeURIComponent\(([a-zA-Z0-9_$]+)\("""),
        Regex("""\b([a-zA-Z0-9_$]+)=function\(([a-zA-Z0-9_$]+)\)\{\2=\2\.split\(""\);"""),
    )
    private val HELPER_CALL_REGEX = Regex("""\b([a-zA-Z0-9_$]+)\.(?:[a-zA-Z0-9_$]+)\(""")
    private val HELPER_BRACKET_CALL_REGEX = Regex("""\b([a-zA-Z0-9_$]+)\[["'][^"']+["']]\(""")

    private data class CachedPlayerScript(
        val playerJs: String,
        val signatureTimestamp: Long?,
        val decipherScript: String?,
        val fetchedAtMs: Long,
    )

    private val mutex = Mutex()

    @Volatile
    private var cached: CachedPlayerScript? = null

    fun invalidate() {
        cached = null
    }

    suspend fun getSignatureTimestamp(forceRefresh: Boolean = false): Long? =
        getPlayerScript(forceRefresh)?.signatureTimestamp

    suspend fun decodeSignatureCipher(
        signatureCipher: String,
        forceRefresh: Boolean = false,
    ): String? {
        val playerData = getPlayerScript(forceRefresh) ?: return null
        val script = playerData.decipherScript ?: return null
        return decodeSignatureCipherWithScript(signatureCipher, script)
    }

    fun decodeSignatureCipher(signatureCipher: String, playerJs: String): String? {
        val script = extractSignatureDecipherScript(playerJs) ?: return null
        return decodeSignatureCipherWithScript(signatureCipher, script)
    }

    fun decodeSignature(playerJs: String, signature: String): String? {
        if (signature.isEmpty()) return null
        val script = extractSignatureDecipherScript(playerJs) ?: return null
        return evaluateSignatureWithRhino(script, signature)
    }

    fun extractPlayerId(htmlOrScript: String): String? =
        PLAYER_ID_REGEX.find(htmlOrScript)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    fun extractSignatureTimestamp(playerJs: String): Long? =
        SIGNATURE_TIMESTAMP_REGEX.find(playerJs)?.groupValues?.getOrNull(1)?.toLongOrNull()

    internal fun parseSignatureCipherParams(signatureCipher: String): Map<String, String> {
        val params = LinkedHashMap<String, String>()
        for (pair in signatureCipher.split('&')) {
            if (pair.isEmpty()) continue
            val eqIndex = pair.indexOf('=')
            val rawKey = if (eqIndex >= 0) pair.substring(0, eqIndex) else pair
            val rawValue = if (eqIndex >= 0) pair.substring(eqIndex + 1) else ""
            val key = runCatching {
                URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
            }.getOrDefault(rawKey)
            val value = runCatching {
                URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name())
            }.getOrDefault(rawValue)
            params[key] = value
        }
        return params
    }

    internal fun decodeSignatureCipherWithScript(
        signatureCipher: String,
        decipherScript: String,
    ): String? {
        val params = parseSignatureCipherParams(signatureCipher)
        val baseUrl = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val encryptedSig = params["s"]
        if (encryptedSig.isNullOrBlank()) {
            return baseUrl
        }
        val sigParamName = params["sp"]?.takeIf { it.isNotBlank() } ?: "signature"
        val decodedSig = evaluateSignatureWithRhino(decipherScript, encryptedSig) ?: return null
        return baseUrl
            .toHttpUrlOrNull()
            ?.newBuilder()
            ?.setQueryParameter(sigParamName, decodedSig)
            ?.build()
            ?.toString()
    }

    internal fun extractSignatureDecipherScript(playerJs: String): String? {
        for (pattern in DECIPHER_CALL_PATTERNS) {
            val match = pattern.find(playerJs) ?: continue
            val fnName = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: continue
            val fnDecl = extractFunctionDeclaration(playerJs, fnName) ?: continue
            val paramName = extractFunctionParameter(fnDecl)
            val helperNames = findHelperObjectNames(fnDecl, paramName)
            val helperDecls = helperNames.mapNotNull { helperName ->
                extractObjectDeclaration(playerJs, helperName)
            }
            if (helperNames.isNotEmpty() && helperDecls.size != helperNames.size) {
                continue
            }
            return buildString {
                for (helperDecl in helperDecls) {
                    append(helperDecl)
                    append('\n')
                }
                append("var __decodeSig = ")
                append(fnDecl)
                append(';')
            }
        }
        return null
    }

    private class ScriptExecutionTimeoutError : Error("Rhino execution budget exceeded")

    private class TimedContext(factory: ContextFactory) : Context(factory) {
        var deadlineNanos: Long = System.nanoTime() + RHINO_TIMEOUT_NANOS
        var executedInstructions: Long = 0L

        fun resetBudget() {
            deadlineNanos = System.nanoTime() + RHINO_TIMEOUT_NANOS
            executedInstructions = 0L
        }
    }

    private class SandboxedContextFactory : ContextFactory() {
        override fun makeContext(): Context = TimedContext(this).apply {
            isInterpretedMode = true
            languageVersion = Context.VERSION_ES6
            instructionObserverThreshold = RHINO_INSTRUCTION_THRESHOLD
            try {
                setClassShutter { false }
            } catch (_: SecurityException) {
            }
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            val timedCx = cx as? TimedContext ?: return
            timedCx.executedInstructions += instructionCount
            if (timedCx.executedInstructions > RHINO_MAX_INSTRUCTIONS ||
                System.nanoTime() > timedCx.deadlineNanos
            ) {
                throw ScriptExecutionTimeoutError()
            }
        }
    }

    private val rhinoContextFactory = SandboxedContextFactory()

    internal fun evaluateSignatureWithRhino(script: String, signature: String): String? {
        val rhino = rhinoContextFactory.enterContext()
        if (rhino is TimedContext) {
            rhino.resetBudget()
        } else {
            rhino.isInterpretedMode = true
            rhino.languageVersion = Context.VERSION_ES6
            rhino.instructionObserverThreshold = RHINO_INSTRUCTION_THRESHOLD
        }
        return try {
            val scope = rhino.initSafeStandardObjects()
            rhino.evaluateString(scope, script, "youtube-sig", 1, null)
            val decodeFn = scope.get("__decodeSig", scope) as? Function ?: return null
            val result = decodeFn.call(rhino, scope, scope, arrayOf(signature))
            Context.toString(result).takeIf {
                it.isNotBlank() && it != "undefined" && it != "null"
            }
        } catch (_: Throwable) {
            null
        } finally {
            Context.exit()
        }
    }

    private suspend fun getPlayerScript(forceRefresh: Boolean): CachedPlayerScript? {
        val now = System.currentTimeMillis()
        val current = cached
        if (!forceRefresh && current != null && now - current.fetchedAtMs < PLAYER_JS_TTL_MS) {
            return current
        }

        return mutex.withLock {
            val rechecked = cached
            val lockedNow = System.currentTimeMillis()
            if (!forceRefresh && rechecked != null && lockedNow - rechecked.fetchedAtMs < PLAYER_JS_TTL_MS) {
                return@withLock rechecked
            }

            val fetched = runCatchingNonCancellable {
                val playerId = fetchPlayerId() ?: return@runCatchingNonCancellable null
                val playerUrl = "https://www.youtube.com/s/player/$playerId/player_ias.vflset/en_US/base.js"
                val playerJs = Innertube.getText(playerUrl, omitMusicOrigin = true)
                CachedPlayerScript(
                    playerJs = playerJs,
                    signatureTimestamp = extractSignatureTimestamp(playerJs),
                    decipherScript = extractSignatureDecipherScript(playerJs),
                    fetchedAtMs = System.currentTimeMillis(),
                )
            }?.getOrNull()

            if (fetched != null) {
                cached = fetched
            }
            fetched ?: cached
        }
    }

    private suspend fun fetchPlayerId(): String? {
        val iframeText = runCatchingNonCancellable {
            Innertube.getText(IFRAME_API_URL, omitMusicOrigin = true)
        }?.getOrNull()
        iframeText?.let(::extractPlayerId)?.let { return it }

        val embedHtml = runCatchingNonCancellable {
            Innertube.getText(EMBED_FALLBACK_URL, omitMusicOrigin = true)
        }?.getOrNull()
        return embedHtml?.let(::extractPlayerId)
    }

    private fun extractFunctionDeclaration(playerJs: String, fnName: String): String? {
        val escapedName = Regex.escape(fnName)
        val patterns = listOf(
            Regex("""(?:^|[;,\n\r\s])(?:var\s+)?$escapedName\s*=\s*(function\s*\([^)]*\)\s*\{)"""),
            Regex("""(?:^|[;\n\r\s])function\s+$escapedName\s*(\([^)]*\)\s*\{)"""),
        )
        for (regex in patterns) {
            val match = regex.find(playerJs) ?: continue
            val group = match.groups[1] ?: continue
            val openBraceIndex = playerJs.indexOf('{', group.range.first)
            if (openBraceIndex < 0) continue
            val closeBraceIndex = findMatchingBrace(playerJs, openBraceIndex) ?: continue
            val header = if (group.value.startsWith("function")) {
                playerJs.substring(group.range.first, closeBraceIndex + 1)
            } else {
                "function" + playerJs.substring(group.range.first, closeBraceIndex + 1)
            }
            return header
        }
        return null
    }

    private fun extractFunctionParameter(fnDecl: String): String? {
        val openParen = fnDecl.indexOf('(')
        val closeParen = fnDecl.indexOf(')', openParen + 1)
        if (openParen < 0 || closeParen <= openParen + 1) return null
        return fnDecl.substring(openParen + 1, closeParen).substringBefore(',').trim().takeIf { it.isNotEmpty() }
    }

    private fun findHelperObjectNames(fnDecl: String, paramName: String?): List<String> {
        val names = LinkedHashSet<String>()
        for (regex in listOf(HELPER_CALL_REGEX, HELPER_BRACKET_CALL_REGEX)) {
            for (match in regex.findAll(fnDecl)) {
                val candidate = match.groupValues.getOrNull(1) ?: continue
                if (candidate != paramName && candidate != "Math" && candidate != "String" && candidate != "Array") {
                    names.add(candidate)
                }
            }
        }
        return names.toList()
    }

    private fun extractObjectDeclaration(playerJs: String, objName: String): String? {
        val escapedName = Regex.escape(objName)
        val regex = Regex("""(?:^|[;,\n\r\s])(?:var\s+)?$escapedName\s*=\s*\{""")
        val match = regex.find(playerJs) ?: return null
        val openBraceIndex = playerJs.indexOf('{', match.range.first)
        if (openBraceIndex < 0) return null
        val closeBraceIndex = findMatchingBrace(playerJs, openBraceIndex) ?: return null
        val body = playerJs.substring(openBraceIndex, closeBraceIndex + 1)
        return "var $objName = $body;"
    }

    internal fun findMatchingBrace(source: String, openBraceIndex: Int): Int? {
        var depth = 0
        var inSingleQuote = false
        var inDoubleQuote = false
        var inRegex = false
        var inRegexCharClass = false
        var inLineComment = false
        var inBlockComment = false
        var escaped = false

        var i = openBraceIndex
        while (i < source.length) {
            val ch = source[i]
            if (inLineComment) {
                if (ch == '\n' || ch == '\r') inLineComment = false
                i++
                continue
            }
            if (inBlockComment) {
                if (ch == '*' && source.getOrNull(i + 1) == '/') {
                    inBlockComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (escaped) {
                escaped = false
                i++
                continue
            }
            if (inSingleQuote) {
                when (ch) {
                    '\\' -> escaped = true
                    '\'' -> inSingleQuote = false
                }
                i++
                continue
            }
            if (inDoubleQuote) {
                when (ch) {
                    '\\' -> escaped = true
                    '"' -> inDoubleQuote = false
                }
                i++
                continue
            }
            if (inRegex) {
                when {
                    ch == '\\' -> escaped = true
                    inRegexCharClass -> if (ch == ']') inRegexCharClass = false
                    ch == '[' -> inRegexCharClass = true
                    ch == '/' -> inRegex = false
                    ch == '\n' || ch == '\r' -> {
                        inRegex = false
                        inRegexCharClass = false
                    }
                }
                i++
                continue
            }

            when (ch) {
                '\'' -> inSingleQuote = true
                '"' -> inDoubleQuote = true
                '/' -> {
                    val next = source.getOrNull(i + 1)
                    when {
                        next == '/' -> {
                            inLineComment = true
                            i += 2
                            continue
                        }
                        next == '*' -> {
                            inBlockComment = true
                            i += 2
                            continue
                        }
                        isRegexStartContext(source, i) -> {
                            inRegex = true
                            inRegexCharClass = false
                        }
                    }
                }
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return null
    }

    private fun isRegexStartContext(source: String, slashIndex: Int): Boolean {
        var j = slashIndex - 1
        while (j >= 0 && (source[j] == ' ' || source[j] == '\t' || source[j] == '\r')) {
            j--
        }
        if (j < 0) return true
        val prev = source[j]
        if (prev in REGEX_START_CHARS) return true
        if (prev.isLetterOrDigit() || prev == '_' || prev == '$') {
            var start = j
            while (start > 0 && (source[start - 1].isLetterOrDigit() || source[start - 1] == '_' || source[start - 1] == '$')) {
                start--
            }
            val beforeIdent = if (start > 0) source[start - 1] else null
            if (beforeIdent == '.') return false
            val token = source.substring(start, j + 1)
            return token in REGEX_START_KEYWORDS
        }
        return false
    }
}
