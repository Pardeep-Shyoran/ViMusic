package com.pardeepshyoran.vimusic.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.enums.WavySeekBarQuality
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.formatAsDuration
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.showRemainingKey
import kotlin.math.PI
import kotlin.math.roundToLong
import kotlin.math.sin

@Composable
fun SeekBar(
    value: Long,
    minimumValue: Long,
    maximumValue: Long,
    onDragStart: (Long) -> Unit,
    onDrag: (Long) -> Unit,
    onDragEnd: () -> Unit,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    barHeight: Dp = 3.dp,
    scrubberColor: Color = color,
    scrubberRadius: Dp = 6.dp,
    shape: Shape = RectangleShape,
    drawSteps: Boolean = false,
    isActive: Boolean = false,
    alwaysShowDuration: Boolean = false,
    showDurationRow: Boolean = false,
    style: SeekBarStyle = SeekBarStyle.Static,
    wavyQuality: Float = WavySeekBarQuality.Great.quality
) {
    var isDragging by remember { mutableStateOf(false) }
    var isPressed by remember { mutableStateOf(false) }

    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val hasValidRange = maximumValue > minimumValue && maximumValue != C.TIME_UNSET
    val clampedTarget = if (hasValidRange) value.coerceIn(minimumValue, maximumValue) else minimumValue
    val animatedValue by animateFloatAsState(
        targetValue = clampedTarget.toFloat(),
        label = "seekBarValue"
    )
    val displayValue = if (isDragging) {
        clampedTarget
    } else {
        animatedValue.roundToLong().let {
            if (hasValidRange) it.coerceIn(minimumValue, maximumValue) else minimumValue
        }
    }

    val span = if (hasValidRange) (maximumValue - minimumValue).toFloat() else 0f
    val fraction = if (span > 0f) {
        ((displayValue - minimumValue).toFloat() / span).coerceIn(0f, 1f)
    } else {
        0f
    }

    val trackModifier = Modifier
        .fillMaxWidth()
        .pointerInput(minimumValue, maximumValue) {
            if (!hasValidRange) return@pointerInput

            var acc = 0f

            detectHorizontalDragGestures(
                onDragStart = { offset ->
                    isDragging = true
                    val touchFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnDragStart((touchFraction * (maximumValue - minimumValue) + minimumValue).roundToLong())
                },
                onHorizontalDrag = { _, delta ->
                    acc += delta / size.width.coerceAtLeast(1) * (maximumValue - minimumValue)

                    if (acc !in -1f..1f) {
                        currentOnDrag(acc.toLong())
                        acc -= acc.toLong()
                    }
                },
                onDragEnd = {
                    isDragging = false
                    acc = 0f
                    currentOnDragEnd()
                },
                onDragCancel = {
                    isDragging = false
                    acc = 0f
                    currentOnDragEnd()
                }
            )
        }
        .pointerInput(minimumValue, maximumValue) {
            if (!hasValidRange) return@pointerInput

            detectTapGestures(
                onPress = {
                    isPressed = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        isPressed = false
                    }
                },
                onTap = { offset ->
                    val touchFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnDragStart((touchFraction * (maximumValue - minimumValue) + minimumValue).roundToLong())
                    currentOnDragEnd()
                }
            )
        }

    Column(modifier = modifier) {
        when (style) {
            SeekBarStyle.Static -> ClassicSeekBarBody(
                value = displayValue,
                minimumValue = minimumValue,
                maximumValue = maximumValue,
                fraction = fraction,
                isDragging = isDragging,
                color = color,
                backgroundColor = backgroundColor,
                barHeight = barHeight,
                scrubberColor = scrubberColor,
                scrubberRadius = scrubberRadius,
                shape = shape,
                drawSteps = drawSteps,
                modifier = trackModifier
            )

            SeekBarStyle.Wavy -> WavySeekBarBody(
                fraction = fraction,
                isDragging = isDragging,
                isActive = isActive,
                color = color,
                backgroundColor = backgroundColor,
                scrubberColor = scrubberColor,
                scrubberRadius = scrubberRadius,
                shape = shape,
                wavyQuality = wavyQuality,
                modifier = trackModifier
            )
        }

        if (showDurationRow) {
            Duration(
                position = displayValue,
                duration = maximumValue,
                show = alwaysShowDuration || isDragging || isPressed
            )
        }
    }
}

@Composable
private fun ClassicSeekBarBody(
    value: Long,
    minimumValue: Long,
    maximumValue: Long,
    fraction: Float,
    isDragging: Boolean,
    color: Color,
    backgroundColor: Color,
    barHeight: Dp,
    scrubberColor: Color,
    scrubberRadius: Dp,
    shape: Shape,
    drawSteps: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = updateTransition(targetState = isDragging, label = "classicSeekBar")

    val currentBarHeight by transition.animateDp(label = "barHeight") { if (it) scrubberRadius else barHeight }
    val currentScrubberRadius by transition.animateDp(label = "scrubberRadius") { if (it) 0.dp else scrubberRadius }

    Box(
        modifier = modifier
            .padding(horizontal = scrubberRadius)
            .drawWithContent {
                drawContent()

                val scrubberPosition = fraction * size.width

                drawCircle(
                    color = scrubberColor,
                    radius = currentScrubberRadius.toPx(),
                    center = center.copy(x = scrubberPosition)
                )

                if (drawSteps && maximumValue > minimumValue && maximumValue != C.TIME_UNSET) {
                    val span = (maximumValue - minimumValue).toFloat()
                    for (i in value + 1..maximumValue) {
                        val stepPosition = ((i.toFloat() - minimumValue) / span).coerceIn(0f, 1f) * size.width
                        drawCircle(
                            color = scrubberColor,
                            radius = scrubberRadius.toPx() / 2,
                            center = center.copy(x = stepPosition)
                        )
                    }
                }
            }
            .height(scrubberRadius)
    ) {
        Spacer(
            modifier = Modifier
                .height(currentBarHeight)
                .fillMaxWidth()
                .background(color = backgroundColor, shape = shape)
                .align(Alignment.Center)
        )

        Spacer(
            modifier = Modifier
                .height(currentBarHeight)
                .fillMaxWidth(fraction)
                .background(color = color, shape = shape)
                .align(Alignment.CenterStart)
        )
    }
}

@Composable
private fun WavySeekBarBody(
    fraction: Float,
    isDragging: Boolean,
    isActive: Boolean,
    color: Color,
    backgroundColor: Color,
    scrubberColor: Color,
    scrubberRadius: Dp,
    shape: Shape,
    wavyQuality: Float,
    modifier: Modifier = Modifier
) {
    val currentAmplitude by animateDpAsState(
        targetValue = if (isDragging || !isActive) 0.dp else 2.dp,
        label = "waveAmplitude"
    )
    val currentScrubberHeight by animateDpAsState(
        targetValue = if (isDragging) 20.dp else 15.dp,
        label = "pillScrubberHeight"
    )

    val progress by if (currentAmplitude > 0.dp) {
        rememberInfiniteTransition(label = "waveProgress").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)),
            label = "waveProgress"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    Box(
        modifier = modifier
            .padding(horizontal = scrubberRadius)
            .drawWithContent {
                drawContent()

                drawPillScrubber(
                    fraction = fraction,
                    color = scrubberColor,
                    height = currentScrubberHeight
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(1f - fraction)
                    .background(
                        color = backgroundColor,
                        shape = shape
                    )
                    .align(Alignment.CenterEnd)
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(currentAmplitude)
                    .align(Alignment.CenterStart)
            ) {
                if (size.width > 0f) {
                    drawPath(
                        path = wavePath(
                            size = size,
                            progress = progress,
                            quality = wavyQuality
                        ),
                        color = color,
                        style = Stroke(
                            width = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    )
                }
            }
        }
    }
}

private fun ContentDrawScope.drawPillScrubber(
    fraction: Float,
    color: Color,
    height: Dp
) {
    val scrubberPosition = fraction * size.width
    val widthPx = 5.dp.toPx()
    val heightPx = height.toPx()

    drawRoundRect(
        color = color,
        topLeft = Offset(
            x = scrubberPosition - widthPx / 2,
            y = (size.height - heightPx) / 2f
        ),
        size = Size(
            width = widthPx,
            height = heightPx
        ),
        cornerRadius = CornerRadius(widthPx / 2)
    )
}

@Composable
private fun Duration(
    position: Long,
    duration: Long,
    show: Boolean
) = AnimatedVisibility(
    visible = show,
    enter = fadeIn() + expandVertically { -it },
    exit = fadeOut() + shrinkVertically { -it }
) {
    val typography = LocalAppearance.current.typography
    var showRemaining by rememberPreference(showRemainingKey, false)

    Column {
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val hasValidDuration = duration != C.TIME_UNSET && duration > 0L
            BasicText(
                text = if (showRemaining && hasValidDuration) {
                    "-${formatAsDuration((duration - position).coerceAtLeast(0L))}"
                } else {
                    formatAsDuration(position.coerceAtLeast(0L))
                },
                style = typography.xxs.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable {
                    showRemaining = !showRemaining
                }
            )

            if (duration != C.TIME_UNSET) {
                BasicText(
                    text = formatAsDuration(duration.coerceAtLeast(0L)),
                    style = typography.xxs.semiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun Density.wavePath(
    size: Size,
    progress: Float,
    quality: Float
) = Path().apply {
    val (width, height) = size
    if (width <= 0f) return@apply
    val progressTau = progress * 2 * PI.toFloat()
    val scale = 7.dp.toPx()

    fun f(x: Float) = (sin(x / scale + progressTau) + 0.5f) * height

    moveTo(0f, f(0f))

    var x = 0f
    val step = quality.coerceAtLeast(0.5f)
    while (x < width) {
        lineTo(x, f(x))
        x += step
    }
    lineTo(width, f(width))
}
