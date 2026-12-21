package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.PureBlackColorPalette
import com.pardeepshyoran.vimusic.utils.center
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.semiBold

@Composable
fun PlaybackError(
    isDisplayed: Boolean,
    messageProvider: () -> String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    categoryProvider: () -> String = { "Playback Error" },
    actionLabel: String = "Tap to retry"
) {
    val (colorPalette, typography) = LocalAppearance.current
    val lastCategory = remember { arrayOfNulls<String>(1) }
    val lastMessage = remember { arrayOfNulls<String>(1) }

    val category = if (isDisplayed) {
        categoryProvider().also { lastCategory[0] = it }
    } else {
        lastCategory[0] ?: "Playback Error"
    }
    val message = if (isDisplayed) {
        messageProvider().also { lastMessage[0] = it }
    } else {
        lastMessage[0] ?: ""
    }

    Box {
        AnimatedVisibility(
            visible = isDisplayed,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Spacer(
                modifier = modifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                onDismiss()
                            }
                        )
                    }
                    .fillMaxSize()
                    .background(Color.Black.copy(0.8f))
            )
        }

        AnimatedVisibility(
            visible = isDisplayed,
            enter = slideInVertically { -it },
            exit = slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .background(Color.Black.copy(0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .fillMaxWidth()
            ) {
                BasicText(
                    text = category,
                    style = typography.xs.center.semiBold.color(PureBlackColorPalette.text)
                )

                if (message.isNotBlank()) {
                    BasicText(
                        text = message,
                        style = typography.xs.center.medium.color(PureBlackColorPalette.textSecondary)
                    )
                }

                BasicText(
                    text = actionLabel,
                    style = typography.xxs.center.semiBold.color(colorPalette.accent)
                )
            }
        }
    }
}
