package com.pardeepshyoran.vimusic.utils

import com.pardeepshyoran.innertube.Innertube

fun <T> filterUniqueSuggestions(
    candidates: List<T>,
    currentId: String?,
    queuedIds: Set<String>,
    seenIds: MutableSet<String> = HashSet(),
    idOf: (T) -> String?
): List<T> {
    if (candidates.isEmpty()) return emptyList()
    val result = ArrayList<T>(candidates.size)
    for (item in candidates) {
        val id = idOf(item)
        if (id.isNullOrBlank()) continue
        if (id == currentId) continue
        if (id in queuedIds) continue
        if (!seenIds.add(id)) continue
        result.add(item)
    }
    return result
}

fun filterUniqueSongItems(
    items: List<Innertube.SongItem>?,
    currentId: String? = null,
    queuedIds: Set<String> = emptySet(),
    seenIds: MutableSet<String> = HashSet()
): List<Innertube.SongItem> {
    if (items.isNullOrEmpty()) return emptyList()
    return filterUniqueSuggestions(
        candidates = items,
        currentId = currentId,
        queuedIds = queuedIds,
        seenIds = seenIds,
        idOf = { it.info?.endpoint?.videoId }
    )
}

fun shouldTriggerAutoRadio(
    autoQueueEnabled: Boolean,
    hasActiveRadio: Boolean,
    isRadioJobActive: Boolean,
    mediaItemCount: Int,
    currentMediaItemIndex: Int,
    thresholdRemaining: Int = 3
): Boolean =
    autoQueueEnabled &&
        !hasActiveRadio &&
        !isRadioJobActive &&
        mediaItemCount > 0 &&
        currentMediaItemIndex >= 0 &&
        (mediaItemCount - currentMediaItemIndex <= thresholdRemaining)

fun selectAutoRadioSeedId(
    queuedIds: List<String>,
    currentMediaItemIndex: Int
): String? =
    queuedIds.lastOrNull()?.takeIf { it.isNotBlank() }
        ?: queuedIds.getOrNull(currentMediaItemIndex)?.takeIf { it.isNotBlank() }
