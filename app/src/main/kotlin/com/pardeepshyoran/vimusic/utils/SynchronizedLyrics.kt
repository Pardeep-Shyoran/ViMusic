package com.pardeepshyoran.vimusic.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

fun findLyricsIndex(sentences: List<Pair<Long, String>>, positionMs: Long): Int {
    if (sentences.isEmpty()) return 0
    var index = -1
    for (item in sentences) {
        if (item.first > positionMs) break
        index++
    }
    return index.coerceAtLeast(0)
}

fun seekPositionForSentence(sentences: List<Pair<Long, String>>, index: Int): Long? =
    sentences.getOrNull(index)?.first?.coerceAtLeast(0L)

class SynchronizedLyrics(val sentences: List<Pair<Long, String>>, private val positionProvider: () -> Long) {
    var index by mutableStateOf(currentIndex)
        private set

    private val currentIndex: Int
        get() = findLyricsIndex(sentences, positionProvider())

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
