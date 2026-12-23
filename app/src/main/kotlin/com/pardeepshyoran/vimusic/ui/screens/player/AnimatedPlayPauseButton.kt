package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import com.pardeepshyoran.vimusic.R

@Composable
fun AnimatedPlayPauseButton(
    playing: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (scaleIn(initialScale = 0.7f, animationSpec = tween(150)) + fadeIn(tween(150))) togetherWith
                (scaleOut(targetScale = 0.7f, animationSpec = tween(150)) + fadeOut(tween(150)))
        },
        label = "playPauseIcon",
        modifier = modifier
    ) { isPlaying ->
        Image(
            painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
            contentDescription = if (isPlaying) "Pause" else "Play",
            colorFilter = ColorFilter.tint(color),
            modifier = Modifier.fillMaxSize()
        )
    }
}
