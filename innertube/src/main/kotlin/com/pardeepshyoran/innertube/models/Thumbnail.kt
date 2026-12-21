package com.pardeepshyoran.innertube.models

import java.util.Locale
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Serializable
data class Thumbnail(
    val url: String = "",
    val height: Int? = null,
    val width: Int? = null,
) {
    private val normalizedUrl: String
        get() = normalizeHttpsUrl(url)

    val isResizable: Boolean
        get() {
            val host = normalizedUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)
            return host != "i.ytimg.com" && host != "i9.ytimg.com"
        }

    fun size(size: Int): String {
        val normalized = normalizedUrl
        val host = normalized.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)
        val suffixIndex = normalized.indexOfAny(charArrayOf('?', '#'))
        val basePart = if (suffixIndex >= 0) normalized.substring(0, suffixIndex) else normalized
        val suffixPart = if (suffixIndex >= 0) normalized.substring(suffixIndex) else ""

        return when (host) {
            "lh3.googleusercontent.com",
            "yt3.googleusercontent.com" ->
                "${stripTrailingResizeParam(basePart)}=w$size-h$size-l90-rj$suffixPart"
            "yt3.ggpht.com" ->
                "${stripTrailingResizeParam(basePart)}=s$size$suffixPart"
            "i.ytimg.com",
            "i9.ytimg.com" ->
                basePart
                    .replace("/default.jpg", "/hqdefault.jpg")
                    .replace("/mqdefault.jpg", "/hqdefault.jpg")
            else -> normalized
        }
    }
}

private fun normalizeHttpsUrl(rawUrl: String): String = when {
    rawUrl.startsWith("//") -> "https:$rawUrl"
    rawUrl.startsWith("http://", ignoreCase = true) -> "https://${rawUrl.substring(7)}"
    else -> rawUrl
}

private fun stripTrailingResizeParam(basePart: String): String {
    val lastSlash = basePart.lastIndexOf('/')
    val eqIndex = basePart.indexOf('=', startIndex = (lastSlash + 1).coerceAtLeast(0))
    return if (eqIndex >= 0) basePart.substring(0, eqIndex) else basePart
}

/**
 * Picks the highest-resolution thumbnail by pixel area, falling back to the last entry when
 * dimensions are missing (Innertube orders thumbnail lists smallest-to-largest).
 */
fun List<Thumbnail>.maxResolutionOrNull(): Thumbnail? =
    maxWithOrNull(
        compareBy<Thumbnail> {
            val width = it.width ?: 0
            val height = it.height ?: 0
            if (width > 0 && height > 0) width.toLong() * height.toLong() else maxOf(width, height).toLong()
        }
    )?.takeIf { (it.width ?: 0) > 0 || (it.height ?: 0) > 0 } ?: lastOrNull()

fun ThumbnailRenderer.maxResolutionOrNull(): Thumbnail? =
    musicThumbnailRenderer?.thumbnail?.thumbnails?.maxResolutionOrNull()
