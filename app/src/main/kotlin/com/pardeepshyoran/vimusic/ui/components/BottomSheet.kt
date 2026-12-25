package com.pardeepshyoran.vimusic.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun BottomSheet(
    state: BottomSheetState,
    modifier: Modifier = Modifier,
    collapsedHorizontalPadding: Dp = 0.dp,
    collapsedBottomPadding: Dp = 0.dp,
    collapsedCornerRadius: Dp = 0.dp,
    expandedCornerRadius: Dp = 12.dp,
    onDismiss: (() -> Unit)? = null,
    collapsedContent: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val progress = state.progress
    val horizontalPadding = lerp(collapsedHorizontalPadding, 0.dp, progress)
    val bottomPadding = lerp(collapsedBottomPadding, 0.dp, progress)
    val cornerRadius = lerp(collapsedCornerRadius, expandedCornerRadius, progress)
    val clippedShape = remember(cornerRadius) {
        if (cornerRadius > 0.dp) RoundedCornerShape(cornerRadius) else null
    }
    val dismissScale = if (state.collapsedBound > state.dismissedBound && state.value < state.collapsedBound) {
        val ratio = ((state.value - state.dismissedBound) / (state.collapsedBound - state.dismissedBound))
            .coerceIn(0f, 1f)
        lerp(0.92f, 1f, ratio)
    } else {
        1f
    }
    val dismissAlpha = if (state.collapsedBound > state.dismissedBound && state.value < state.collapsedBound) {
        ((state.value - state.dismissedBound) / (state.collapsedBound - state.dismissedBound))
            .coerceIn(0f, 1f)
    } else {
        1f
    }

    Box(
        modifier = modifier
            .offset {
                val y = (state.expandedBound - state.value)
                    .roundToPx()
                    .coerceAtLeast(0)
                IntOffset(x = 0, y = y)
            }
            .padding(horizontal = horizontalPadding)
            .graphicsLayer {
                if (clippedShape != null) {
                    shape = clippedShape
                    clip = true
                } else {
                    clip = false
                }
                scaleX = dismissScale
                scaleY = dismissScale
                alpha = dismissAlpha
            }
            .pointerInput(state) {
                val velocityTracker = VelocityTracker()

                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPointerInputChange(change)
                        state.dispatchRawDelta(dragAmount)
                    },
                    onDragCancel = {
                        velocityTracker.resetTracking()
                        state.performFling(0f, onDismiss)
                    },
                    onDragEnd = {
                        val velocity = -velocityTracker.calculateVelocity().y
                        velocityTracker.resetTracking()
                        state.performFling(velocity, onDismiss)
                    }
                )
            }
            .fillMaxSize()
    ) {
        if (progress > 0f || state.value > state.collapsedBound) {
            BackHandler(onBack = state::collapseSoft)
            val contentAlpha = ((progress - 0.12f) / 0.35f).coerceIn(0f, 1f)
            val contentScale = lerp(0.96f, 1f, progress)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = contentAlpha
                        scaleX = contentScale
                        scaleY = contentScale
                    },
                content = content
            )
        }

        if (!state.isExpanded && (onDismiss == null || !state.isDismissed)) {
            val collapsedAlpha = (1f - progress / 0.35f).coerceIn(0f, 1f)
            val collapsedScale = lerp(1f, 0.96f, progress.coerceIn(0f, 0.35f) / 0.35f)
            val collapsedTranslationY = -12f * progress
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = collapsedAlpha
                        scaleX = collapsedScale
                        scaleY = collapsedScale
                        translationY = collapsedTranslationY.dp.toPx()
                    }
                    .then(
                        if (progress < 0.25f) {
                            Modifier.clickable(onClick = state::expandSoft)
                        } else {
                            Modifier
                        }
                    )
                    .fillMaxWidth()
                    .height(state.collapsedBound)
                    .padding(bottom = bottomPadding),
                content = collapsedContent
            )
        }
    }
}

@Stable
class BottomSheetState(
    draggableState: DraggableState,
    private val coroutineScope: CoroutineScope,
    private val animatable: Animatable<Dp, AnimationVector1D>,
    private val onAnchorChanged: (Int) -> Unit,
    initialCollapsedBound: Dp,
) : DraggableState by draggableState {
    private var collapsedBoundState by mutableStateOf(initialCollapsedBound)

    val collapsedBound: Dp
        get() = collapsedBoundState

    internal fun updateCollapsedBound(newBound: Dp) {
        if (collapsedBoundState != newBound) {
            collapsedBoundState = newBound
        }
    }
    val dismissedBound: Dp
        get() = animatable.lowerBound!!

    val expandedBound: Dp
        get() = animatable.upperBound!!

    val value by animatable.asState()

    val isDismissed by derivedStateOf {
        value == animatable.lowerBound!!
    }

    val isCollapsed by derivedStateOf {
        value == collapsedBound
    }

    val isExpanded by derivedStateOf {
        value == animatable.upperBound
    }

    val progress by derivedStateOf {
        val upperBound = animatable.upperBound!!
        val range = upperBound - collapsedBound
        if (upperBound <= collapsedBound) {
            0f
        } else {
            (1f - (upperBound - animatable.value) / range).coerceIn(0f, 1f)
        }
    }

    fun collapse(animationSpec: AnimationSpec<Dp>) {
        onAnchorChanged(collapsedAnchor)
        coroutineScope.launch {
            animatable.animateTo(collapsedBound, animationSpec)
        }
    }

    fun expand(animationSpec: AnimationSpec<Dp>) {
        onAnchorChanged(expandedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.upperBound!!, animationSpec)
        }
    }

    private fun collapse() {
        collapse(PillMotion.SheetSpring)
    }

    private fun expand() {
        expand(PillMotion.SheetSpring)
    }

    fun collapseSoft() {
        collapse(PillMotion.SheetSpring)
    }

    fun expandSoft() {
        expand(PillMotion.SheetSpring)
    }

    fun dismiss() {
        onAnchorChanged(dismissedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.lowerBound!!, PillMotion.SheetSpring)
        }
    }

    fun dismissSoft() {
        onAnchorChanged(dismissedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.lowerBound!!, PillMotion.SheetSpring)
        }
    }

    fun snapTo(value: Dp) {
        coroutineScope.launch {
            animatable.snapTo(value)
        }
    }

    fun performFling(velocity: Float, onDismiss: (() -> Unit)?) {
        if (velocity > 250) {
            expand()
        } else if (velocity < -250) {
            if (value < collapsedBound && onDismiss != null) {
                dismiss()
                onDismiss.invoke()
            } else {
                collapse()
            }
        } else {
            val l0 = dismissedBound
            val l1 = dismissedBound + (collapsedBound - dismissedBound) / 2
            val l2 = collapsedBound + (expandedBound - collapsedBound) / 2
            val l3 = expandedBound

            when (value) {
                in l0..l1 -> {
                    if (onDismiss != null) {
                        dismiss()
                        onDismiss.invoke()
                    } else {
                        collapse()
                    }
                }
                in l1..l2 -> collapse()
                in l2..l3 -> expand()
                else -> Unit
            }
        }
    }

    val preUpPostDownNestedScrollConnection
        get() = object : NestedScrollConnection {
            var isTopReached = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isExpanded && available.y < 0) {
                    isTopReached = false
                }

                return if (isTopReached && available.y < 0 && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!isTopReached) {
                    isTopReached = consumed.y == 0f && available.y > 0
                }

                return if (isTopReached && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val wasTopReached = isTopReached
                isTopReached = false
                if (!wasTopReached) return Velocity.Zero

                // Don't hijack upward flings when the sheet is already fully expanded
                if (isExpanded && available.y < 0f) return Velocity.Zero

                val velocity = -available.y
                performFling(velocity, null)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                isTopReached = false
                return Velocity.Zero
            }
        }
}

const val expandedAnchor = 2
const val collapsedAnchor = 1
const val dismissedAnchor = 0

@Composable
fun rememberBottomSheetState(
    dismissedBound: Dp,
    expandedBound: Dp,
    collapsedBound: Dp = dismissedBound,
    initialAnchor: Int = dismissedAnchor
): BottomSheetState {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var previousAnchor by rememberSaveable {
        mutableStateOf(initialAnchor)
    }

    val animatable = remember(coroutineScope) {
        val initialValue = when (previousAnchor) {
            expandedAnchor -> expandedBound
            collapsedAnchor -> collapsedBound
            dismissedAnchor -> dismissedBound
            else -> error("Unknown BottomSheet anchor")
        }

        Animatable(initialValue, Dp.VectorConverter).also {
            it.updateBounds(dismissedBound.coerceAtMost(expandedBound), expandedBound)
        }
    }

    val state = remember(animatable, coroutineScope, density) {
        BottomSheetState(
            draggableState = DraggableState { delta ->
                coroutineScope.launch {
                    animatable.snapTo(animatable.value - with(density) { delta.toDp() })
                }
            },
            onAnchorChanged = { previousAnchor = it },
            coroutineScope = coroutineScope,
            animatable = animatable,
            initialCollapsedBound = collapsedBound
        )
    }

    SideEffect {
        val prevLower = animatable.lowerBound
        val prevUpper = animatable.upperBound
        val prevCollapsed = state.collapsedBound
        val lower = dismissedBound.coerceAtMost(expandedBound)
        val upper = expandedBound
        val clampedCollapsed = collapsedBound.coerceIn(lower, upper)
        animatable.updateBounds(lower, upper)
        state.updateCollapsedBound(clampedCollapsed)
        val wasAtAnchor = animatable.value == prevLower ||
            animatable.value == prevCollapsed ||
            animatable.value == prevUpper
        val anchorTarget = when (previousAnchor) {
            expandedAnchor -> upper
            collapsedAnchor -> clampedCollapsed
            dismissedAnchor -> lower
            else -> animatable.value.coerceIn(lower, upper)
        }
        if (!animatable.isRunning && animatable.value != anchorTarget &&
            (wasAtAnchor || animatable.value !in lower..upper)
        ) {
            coroutineScope.launch {
                animatable.snapTo(anchorTarget)
            }
        }
    }

    return state
}
