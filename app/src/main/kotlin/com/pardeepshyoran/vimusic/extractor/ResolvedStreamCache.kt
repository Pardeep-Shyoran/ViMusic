package com.pardeepshyoran.vimusic.extractor

import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Thread-safe, TTL-aware in-memory LRU cache of resolved NewPipe audio streams
 * shared between playback/preload and offline downloads.
 */
object ResolvedStreamCache {
    private const val MAX_ENTRIES = 64
    private val MIN_TTL_MS = TimeUnit.MINUTES.toMillis(1)
    private val DEFAULT_TTL_MS = TimeUnit.MINUTES.toMillis(30)
    private val MAX_TTL_MS = TimeUnit.MINUTES.toMillis(90)
    private val EXPIRY_SAFETY_MARGIN_MS = TimeUnit.MINUTES.toMillis(5)

    private data class CacheEntry(
        val videoId: String,
        val result: NewPipeAudioResult,
        val expiresAtMs: Long,
    ) {
        fun isFresh(nowMs: Long): Boolean = nowMs < expiresAtMs
    }

    private val lock = Any()
    private val entries = object : LinkedHashMap<String, CacheEntry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_ENTRIES
    }

    fun getFresh(
        videoId: String,
        preference: AudioStreamPreference,
        nowMs: Long = System.currentTimeMillis(),
    ): NewPipeAudioResult? {
        val normalizedId = extractYouTubeVideoId(videoId) ?: videoId
        val key = preference.cacheKey(normalizedId)
        synchronized(lock) {
            val entry = entries[key] ?: return null
            if (!entry.isFresh(nowMs)) {
                entries.remove(key)
                return null
            }
            return entry.result
        }
    }

    fun put(
        videoId: String,
        preference: AudioStreamPreference,
        result: NewPipeAudioResult,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val normalizedId = extractYouTubeVideoId(videoId) ?: videoId
        val key = preference.cacheKey(normalizedId)
        val streamUrl = result.audioStream?.takeIf { it.isUrl }?.content
            ?: result.videoStream?.takeIf { it.isUrl }?.content
        val expiresAtMs = computeExpiryMs(streamUrl, nowMs)
        synchronized(lock) {
            entries[key] = CacheEntry(
                videoId = normalizedId,
                result = result,
                expiresAtMs = expiresAtMs,
            )
        }
    }

    fun invalidate(videoId: String) {
        val normalizedId = extractYouTubeVideoId(videoId) ?: videoId
        synchronized(lock) {
            entries.entries.removeAll { (_, entry) -> entry.videoId == normalizedId }
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
    }

    internal fun parseExpireEpochMs(url: String?): Long? {
        if (url.isNullOrBlank()) return null
        val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
        for (pair in query.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            if (pair.substring(0, eqIdx) == "expire") {
                val seconds = pair.substring(eqIdx + 1).toLongOrNull() ?: return null
                if (seconds > 0L) return seconds * 1_000L
            }
        }
        return null
    }

    internal fun computeExpiryMs(streamUrl: String?, nowMs: Long): Long {
        val rawExpireMs = parseExpireEpochMs(streamUrl)
        if (rawExpireMs == null) return nowMs + DEFAULT_TTL_MS
        val safeTtlMs = (rawExpireMs - nowMs - EXPIRY_SAFETY_MARGIN_MS)
            .coerceIn(MIN_TTL_MS, MAX_TTL_MS)
        return nowMs + safeTtlMs
    }
}
