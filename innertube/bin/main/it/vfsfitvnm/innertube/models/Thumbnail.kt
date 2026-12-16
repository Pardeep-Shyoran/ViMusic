package it.vfsfitvnm.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class Thumbnail(
    val url: String,
    val height: Int?,
    val width: Int?
) {
    val isResizable: Boolean
        get() = !url.startsWith("https://i.ytimg.com") &&
            !url.startsWith("https://i9.ytimg.com")

    fun size(size: Int): String {
        return when {
            url.startsWith("https://lh3.googleusercontent.com") ||
                url.startsWith("https://yt3.googleusercontent.com") ->
                "${url.substringBefore('=')}=w$size-h$size-l90-rj"
            url.startsWith("https://yt3.ggpht.com") ->
                "${url.substringBefore('=')}=s$size"
            url.startsWith("https://i.ytimg.com") ||
                url.startsWith("https://i9.ytimg.com") ->
                url.substringBefore('?')
                    .replace("/default.jpg", "/hqdefault.jpg")
                    .replace("/mqdefault.jpg", "/hqdefault.jpg")
            else -> url
        }
    }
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
