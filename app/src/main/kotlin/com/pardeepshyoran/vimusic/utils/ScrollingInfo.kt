package com.pardeepshyoran.vimusic.utils

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

data class ScrollingInfo(
    val isScrollingDown: Boolean = false,
    val isFar: Boolean = false
) {
    fun and(condition: Boolean) =
//        copy(isScrollingDown = isScrollingDown && condition, isFar = isFar && condition)
        if (condition) this else copy(isScrollingDown = !isScrollingDown, isFar = !isFar)
}

@Composable
private fun rememberScrollDirectionInfo(
    key: Any,
    indexProvider: () -> Int,
    scrollOffsetProvider: () -> Int,
    isFarProvider: () -> Boolean
): ScrollingInfo {
    var scrollingInfo by remember(key) {
        mutableStateOf(
            ScrollingInfo(
                isScrollingDown = false,
                isFar = isFarProvider()
            )
        )
    }

    LaunchedEffect(key) {
        var previousIndex = indexProvider()
        var previousScrollOffset = scrollOffsetProvider()

        snapshotFlow {
            Triple(
                indexProvider(),
                scrollOffsetProvider(),
                isFarProvider()
            )
        }.collect { (currentIndex, currentScrollOffset, isFar) ->
            val isScrollingDown = when {
                currentIndex != previousIndex -> currentIndex > previousIndex
                currentScrollOffset != previousScrollOffset -> currentScrollOffset > previousScrollOffset
                else -> scrollingInfo.isScrollingDown
            }
            previousIndex = currentIndex
            previousScrollOffset = currentScrollOffset
            scrollingInfo = ScrollingInfo(isScrollingDown = isScrollingDown, isFar = isFar)
        }
    }

    return scrollingInfo
}

@Composable
fun LazyListState.scrollingInfo(): ScrollingInfo = rememberScrollDirectionInfo(
    key = this,
    indexProvider = ::firstVisibleItemIndex,
    scrollOffsetProvider = ::firstVisibleItemScrollOffset,
    isFarProvider = { firstVisibleItemIndex > layoutInfo.visibleItemsInfo.size }
)

@Composable
fun LazyGridState.scrollingInfo(): ScrollingInfo = rememberScrollDirectionInfo(
    key = this,
    indexProvider = ::firstVisibleItemIndex,
    scrollOffsetProvider = ::firstVisibleItemScrollOffset,
    isFarProvider = { firstVisibleItemIndex > layoutInfo.visibleItemsInfo.size }
)

@Composable
fun ScrollState.scrollingInfo(): ScrollingInfo = rememberScrollDirectionInfo(
    key = this,
    indexProvider = { 0 },
    scrollOffsetProvider = ::value,
    isFarProvider = { false }
)
