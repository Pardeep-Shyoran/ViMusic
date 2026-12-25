package com.pardeepshyoran.vimusic.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val OVER_DRAG_FACTOR = 0.2f
private const val DISMISS_THRESHOLD_FRACTION = 0.30f
private const val DISMISS_VELOCITY_THRESHOLD_PX = 900f

val LocalMenuState = staticCompositionLocalOf { MenuState() }

val LocalMenuDismissController = compositionLocalOf<MenuDismissController?> { null }

@Stable
class MenuState {
    var isDisplayed by mutableStateOf(false)
        private set

    var content by mutableStateOf<@Composable () -> Unit>({})
        private set

    fun display(content: @Composable () -> Unit) {
        this.content = content
        isDisplayed = true
    }

    fun hide() {
        isDisplayed = false
    }
}

@Stable
class MenuDismissController internal constructor(
    private val maxOverDragPx: Float,
    private val onStartDrag: () -> Unit,
    private val onDragDelta: (Float) -> Unit,
    private val onDragEnd: (Float) -> Unit,
    private val onDismissRequested: (Float) -> Unit,
    private val currentOffsetProvider: () -> Float,
    private val sheetHeightProvider: () -> Float,
    private val hasEnteredProvider: () -> Boolean,
    private val settleToRest: () -> Unit,
    private val onPreScrollDrag: (Float) -> Float,
    private val onPostScrollDrag: (Float) -> Float,
) {
    val dismissProgress: Float
        get() {
            if (!hasEnteredProvider()) return 1f
            val height = sheetHeightProvider()
            if (height <= 0f) return 0f
            return (currentOffsetProvider() / height).coerceIn(0f, 1f)
        }

    val sheetCornerRadius: Dp
        get() = lerp(20.dp, 28.dp, dismissProgress)

    fun onHeaderDragStart() {
        onStartDrag()
    }

    fun onHeaderDrag(deltaY: Float) {
        onDragDelta(deltaY)
    }

    fun onHeaderDragEnd(velocityY: Float) {
        onDragEnd(velocityY)
    }

    fun dismiss(initialVelocity: Float = 0f) {
        onDismissRequested(initialVelocity)
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            val consumedY = onPreScrollDrag(available.y)
            return if (consumedY != 0f) Offset(0f, consumedY) else Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            val consumedY = onPostScrollDrag(available.y)
            return if (consumedY != 0f) Offset(0f, consumedY) else Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val offset = currentOffsetProvider()
            return when {
                offset > 0f -> {
                    onDragEnd(available.y)
                    available
                }
                offset < 0f -> {
                    settleToRest()
                    available
                }
                else -> Velocity.Zero
            }
        }
    }
}

@Composable
fun BottomSheetMenu(
    state: MenuState,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val maxOverDragPx = with(density) { 24.dp.toPx() }

    val offsetPx = remember { Animatable(0f) }
    var rawDragOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var lastDismissTarget by remember { mutableFloatStateOf(0f) }
    var isComposed by remember { mutableStateOf(state.isDisplayed) }
    var hasEntered by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }
    var currentAnimJob by remember { mutableStateOf<Job?>(null) }
    var renderedContent by remember { mutableStateOf(state.content) }

    val currentOffset: () -> Float = {
        if (isDragging) rawDragOffset else offsetPx.value
    }

    val setDragOffset: (Float) -> Unit = { target ->
        currentAnimJob?.cancel()
        rawDragOffset = target
        isDragging = true
    }

    val animateToRest: () -> Unit = {
        val startOffset = currentOffset()
        currentAnimJob?.cancel()
        currentAnimJob = coroutineScope.launch {
            if (isDragging) {
                offsetPx.snapTo(startOffset)
                isDragging = false
            }
            rawDragOffset = 0f
            offsetPx.animateTo(
                targetValue = 0f,
                animationSpec = PillMotion.FloatSpring
            )
        }
    }

    val launchDismissAnimation: (Float) -> Unit = { initialVelocity ->
        val startOffset = currentOffset()
        currentAnimJob?.cancel()
        currentAnimJob = coroutineScope.launch {
            if (isDragging) {
                offsetPx.snapTo(startOffset)
                isDragging = false
            }
            val target = sheetHeightPx.coerceAtLeast(1f)
            lastDismissTarget = target
            if (sheetHeightPx > 0f) {
                offsetPx.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    initialVelocity = initialVelocity
                )
            }
            rawDragOffset = target
            state.hide()
            isComposed = false
            hasEntered = false
            isDismissing = false
            lastDismissTarget = 0f
        }
    }

    val animateDismiss: (Float) -> Unit = { initialVelocity ->
        if (!isDismissing && isComposed) {
            isDismissing = true
            launchDismissAnimation(initialVelocity)
        }
    }

    val controller = remember(maxOverDragPx, coroutineScope, state) {
        MenuDismissController(
            maxOverDragPx = maxOverDragPx,
            onStartDrag = {
                if (!isDismissing) {
                    currentAnimJob?.cancel()
                    rawDragOffset = offsetPx.value
                    isDragging = true
                }
            },
            onDragDelta = { deltaY ->
                if (!isDismissing) {
                    if (!isDragging) {
                        currentAnimJob?.cancel()
                        rawDragOffset = offsetPx.value
                        isDragging = true
                    }
                    val current = rawDragOffset
                    val maxDown = sheetHeightPx.coerceAtLeast(1f)
                    val next = if (deltaY < 0f && current <= 0f) {
                        (current + deltaY * OVER_DRAG_FACTOR).coerceAtLeast(-maxOverDragPx)
                    } else {
                        (current + deltaY).coerceIn(-maxOverDragPx, maxDown)
                    }
                    setDragOffset(next)
                }
            },
            onDragEnd = { velocityY ->
                if (!isDismissing) {
                    val current = currentOffset()
                    val shouldDismiss = sheetHeightPx > 0f && (
                        velocityY > DISMISS_VELOCITY_THRESHOLD_PX ||
                            current > sheetHeightPx * DISMISS_THRESHOLD_FRACTION
                        )
                    if (shouldDismiss) {
                        animateDismiss(velocityY)
                    } else {
                        animateToRest()
                    }
                }
            },
            onDismissRequested = { initialVelocity ->
                animateDismiss(initialVelocity)
            },
            currentOffsetProvider = currentOffset,
            sheetHeightProvider = { sheetHeightPx },
            hasEnteredProvider = { hasEntered },
            settleToRest = animateToRest,
            onPreScrollDrag = { deltaY ->
                if (isDismissing) return@MenuDismissController 0f
                val current = currentOffset()
                when {
                    // Pushing a pulled-down sheet back up before letting inner scroll continue
                    current > 0f && deltaY < 0f -> {
                        if (!isDragging) {
                            currentAnimJob?.cancel()
                            rawDragOffset = offsetPx.value
                            isDragging = true
                        }
                        val next = (rawDragOffset + deltaY).coerceAtLeast(0f)
                        val consumed = next - rawDragOffset
                        setDragOffset(next)
                        consumed
                    }
                    // Returning from upward over-drag rubber band back to resting 0f
                    current < 0f && deltaY > 0f -> {
                        if (!isDragging) {
                            currentAnimJob?.cancel()
                            rawDragOffset = offsetPx.value
                            isDragging = true
                        }
                        val next = (rawDragOffset + deltaY).coerceAtMost(0f)
                        val consumed = next - rawDragOffset
                        setDragOffset(next)
                        consumed
                    }
                    else -> 0f
                }
            },
            onPostScrollDrag = { deltaY ->
                if (isDismissing) return@MenuDismissController 0f
                when {
                    // Pulling down when inner scroll is already at top
                    deltaY > 0f -> {
                        if (!isDragging) {
                            currentAnimJob?.cancel()
                            rawDragOffset = offsetPx.value
                            isDragging = true
                        }
                        val maxDown = sheetHeightPx.coerceAtLeast(1f)
                        val next = (rawDragOffset + deltaY).coerceAtMost(maxDown)
                        val consumed = next - rawDragOffset
                        if (consumed != 0f) {
                            setDragOffset(next)
                        }
                        consumed
                    }
                    // Upward over-drag resistance when inner scroll cannot scroll further
                    deltaY < 0f -> {
                        if (!isDragging) {
                            currentAnimJob?.cancel()
                            rawDragOffset = offsetPx.value
                            isDragging = true
                        }
                        val current = rawDragOffset
                        val next = (current + deltaY * OVER_DRAG_FACTOR).coerceAtLeast(-maxOverDragPx)
                        if (next != current) {
                            setDragOffset(next)
                            deltaY
                        } else {
                            0f
                        }
                    }
                    else -> 0f
                }
            }
        )
    }

    LaunchedEffect(sheetHeightPx) {
        if (isDismissing && sheetHeightPx > 0f && sheetHeightPx != lastDismissTarget) {
            launchDismissAnimation(offsetPx.velocity)
        }
    }

    LaunchedEffect(state.isDisplayed, state.content) {
        if (state.isDisplayed) {
            renderedContent = state.content
            if (!isComposed) {
                isComposed = true
                hasEntered = false
                isDismissing = false
                isDragging = false
                rawDragOffset = 0f
            } else if (isDismissing) {
                isDismissing = false
                animateToRest()
            }
        } else if (isComposed && !isDismissing) {
            animateDismiss(0f)
        }
    }

    LaunchedEffect(isComposed, state.isDisplayed, sheetHeightPx) {
        if (isComposed && state.isDisplayed && !isDismissing && !hasEntered && sheetHeightPx > 0f) {
            currentAnimJob?.cancel()
            offsetPx.snapTo(sheetHeightPx)
            rawDragOffset = sheetHeightPx
            hasEntered = true
            currentAnimJob = coroutineScope.launch {
                rawDragOffset = 0f
                offsetPx.animateTo(
                    targetValue = 0f,
                    animationSpec = PillMotion.FloatSpring
                )
            }
        }
    }

    if (isComposed) {
        BackHandler(enabled = !isDismissing) {
            controller.dismiss()
        }

        Spacer(
            modifier = Modifier
                .pointerInput(controller) {
                    detectTapGestures {
                        controller.dismiss()
                    }
                }
                .graphicsLayer {
                    alpha = (1f - controller.dismissProgress).coerceIn(0f, 1f)
                }
                .background(Color.Black.copy(alpha = 0.5f))
                .fillMaxSize()
        )

        CompositionLocalProvider(LocalMenuDismissController provides controller) {
            Box(
                modifier = modifier
                    .onSizeChanged { size ->
                        val newHeight = size.height.toFloat()
                        if (newHeight > 0f && newHeight != sheetHeightPx) {
                            sheetHeightPx = newHeight
                        }
                    }
                    .graphicsLayer {
                        translationY = if (!hasEntered) {
                            size.height
                        } else {
                            currentOffset()
                        }
                    }
            ) {
                renderedContent()
            }
        }
    }
}
