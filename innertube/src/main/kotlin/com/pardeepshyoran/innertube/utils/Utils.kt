package com.pardeepshyoran.innertube.utils

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.Runs
import com.pardeepshyoran.innertube.models.SectionListRenderer
import kotlin.coroutines.cancellation.CancellationException

private fun Runs?.matchesHeaderText(expected: String): Boolean {
    val target = expected.trim()
    val firstRunText = this?.runs?.firstOrNull()?.text?.trim()
    val fullText = this?.text?.trim()
    return firstRunText.equals(target, ignoreCase = true) ||
        fullText.equals(target, ignoreCase = true)
}

internal fun SectionListRenderer.findSectionByTitle(text: String): SectionListRenderer.Content? {
    return contents?.find { content ->
        val title = content
            .musicCarouselShelfRenderer
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.title
            ?: content
                .musicShelfRenderer
                ?.title

        title.matchesHeaderText(text)
    }
}

internal fun SectionListRenderer.findSectionByStrapline(text: String): SectionListRenderer.Content? {
    return contents?.find { content ->
        content
            .musicCarouselShelfRenderer
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.strapline
            .matchesHeaderText(text)
    }
}

internal fun SectionListRenderer.findSectionsByStrapline(text: String): List<SectionListRenderer.Content> {
    return contents?.filter { content ->
        content
            .musicCarouselShelfRenderer
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.strapline
            .matchesHeaderText(text)
    }.orEmpty()
}

internal inline fun <R> runCatchingNonCancellable(block: () -> R): Result<R>? {
    val result = runCatching(block)
    return when (result.exceptionOrNull()) {
        is CancellationException -> null
        else -> result
    }
}

infix operator fun <T : Innertube.Item> Innertube.ItemsPage<T>?.plus(other: Innertube.ItemsPage<T>) =
    other.copy(
        items = (this?.items?.plus(other.items ?: emptyList())
            ?: other.items)?.distinctBy(Innertube.Item::key)
    )

/**
 * Extracts aligned `(artistName, artistId)` pairs where both [Innertube.Info.name] and
 * `endpoint?.browseId` are non-null so `artistNames` and `artistIds` never misalign.
 */
fun List<Innertube.Info<out NavigationEndpoint.Endpoint.Browse>>?.alignedArtistNamesAndIds(): Pair<List<String>, List<String>>? {
    val entries = this ?: return null
    val names = ArrayList<String>(entries.size)
    val ids = ArrayList<String>(entries.size)
    for (author in entries) {
        val browseId = author.endpoint?.browseId ?: continue
        val name = author.name ?: continue
        names.add(name)
        ids.add(browseId)
    }
    return names to ids
}
