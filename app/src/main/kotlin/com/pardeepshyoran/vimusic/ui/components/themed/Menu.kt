package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.ui.components.LocalMenuDismissController
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary

@PublishedApi
@Composable
internal fun MenuSheetContainer(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val (colorPalette) = LocalAppearance.current
    val dismissController = LocalMenuDismissController.current
    val cornerRadius = dismissController?.sheetCornerRadius ?: 20.dp

    Box(
        modifier = modifier
            .padding(top = 48.dp)
            .fillMaxWidth()
            .glassSurface(
                shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius),
                elevation = GlassElevation.Elevated,
                solidColor = colorPalette.background1,
                topEdgeOnly = true,
                useBackdropBlur = true
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (dismissController != null) {
                        Modifier.nestedScroll(dismissController.nestedScrollConnection)
                    } else {
                        Modifier
                    }
                )
        ) {
            MenuDragHandle()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(weight = 1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 8.dp)
                    .navigationBarsPadding(),
                content = content
            )
        }
    }
}

@Composable
private fun MenuDragHandle() {
    val (colorPalette) = LocalAppearance.current
    val dismissController = LocalMenuDismissController.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (dismissController != null) {
                    Modifier.pointerInput(dismissController) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                dismissController.onHeaderDragStart()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPointerInputChange(change)
                                dismissController.onHeaderDrag(dragAmount)
                            },
                            onDragCancel = {
                                velocityTracker.resetTracking()
                                dismissController.onHeaderDragEnd(0f)
                            },
                            onDragEnd = {
                                val velocityY = velocityTracker.calculateVelocity().y
                                velocityTracker.resetTracking()
                                dismissController.onHeaderDragEnd(velocityY)
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .background(
                    color = colorPalette.textDisabled.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(2.dp)
                )
        )
    }
}

@Composable
inline fun Menu(
    modifier: Modifier = Modifier,
    crossinline content: @Composable ColumnScope.() -> Unit
) {
    MenuSheetContainer(
        modifier = modifier,
        content = { content() }
    )
}

@Composable
fun MenuEntry(
    @DrawableRes icon: Int,
    text: String,
    onClick: () -> Unit,
    secondaryText: String? = null,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val (colorPalette, typography) = LocalAppearance.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 24.dp)
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier
                .size(18.dp)
        )

        Column(
            modifier = Modifier
                .padding(vertical = 16.dp)
                .weight(1f)
        ) {
            BasicText(
                text = text,
                style = typography.xs.medium
            )

            secondaryText?.let { secondaryText ->
                BasicText(
                    text = secondaryText,
                    style = typography.xxs.medium.secondary
                )
            }
        }

        trailingContent?.invoke()
    }
}
