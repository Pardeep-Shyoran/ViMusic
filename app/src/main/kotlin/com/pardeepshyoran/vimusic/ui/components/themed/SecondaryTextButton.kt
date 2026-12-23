package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.ui.styling.primaryButton
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium

@Composable
fun SecondaryTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    alternative: Boolean = false,
    glassElevation: GlassElevation? = null
) {
    val (colorPalette, typography) = LocalAppearance.current
    val solidColor = if (alternative) colorPalette.background0 else colorPalette.primaryButton
    val shape = RoundedCornerShape(16.dp)
    val textStyle = if (isGlassSurface && glassElevation == GlassElevation.Accent) {
        typography.xxs.medium.color(colorPalette.onAccent)
    } else {
        typography.xxs.medium
    }

    BasicText(
        text = text,
        style = textStyle,
        modifier = modifier
            .then(
                if (glassElevation != null) {
                    Modifier
                        .glassSurface(
                            shape = shape,
                            elevation = glassElevation,
                            solidColor = solidColor
                        )
                        .clickable(enabled = enabled, onClick = onClick)
                } else {
                    Modifier
                        .clip(shape)
                        .clickable(enabled = enabled, onClick = onClick)
                        .background(solidColor)
                }
            )
            .padding(all = 8.dp)
            .padding(horizontal = 8.dp)
    )
}
