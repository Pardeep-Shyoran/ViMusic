package com.pardeepshyoran.compose.reordering

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.Modifier

@ExperimentalFoundationApi
fun Modifier.animateItemPlacement(
    scope: LazyItemScope,
    reorderingState: ReorderingState,
): Modifier = with(scope) {
    if (reorderingState.draggingIndex == -1) animateItem() else this@animateItemPlacement
}
