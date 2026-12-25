package com.pardeepshyoran.vimusic.ui.styling

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class SurfaceStyle(val displayName: String) {
    Solid("Solid"),
    Glass("Glass")
}

enum class GlassElevation {
    Subtle,
    Default,
    Elevated,
    Accent
}

@Immutable
data class GlassTokens(
    val fill: Color,
    val borderStart: Color,
    val borderMid: Color,
    val borderEnd: Color,
    val sheenTop: Color,
    val shadeBottom: Color,
    val borderWidth: Dp
)

fun ColorPalette.glassTokens(
    elevation: GlassElevation,
    hasLiveBackdrop: Boolean
): GlassTokens {
    val isAmoled = this === PureBlackColorPalette
    val isAccent = elevation == GlassElevation.Accent

    val baseFill: Color
    val borderStart: Color
    val borderMid: Color
    val borderEnd: Color
    val sheenTop: Color
    val shadeBottom: Color
    val borderWidth = when (elevation) {
        GlassElevation.Subtle, GlassElevation.Default -> 0.5.dp
        GlassElevation.Elevated, GlassElevation.Accent -> 0.75.dp
    }

    when {
        isAmoled -> {
            baseFill = if (hasLiveBackdrop) {
                when (elevation) {
                    GlassElevation.Subtle -> Color(0xFF121318).copy(alpha = 0.55f)
                    GlassElevation.Default -> Color(0xFF121318).copy(alpha = 0.68f)
                    GlassElevation.Elevated -> Color(0xFF121318).copy(alpha = 0.78f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.78f)
                }
            } else {
                when (elevation) {
                    GlassElevation.Subtle -> Color(0xFF121318).copy(alpha = 0.80f)
                    GlassElevation.Default -> Color(0xFF121318).copy(alpha = 0.88f)
                    GlassElevation.Elevated -> Color(0xFF121318).copy(alpha = 0.94f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.84f)
                }
            }
            borderStart = if (isAccent) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.20f)
            borderMid = if (isAccent) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.03f)
            borderEnd = if (isAccent) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f)
            sheenTop = if (isAccent) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.04f)
            shadeBottom = Color.Black.copy(alpha = 0.12f)
        }

        isDark -> {
            baseFill = if (hasLiveBackdrop) {
                when (elevation) {
                    GlassElevation.Subtle -> background1.copy(alpha = 0.64f)
                    GlassElevation.Default -> background2.copy(alpha = 0.74f)
                    GlassElevation.Elevated -> background2.copy(alpha = 0.82f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.80f)
                }
            } else {
                when (elevation) {
                    GlassElevation.Subtle -> background1.copy(alpha = 0.82f)
                    GlassElevation.Default -> background2.copy(alpha = 0.88f)
                    GlassElevation.Elevated -> background2.copy(alpha = 0.94f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.86f)
                }
            }
            borderStart = if (isAccent) Color.White.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.20f)
            borderMid = if (isAccent) Color.White.copy(alpha = 0.04f) else Color.Transparent
            borderEnd = if (isAccent) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f)
            sheenTop = if (isAccent) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.05f)
            shadeBottom = Color.Black.copy(alpha = 0.08f)
        }

        else -> {
            baseFill = if (hasLiveBackdrop) {
                when (elevation) {
                    GlassElevation.Subtle -> Color.White.copy(alpha = 0.68f)
                    GlassElevation.Default -> Color.White.copy(alpha = 0.76f)
                    GlassElevation.Elevated -> background1.copy(alpha = 0.84f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.86f)
                }
            } else {
                when (elevation) {
                    GlassElevation.Subtle -> Color.White.copy(alpha = 0.84f)
                    GlassElevation.Default -> Color.White.copy(alpha = 0.90f)
                    GlassElevation.Elevated -> background1.copy(alpha = 0.95f)
                    GlassElevation.Accent -> accent.copy(alpha = 0.92f)
                }
            }
            borderStart = if (isAccent) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.62f)
            borderMid = if (isAccent) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.12f)
            borderEnd = if (isAccent) accent.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.07f)
            sheenTop = if (isAccent) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.22f)
            shadeBottom = Color.Black.copy(alpha = 0.05f)
        }
    }

    return GlassTokens(
        fill = baseFill,
        borderStart = borderStart,
        borderMid = borderMid,
        borderEnd = borderEnd,
        sheenTop = sheenTop,
        shadeBottom = shadeBottom,
        borderWidth = borderWidth
    )
}

fun interface GlassBackdropProvider {
    fun Modifier.applyBackdrop(shape: Shape, radiusDp: Dp): Modifier
}

val LocalSurfaceStyle = staticCompositionLocalOf { SurfaceStyle.Glass }

val LocalGlassBackdropProvider = staticCompositionLocalOf<GlassBackdropProvider?> { null }

val isGlassSurface: Boolean
    @Composable get() = LocalSurfaceStyle.current == SurfaceStyle.Glass

@Composable
fun Modifier.glassSurface(
    shape: Shape,
    elevation: GlassElevation = GlassElevation.Default,
    solidColor: Color? = null,
    enabled: Boolean = true,
    backdropBlurRadius: Dp = 28.dp,
    borderWidth: Dp? = null,
    topEdgeOnly: Boolean = false,
    fillAlphaOverride: Float? = null,
    useBackdropBlur: Boolean = false
): Modifier {
    if (!enabled || LocalSurfaceStyle.current == SurfaceStyle.Solid) {
        return this
            .clip(shape)
            .let { mod -> if (solidColor != null) mod.background(solidColor) else mod }
    }

    val colorPalette = LocalAppearance.current.colorPalette
    val backdrop = LocalGlassBackdropProvider.current
    val shouldApplyBackdropBlur = useBackdropBlur && backdrop != null
    val baseTokens = colorPalette.glassTokens(elevation, hasLiveBackdrop = shouldApplyBackdropBlur)
    val tokens = if (fillAlphaOverride != null) {
        baseTokens.copy(fill = baseTokens.fill.copy(alpha = fillAlphaOverride.coerceIn(0f, 1f)))
    } else {
        baseTokens
    }
    val effectiveBorderWidth = borderWidth ?: tokens.borderWidth

    val sheenBrush = remember(tokens.sheenTop) {
        Brush.verticalGradient(
            0f to tokens.sheenTop,
            0.40f to Color.Transparent
        )
    }
    val shadeBrush = remember(tokens.shadeBottom) {
        Brush.verticalGradient(
            0.65f to Color.Transparent,
            1f to tokens.shadeBottom
        )
    }
    val borderBrush = remember(tokens.borderStart, tokens.borderMid, tokens.borderEnd) {
        Brush.linearGradient(
            0f to tokens.borderStart,
            0.5f to tokens.borderMid,
            1f to tokens.borderEnd
        )
    }

    return this
        .clip(shape)
        .let { mod ->
            if (shouldApplyBackdropBlur) {
                with(backdrop) { mod.applyBackdrop(shape, backdropBlurRadius) }
            } else {
                mod
            }
        }
        .background(tokens.fill)
        .drawWithContent {
            drawRect(brush = sheenBrush)
            drawRect(brush = shadeBrush)
            drawContent()
            if (topEdgeOnly) {
                val strokePx = effectiveBorderWidth.toPx()
                if (strokePx > 0f && size.width > 0f && size.height > 0f) {
                    val half = strokePx / 2f
                    when (val outline = shape.createOutline(size, layoutDirection, this)) {
                        is Outline.Rectangle -> {
                            drawLine(
                                brush = borderBrush,
                                start = Offset(0f, half),
                                end = Offset(size.width, half),
                                strokeWidth = strokePx
                            )
                        }

                        is Outline.Rounded -> {
                            val rr = outline.roundRect
                            val maxRadius = minOf(size.width / 2f, size.height)
                            val tlx = rr.topLeftCornerRadius.x.coerceIn(0f, maxRadius)
                            val tly = rr.topLeftCornerRadius.y.coerceIn(0f, maxRadius)
                            val trx = rr.topRightCornerRadius.x.coerceIn(0f, maxRadius)
                            val tryY = rr.topRightCornerRadius.y.coerceIn(0f, maxRadius)

                            val path = Path()
                            if (tlx > half && tly > half) {
                                path.moveTo(half, tly)
                                path.arcTo(
                                    rect = Rect(
                                        left = half,
                                        top = half,
                                        right = 2f * tlx - half,
                                        bottom = 2f * tly - half
                                    ),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false
                                )
                            } else {
                                path.moveTo(0f, half)
                            }

                            path.lineTo((size.width - trx).coerceAtLeast(tlx), half)

                            if (trx > half && tryY > half) {
                                path.arcTo(
                                    rect = Rect(
                                        left = size.width - 2f * trx + half,
                                        top = half,
                                        right = size.width - half,
                                        bottom = 2f * tryY - half
                                    ),
                                    startAngleDegrees = 270f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false
                                )
                            } else {
                                path.lineTo(size.width, half)
                            }

                            drawPath(
                                path = path,
                                brush = borderBrush,
                                style = Stroke(width = strokePx)
                            )
                        }

                        is Outline.Generic -> {
                            drawLine(
                                brush = borderBrush,
                                start = Offset(0f, half),
                                end = Offset(size.width, half),
                                strokeWidth = strokePx
                            )
                        }
                    }
                }
            }
        }
        .let { mod ->
            if (topEdgeOnly) {
                mod
            } else {
                mod.border(
                    width = effectiveBorderWidth,
                    brush = borderBrush,
                    shape = shape
                )
            }
        }
}
