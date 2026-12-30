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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal val AnchorEpsilon = 0.5.dp

internal data class BottomSheetBounds(
    val dismissed: Dp,
    val collapsed: Dp,
    val expanded: Dp
)

internal fun clampBottomSheetBounds(
    dismissedBound: Dp,
    collapsedBound: Dp,
    expandedBound: Dp
): BottomSheetBounds {
    val upper = expandedBound.coerceAtLeast(0.dp)
    val lower = dismissedBound.coerceIn(0.dp, upper)
    val collapsed = collapsedBound.coerceIn(lower, upper)
    return BottomSheetBounds(dismissed = lower, collapsed = collapsed, expanded = upper)
}

internal fun anchorTarget(anchor: Int, bounds: BottomSheetBounds): Dp = when (anchor) {
    expandedAnchor -> bounds.expanded
    collapsedAnchor -> bounds.collapsed
    dismissedAnchor -> bounds.dismissed
    else -> bounds.collapsed
}

internal fun isWithinAnchorEpsilon(value: Dp, target: Dp, epsilon: Dp = AnchorEpsilon): Boolean =
    abs(value.value - target.value) <= epsilon.value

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

    DisposableEffect(state) {
        onDispose {
            state.setDragging(false)
        }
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
                    onDragStart = {
                        state.setDragging(true)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPointerInputChange(change)
                        state.dispatchRawDelta(dragAmount)
                    },
                    onDragCancel = {
                        velocityTracker.resetTracking()
                        state.setDragging(false)
                        state.performFling(0f, onDismiss)
                    },
                    onDragEnd = {
                        val velocity = -velocityTracker.calculateVelocity().y
                        velocityTracker.resetTracking()
                        state.setDragging(false)
                        state.performFling(velocity, onDismiss)
                    }
                )
            }
            .fillMaxSize()
    ) {
        if ((progress > 0.01f || state.value > state.collapsedBound + AnchorEpsilon) && !state.isDismissed) {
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

        if (!state.isExpanded && progress < 0.35f && (onDismiss == null || !state.isDismissed)) {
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
    initialDismissedBound: Dp = animatable.lowerBound ?: 0.dp,
    initialExpandedBound: Dp = animatable.upperBound ?: initialCollapsedBound,
) : DraggableState by draggableState {
    private var dismissedBoundState by mutableStateOf(initialDismissedBound)
    private var collapsedBoundState by mutableStateOf(initialCollapsedBound)
    private var expandedBoundState by mutableStateOf(initialExpandedBound)
    private var activeAnimationJob: Job? = null

    internal var isDragging by mutableStateOf(false)
        private set

    val collapsedBound: Dp
        get() = collapsedBoundState

    val dismissedBound: Dp
        get() = dismissedBoundState

    val expandedBound: Dp
        get() = expandedBoundState

    internal val currentBounds: BottomSheetBounds
        get() = BottomSheetBounds(
            dismissed = dismissedBoundState,
            collapsed = collapsedBoundState,
            expanded = expandedBoundState
        )

    internal fun setDragging(dragging: Boolean) {
        if (dragging) {
            cancelAnimation()
        }
        isDragging = dragging
    }

    internal fun cancelAnimation() {
        activeAnimationJob?.cancel()
        activeAnimationJob = null
    }

    internal fun updateBounds(bounds: BottomSheetBounds): Boolean {
        val changed = dismissedBoundState != bounds.dismissed ||
            collapsedBoundState != bounds.collapsed ||
            expandedBoundState != bounds.expanded ||
            animatable.lowerBound != bounds.dismissed ||
            animatable.upperBound != bounds.expanded
        animatable.updateBounds(bounds.dismissed, bounds.expanded)
        if (dismissedBoundState != bounds.dismissed) {
            dismissedBoundState = bounds.dismissed
        }
        if (collapsedBoundState != bounds.collapsed) {
            collapsedBoundState = bounds.collapsed
        }
        if (expandedBoundState != bounds.expanded) {
            expandedBoundState = bounds.expanded
        }
        return changed
    }

    internal suspend fun snapToAnchorImmediate(anchor: Int, target: Dp) {
        cancelAnimation()
        onAnchorChanged(anchor)
        animatable.snapTo(target.coerceIn(dismissedBound, expandedBound))
    }

    internal fun reconcileToAnchorOnResume(anchor: Int) {
        if (isDragging) return
        val bounds = currentBounds
        if (bounds.expanded <= 0.dp) return
        val target = anchorTarget(anchor, bounds)
        if (!isWithinAnchorEpsilon(value, target)) {
            cancelAnimation()
            activeAnimationJob = coroutineScope.launch {
                onAnchorChanged(anchor)
                animatable.snapTo(target)
            }
        }
    }

    val value by animatable.asState()

    val isDismissed by derivedStateOf {
        isWithinAnchorEpsilon(value, dismissedBound)
    }

    val isCollapsed by derivedStateOf {
        isWithinAnchorEpsilon(value, collapsedBound)
    }

    val isExpanded by derivedStateOf {
        isWithinAnchorEpsilon(value, expandedBound)
    }

    val progress by derivedStateOf {
        val upperBound = expandedBound
        val lower = collapsedBound
        val range = upperBound - lower
        if (upperBound <= lower) {
            0f
        } else {
            (1f - (upperBound - value) / range).coerceIn(0f, 1f)
        }
    }

    fun collapse(animationSpec: AnimationSpec<Dp>) {
        cancelAnimation()
        onAnchorChanged(collapsedAnchor)
        val target = collapsedBound
        activeAnimationJob = coroutineScope.launch {
            animatable.animateTo(target, animationSpec)
        }
    }

    fun expand(animationSpec: AnimationSpec<Dp>) {
        cancelAnimation()
        onAnchorChanged(expandedAnchor)
        val target = expandedBound
        activeAnimationJob = coroutineScope.launch {
            animatable.animateTo(target, animationSpec)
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
        cancelAnimation()
        onAnchorChanged(dismissedAnchor)
        val target = dismissedBound
        activeAnimationJob = coroutineScope.launch {
            animatable.animateTo(target, PillMotion.SheetSpring)
        }
    }

    fun dismissSoft() {
        cancelAnimation()
        onAnchorChanged(dismissedAnchor)
        val target = dismissedBound
        activeAnimationJob = coroutineScope.launch {
            animatable.animateTo(target, PillMotion.SheetSpring)
        }
    }

    fun snapTo(value: Dp) {
        cancelAnimation()
        val clamped = value.coerceIn(dismissedBound, expandedBound)
        val matchedAnchor = when {
            isWithinAnchorEpsilon(clamped, expandedBound) -> expandedAnchor
            isWithinAnchorEpsilon(clamped, collapsedBound) -> collapsedAnchor
            isWithinAnchorEpsilon(clamped, dismissedBound) -> dismissedAnchor
            else -> null
        }
        if (matchedAnchor != null) {
            onAnchorChanged(matchedAnchor)
        }
        activeAnimationJob = coroutineScope.launch {
            animatable.snapTo(clamped)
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
                    cancelAnimation()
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
                    cancelAnimation()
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
    val latestDensity by rememberUpdatedState(density)
    val coroutineScope = rememberCoroutineScope()

    var previousAnchor by rememberSaveable {
        mutableStateOf(initialAnchor)
    }
    val latestPreviousAnchor by rememberUpdatedState(previousAnchor)

    val initialBounds = clampBottomSheetBounds(dismissedBound, collapsedBound, expandedBound)

    val animatable = remember(coroutineScope) {
        val initialValue = anchorTarget(previousAnchor, initialBounds)

        Animatable(initialValue, Dp.VectorConverter).also {
            it.updateBounds(initialBounds.dismissed, initialBounds.expanded)
        }
    }

    val state = remember(animatable, coroutineScope) {
        BottomSheetState(
            draggableState = DraggableState { delta ->
                coroutineScope.launch {
                    animatable.snapTo(animatable.value - with(latestDensity) { delta.toDp() })
                }
            },
            onAnchorChanged = { previousAnchor = it },
            coroutineScope = coroutineScope,
            animatable = animatable,
            initialCollapsedBound = initialBounds.collapsed,
            initialDismissedBound = initialBounds.dismissed,
            initialExpandedBound = initialBounds.expanded
        )
    }

    LaunchedEffect(dismissedBound, collapsedBound, expandedBound) {
        if (expandedBound <= 0.dp) return@LaunchedEffect
        val bounds = clampBottomSheetBounds(dismissedBound, collapsedBound, expandedBound)
        val boundsChanged = state.updateBounds(bounds)
        val target = anchorTarget(latestPreviousAnchor, bounds)
        if (!state.isDragging && (boundsChanged || !isWithinAnchorEpsilon(state.value, target))) {
            state.snapToAnchorImmediate(latestPreviousAnchor, target)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.reconcileToAnchorOnResume(latestPreviousAnchor)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return state
}
