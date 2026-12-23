package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import kotlinx.coroutines.launch

private const val RUBBER_BAND_FACTOR = 0.5f

@Composable
fun PullToRefreshContainer(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorPaddingTop: Dp = 0.dp,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val colorPalette = LocalAppearance.current.colorPalette
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val triggerPx = with(density) { 72.dp.toPx() }
    val maxPullPx = with(density) { 112.dp.toPx() }
    val restingPx = with(density) { 56.dp.toPx() }
    val indicatorStartOffsetPx = with(density) { 44.dp.toPx() }
    val indicatorPaddingTopPx = with(density) { indicatorPaddingTop.toPx() }

    val pullOffset = remember { Animatable(0f) }
    var rawPullPx by remember { mutableFloatStateOf(0f) }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentIsRefreshing by rememberUpdatedState(isRefreshing)
    val currentOnRefresh by rememberUpdatedState(onRefresh)

    LaunchedEffect(isRefreshing) {
        if (!isRefreshing) {
            rawPullPx = 0f
            pullOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            )
        } else if (rawPullPx < restingPx) {
            rawPullPx = restingPx
            pullOffset.animateTo(
                targetValue = restingPx,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    val nestedScrollConnection = remember(triggerPx, maxPullPx, restingPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput &&
                    available.y < 0f &&
                    !currentIsRefreshing &&
                    rawPullPx > 0f
                ) {
                    val current = rawPullPx
                    val target = (current + available.y * RUBBER_BAND_FACTOR).coerceAtLeast(0f)
                    rawPullPx = target
                    val consumedY = (target - current) / RUBBER_BAND_FACTOR
                    coroutineScope.launch {
                        pullOffset.snapTo(target)
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    currentEnabled &&
                    !currentIsRefreshing
                ) {
                    val current = rawPullPx
                    val target = (current + available.y * RUBBER_BAND_FACTOR).coerceIn(0f, maxPullPx)
                    rawPullPx = target
                    val consumedY = if (target > current) {
                        (target - current) / RUBBER_BAND_FACTOR
                    } else {
                        0f
                    }
                    if (target != current) {
                        coroutineScope.launch {
                            pullOffset.snapTo(target)
                        }
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (currentEnabled && !currentIsRefreshing && rawPullPx >= triggerPx) {
                    rawPullPx = restingPx
                    currentOnRefresh()
                    coroutineScope.launch {
                        pullOffset.animateTo(
                            targetValue = restingPx,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    return available
                } else if (!currentIsRefreshing && rawPullPx > 0f) {
                    rawPullPx = 0f
                    coroutineScope.launch {
                        pullOffset.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(nestedScrollConnection)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = pullOffset.value * 0.45f
                },
            content = content
        )

        if (pullOffset.value > 2f || isRefreshing) {
            val progress = (pullOffset.value / triggerPx).coerceIn(0f, 1f)
            val spinAngle = if (isRefreshing) {
                val infiniteTransition = rememberInfiniteTransition(label = "pullToRefreshSpin")
                val angle by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 800, easing = LinearEasing)
                    ),
                    label = "pullToRefreshAngle"
                )
                angle
            } else {
                0f
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val rawIndicatorOffset = pullOffset.value * 0.7f - indicatorStartOffsetPx
                        val indicatorOffset = if (isRefreshing) {
                            rawIndicatorOffset.coerceAtLeast(0f)
                        } else {
                            rawIndicatorOffset
                        }
                        translationY = indicatorPaddingTopPx + indicatorOffset
                        val scale = if (isRefreshing) 1f else (0.6f + 0.4f * progress)
                        scaleX = scale
                        scaleY = scale
                        alpha = if (isRefreshing) 1f else progress
                    }
                    .size(40.dp)
                    .glassSurface(
                        shape = CircleShape,
                        elevation = GlassElevation.Elevated,
                        solidColor = colorPalette.background2
                    )
            ) {
                Image(
                    painter = painterResource(R.drawable.refresh),
                    contentDescription = if (isRefreshing) "Refreshing" else "Pull to refresh",
                    colorFilter = ColorFilter.tint(
                        if (isRefreshing || progress >= 1f) colorPalette.accent else colorPalette.text
                    ),
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            rotationZ = if (isRefreshing) spinAngle else progress * 270f
                        }
                )
            }
        }
    }
}
