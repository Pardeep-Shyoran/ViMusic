package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.semiBold
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@PublishedApi
internal data class RailTabBounds(
    val top: Float,
    val bottom: Float,
    val width: Float
) {
    val centerY: Float get() = (top + bottom) * 0.5f
}

@Composable
@PublishedApi
internal fun NavigationRailElasticPill(
    itemBounds: SnapshotStateMap<Int, RailTabBounds>,
    activeIndex: Int,
    isDragging: Boolean,
    dragFingerY: Float?,
    useGlassPill: Boolean,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette
    val density = LocalDensity.current

    val topAnim = remember { Animatable(0f) }
    val bottomAnim = remember { Animatable(0f) }
    val widthAnim = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val targetBounds = itemBounds[activeIndex]

    val dragTargetBounds = if (isDragging && dragFingerY != null && itemBounds.isNotEmpty()) {
        val sorted = itemBounds.entries.sortedBy { it.value.centerY }
        when {
            sorted.size == 1 -> sorted[0].value
            dragFingerY <= sorted.first().value.centerY -> sorted.first().value
            dragFingerY >= sorted.last().value.centerY -> sorted.last().value
            else -> {
                var lower = sorted.first().value
                var upper = sorted.last().value
                for (i in 0 until sorted.lastIndex) {
                    val a = sorted[i].value
                    val b = sorted[i + 1].value
                    if (dragFingerY in a.centerY..b.centerY) {
                        lower = a
                        upper = b
                        break
                    }
                }
                val span = (upper.centerY - lower.centerY).coerceAtLeast(1f)
                val fraction = ((dragFingerY - lower.centerY) / span).coerceIn(0f, 1f)
                RailTabBounds(
                    top = lerp(lower.top, upper.top, fraction),
                    bottom = lerp(lower.bottom, upper.bottom, fraction),
                    width = lerp(lower.width, upper.width, fraction)
                )
            }
        }
    } else {
        null
    }

    LaunchedEffect(targetBounds, isDragging, dragTargetBounds) {
        val goal = dragTargetBounds ?: targetBounds ?: return@LaunchedEffect
        if (!initialized) {
            topAnim.snapTo(goal.top)
            bottomAnim.snapTo(goal.bottom)
            widthAnim.snapTo(goal.width)
            initialized = true
        } else if (isDragging && dragTargetBounds != null) {
            launch { topAnim.animateTo(goal.top, PillMotion.ElasticLeadSpring) }
            launch { bottomAnim.animateTo(goal.bottom, PillMotion.ElasticLeadSpring) }
            launch { widthAnim.animateTo(goal.width, PillMotion.FloatSpring) }
        } else {
            val movingDown = goal.top >= topAnim.value
            if (movingDown) {
                launch { bottomAnim.animateTo(goal.bottom, PillMotion.ElasticLeadSpring) }
                launch { topAnim.animateTo(goal.top, PillMotion.ElasticTrailSpring) }
            } else {
                launch { topAnim.animateTo(goal.top, PillMotion.ElasticLeadSpring) }
                launch { bottomAnim.animateTo(goal.bottom, PillMotion.ElasticTrailSpring) }
            }
            launch { widthAnim.animateTo(goal.width, PillMotion.FloatSpring) }
        }
    }

    if (!initialized && targetBounds == null) return

    val pillShape = RoundedCornerShape(24.dp)
    val pillHeightDp = with(density) { (bottomAnim.value - topAnim.value).coerceAtLeast(0f).toDp() }
    val pillWidthDp = with(density) { widthAnim.value.coerceAtLeast(0f).toDp() }

    if (pillHeightDp <= 0.dp || pillWidthDp <= 0.dp) return

    Box(
        modifier = modifier
            .offset { IntOffset(x = 0, y = topAnim.value.roundToInt()) }
            .width(pillWidthDp)
            .height(pillHeightDp)
            .then(
                if (useGlassPill) {
                    Modifier.glassSurface(
                        shape = pillShape,
                        elevation = GlassElevation.Subtle,
                        solidColor = Color.Transparent,
                        enabled = true,
                        borderWidth = 0.5.dp
                    )
                } else {
                    Modifier
                        .clip(pillShape)
                        .background(colorPalette.accent.copy(alpha = 0.14f))
                }
            )
    )
}

@PublishedApi
internal fun findNearestRailTab(
    itemBounds: Map<Int, RailTabBounds>,
    y: Float
): Int? {
    if (itemBounds.isEmpty()) return null
    itemBounds.entries.firstOrNull { y in it.value.top..it.value.bottom }?.let { return it.key }
    return itemBounds.entries.minByOrNull { abs(it.value.centerY - y) }?.key
}

@Composable
inline fun NavigationRail(
    topIconButtonId: Int,
    noinline onTopIconButtonClick: () -> Unit,
    tabIndex: Int,
    crossinline onTabIndexChanged: (Int) -> Unit,
    content: @Composable ColumnScope.(@Composable (Int, String, Int) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    topIconContentDescription: String? = null,
    noinline activeIconFor: ((Int) -> Int)? = null
) {
    val (colorPalette, typography) = LocalAppearance.current
    val useGlassPill = isGlassSurface
    val isLandscape = isLandscape
    val railWidth: Dp = if (isLandscape) Dimensions.navigationRailWidthLandscape else Dimensions.navigationRailWidth
    val haptic = LocalHapticFeedback.current

    val paddingValues = LocalPlayerAwareWindowInsets.current
        .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start).asPaddingValues()

    val scrollState = rememberScrollState()
    val itemBounds = remember(isLandscape) { mutableStateMapOf<Int, RailTabBounds>() }
    var isDragging by remember { mutableStateOf(false) }
    var dragFingerY by remember { mutableStateOf<Float?>(null) }
    var hoveredTabIndex by remember { mutableStateOf<Int?>(null) }

    val latestTabIndex by rememberUpdatedState(tabIndex)
    val latestOnTabIndexChanged by rememberUpdatedState<(Int) -> Unit>({ onTabIndexChanged(it) })
    val visualTabIndex = hoveredTabIndex ?: tabIndex

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(paddingValues)
    ) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .size(
                    width = railWidth,
                    height = Dimensions.headerHeight
                )
        ) {
            Image(
                painter = painterResource(topIconButtonId),
                contentDescription = topIconContentDescription,
                colorFilter = ColorFilter.tint(colorPalette.textSecondary),
                modifier = Modifier
                    .offset(
                        x = if (isLandscape) 0.dp else Dimensions.navigationRailIconOffset,
                        y = 48.dp
                    )
                    .clip(CircleShape)
                    .clickable(onClick = onTopIconButtonClick)
                    .padding(all = 12.dp)
                    .size(22.dp)
            )
        }

        val canScrubRail = scrollState.maxValue == 0

        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .width(railWidth)
                .then(
                    if (canScrubRail) {
                        Modifier.pointerInput(isLandscape) {
                            detectVerticalDragGestures(
                                onDragStart = { startOffset ->
                                    if (itemBounds.size > 1) {
                                        isDragging = true
                                        dragFingerY = startOffset.y
                                        val nearest = findNearestRailTab(itemBounds, startOffset.y)
                                        hoveredTabIndex = nearest
                                        if (nearest != null && nearest != latestTabIndex) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                },
                                onVerticalDrag = { change, _ ->
                                    if (!isDragging) return@detectVerticalDragGestures
                                    change.consume()
                                    val y = change.position.y
                                    dragFingerY = y
                                    val nearest = findNearestRailTab(itemBounds, y)
                                    if (nearest != null && nearest != hoveredTabIndex) {
                                        hoveredTabIndex = nearest
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    val target = hoveredTabIndex
                                    isDragging = false
                                    dragFingerY = null
                                    hoveredTabIndex = null
                                    if (target != null && target != latestTabIndex) {
                                        latestOnTabIndexChanged(target)
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragFingerY = null
                                    hoveredTabIndex = null
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            NavigationRailElasticPill(
                itemBounds = itemBounds,
                activeIndex = visualTabIndex,
                isDragging = isDragging,
                dragFingerY = dragFingerY,
                useGlassPill = useGlassPill
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(railWidth)
            ) {
                val transition = updateTransition(targetState = visualTabIndex, label = "railTab")

                content { index, text, icon ->
                    val dothAlpha by transition.animateFloat(
                        transitionSpec = {
                            spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        },
                        label = "railIconAlpha"
                    ) {
                        if (it == index) 1f else 0f
                    }

                    val textColor by transition.animateColor(label = "railTextColor") {
                        if (it == index) colorPalette.text else colorPalette.textDisabled
                    }

                    val resolvedIcon = if (visualTabIndex == index) {
                        activeIconFor?.invoke(index) ?: icon
                    } else {
                        icon
                    }

                    val iconContent: @Composable () -> Unit = {
                        Image(
                            painter = painterResource(resolvedIcon),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colorPalette.text),
                            modifier = Modifier
                                .vertical(enabled = !isLandscape)
                                .graphicsLayer {
                                    alpha = dothAlpha
                                    translationX = (1f - dothAlpha) * -48.dp.toPx()
                                    rotationZ = if (isLandscape) 0f else -90f
                                }
                                .size(Dimensions.navigationRailIconSize)
                        )
                    }

                    val textContent: @Composable () -> Unit = {
                        BasicText(
                            text = text,
                            style = typography.xxs.semiBold.center.color(textColor),
                            modifier = Modifier
                                .vertical(enabled = !isLandscape)
                                .rotate(if (isLandscape) 0f else -90f)
                                .padding(horizontal = 10.dp)
                        )
                    }

                    val indicatorShape = RoundedCornerShape(24.dp)

                    DisposableEffect(itemBounds, index) {
                        onDispose {
                            itemBounds.remove(index)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInParent()
                                val next = RailTabBounds(
                                    top = pos.y,
                                    bottom = pos.y + coords.size.height.toFloat(),
                                    width = coords.size.width.toFloat()
                                )
                                if (itemBounds[index] != next) {
                                    itemBounds[index] = next
                                }
                            }
                            .clip(indicatorShape)
                            .clickable(onClick = { onTabIndexChanged(index) })
                    ) {
                        if (isLandscape) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                iconContent()
                                textContent()
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                iconContent()
                                textContent()
                            }
                        }
                    }
                }
            }
        }
    }
}

fun Modifier.vertical(enabled: Boolean = true) =
    if (enabled)
        layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(maxWidth = Int.MAX_VALUE))
            layout(placeable.height, placeable.width) {
                placeable.place(
                    x = -(placeable.width / 2 - placeable.height / 2),
                    y = -(placeable.height / 2 - placeable.width / 2)
                )
            }
        } else this
