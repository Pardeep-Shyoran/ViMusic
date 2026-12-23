package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.glassSurface

@Composable
fun BigIconButton(
    @DrawableRes iconId: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    backgroundColor: Color = LocalAppearance.current.colorPalette.elevatedBackground2,
    contentColor: Color = LocalAppearance.current.colorPalette.text,
    shape: Shape = RoundedCornerShape(32.dp),
    useGlass: Boolean = true
) = Box(
    modifier = modifier
        .glassSurface(
            shape = shape,
            elevation = GlassElevation.Default,
            solidColor = backgroundColor,
            enabled = useGlass
        )
        .let {
            if (onClick == null) it else it.clickable(onClick = onClick)
        }
        .height(64.dp),
    contentAlignment = Alignment.Center
) {
    Image(
        painter = painterResource(iconId),
        contentDescription = contentDescription,
        modifier = Modifier.size(24.dp),
        colorFilter = ColorFilter.tint(contentColor)
    )
}
