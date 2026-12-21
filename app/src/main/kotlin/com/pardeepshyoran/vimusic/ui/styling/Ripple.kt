package com.pardeepshyoran.vimusic.ui.styling

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.createRippleModifierNode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.unit.Dp

@Immutable
data class ThemeRippleConfiguration(
    val color: Color = Color.White,
    val rippleAlpha: RippleAlpha = DarkThemeRippleAlpha
)

val LocalThemeRippleConfiguration = compositionLocalOf {
    ThemeRippleConfiguration()
}

private val LightThemeHighContrastRippleAlpha = RippleAlpha(
    pressedAlpha = 0.24f,
    focusedAlpha = 0.24f,
    draggedAlpha = 0.16f,
    hoveredAlpha = 0.08f
)

private val LightThemeLowContrastRippleAlpha = RippleAlpha(
    pressedAlpha = 0.12f,
    focusedAlpha = 0.12f,
    draggedAlpha = 0.08f,
    hoveredAlpha = 0.04f
)

private val DarkThemeRippleAlpha = RippleAlpha(
    pressedAlpha = 0.10f,
    focusedAlpha = 0.12f,
    draggedAlpha = 0.08f,
    hoveredAlpha = 0.04f
)

fun themeRippleConfiguration(colorPalette: ColorPalette): ThemeRippleConfiguration {
    val color = if (colorPalette.isDark && colorPalette.text.luminance() < 0.5f) {
        Color.White
    } else {
        colorPalette.text
    }
    val rippleAlpha = when {
        colorPalette.isDark -> DarkThemeRippleAlpha
        colorPalette.text.luminance() > 0.5f -> LightThemeHighContrastRippleAlpha
        else -> LightThemeLowContrastRippleAlpha
    }
    return ThemeRippleConfiguration(color = color, rippleAlpha = rippleAlpha)
}

@Composable
fun rememberThemeRipple(
    bounded: Boolean = true,
    radius: Dp = Dp.Unspecified,
    color: Color = Color.Unspecified
): IndicationNodeFactory {
    return remember(bounded, radius, color) {
        ThemeRippleNodeFactory(bounded = bounded, radius = radius, color = color)
    }
}

@Immutable
private class ThemeRippleNodeFactory(
    private val bounded: Boolean,
    private val radius: Dp,
    private val color: Color
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return ThemeRippleNode(interactionSource, bounded, radius, color)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ThemeRippleNodeFactory) return false
        return bounded == other.bounded && radius == other.radius && color == other.color
    }

    override fun hashCode(): Int {
        var result = bounded.hashCode()
        result = 31 * result + radius.hashCode()
        result = 31 * result + color.hashCode()
        return result
    }
}

private class ThemeRippleNode(
    private val interactionSource: InteractionSource,
    private val bounded: Boolean,
    private val radius: Dp,
    private val explicitColor: Color
) : DelegatingNode(), CompositionLocalConsumerModifierNode {
    private var rippleNode: DelegatableNode? = null

    override fun onAttach() {
        val colorProducer = ColorProducer {
            if (explicitColor.isSpecified) {
                explicitColor
            } else {
                currentValueOf(LocalThemeRippleConfiguration).color
            }
        }
        val alphaProducer: () -> RippleAlpha = {
            currentValueOf(LocalThemeRippleConfiguration).rippleAlpha
        }
        rippleNode = delegate(
            createRippleModifierNode(
                interactionSource = interactionSource,
                bounded = bounded,
                radius = radius,
                color = colorProducer,
                rippleAlpha = alphaProducer
            )
        )
    }

    override fun onDetach() {
        rippleNode?.let(::undelegate)
        rippleNode = null
    }
}
