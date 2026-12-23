package com.pardeepshyoran.vimusic.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

fun findLyricsIndex(
    sentences: List<Pair<Long, String>>,
    positionMs: Long,
    offsetMs: Long = 0L,
): Int {
    if (sentences.isEmpty()) return 0
    val adjustedPosition = positionMs + offsetMs
    var index = -1
    for (item in sentences) {
        if (item.first > adjustedPosition) break
        index++
    }
    return index.coerceAtLeast(0)
}

fun seekPositionForSentence(
    sentences: List<Pair<Long, String>>,
    index: Int,
    offsetMs: Long = 0L,
): Long? = sentences.getOrNull(index)?.first?.minus(offsetMs)?.coerceAtLeast(0L)

class SynchronizedLyrics(
    val sentences: List<Pair<Long, String>>,
    private val offsetMsProvider: () -> Long = { 0L },
    private val positionProvider: () -> Long,
) {
    var index by mutableStateOf(currentIndex)
        private set

    private val currentIndex: Int
        get() = findLyricsIndex(sentences, positionProvider(), offsetMsProvider())

    fun update(): Boolean {
        val newIndex = currentIndex
        return if (newIndex != index) {
            index = newIndex
            true
        } else {
            false
        }
    }
}
