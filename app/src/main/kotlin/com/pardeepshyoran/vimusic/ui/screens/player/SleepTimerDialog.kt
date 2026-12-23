package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.ui.components.themed.ConfirmationDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DefaultDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DialogTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.utils.formatAsDuration
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold
import kotlinx.coroutines.flow.flowOf

private val SleepTimerPresetMinutes = listOf(15, 30, 45, 60, 90)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit,
) {
    val binder = LocalPlayerServiceBinder.current
    val (colorPalette, typography) = LocalAppearance.current

    val sleepTimerMillisLeft by (binder?.sleepTimerMillisLeft ?: flowOf(null))
        .collectAsState(initial = null)
    val sleepAfterCurrentTrack by (binder?.sleepAfterCurrentTrack ?: flowOf(false))
        .collectAsState(initial = false)

    val isActive = sleepTimerMillisLeft != null || sleepAfterCurrentTrack

    if (isActive) {
        val statusText = when {
            sleepAfterCurrentTrack -> "Playback will pause after the current track finishes.\nDo you want to stop the sleep timer?"
            sleepTimerMillisLeft != null -> "Playback will pause in ${formatAsDuration(sleepTimerMillisLeft ?: 0L)}.\nDo you want to stop the sleep timer?"
            else -> "Do you want to stop the sleep timer?"
        }
        ConfirmationDialog(
            text = statusText,
            cancelText = "Keep",
            confirmText = "Stop",
            onDismiss = onDismiss,
            onConfirm = {
                binder?.cancelSleepTimer()
                onDismiss()
            }
        )
        return
    }

    DefaultDialog(onDismiss = onDismiss) {
        var minutes by remember { mutableIntStateOf(30) }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 24.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.alarm),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette.text),
                modifier = Modifier.size(20.dp)
            )
            BasicText(
                text = "Set sleep timer",
                style = typography.s.semiBold
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            SleepTimerPresetMinutes.forEach { preset ->
                SecondaryTextButton(
                    text = if (preset == 60) "1h" else "${preset}m",
                    alternative = minutes != preset,
                    onClick = { minutes = preset }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                space = 16.dp,
                alignment = Alignment.CenterHorizontally
            ),
            modifier = Modifier.padding(vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .alpha(if (minutes <= 10) 0.5f else 1f)
                    .size(44.dp)
                    .glassSurface(
                        shape = CircleShape,
                        elevation = GlassElevation.Subtle,
                        solidColor = colorPalette.background0
                    )
                    .clickable(enabled = minutes > 10) { minutes = (minutes - 10).coerceAtLeast(10) }
            ) {
                Image(
                    painter = painterResource(R.drawable.remove),
                    contentDescription = "Decrease",
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(contentAlignment = Alignment.Center) {
                BasicText(
                    text = "88h 88m",
                    style = typography.s.semiBold,
                    modifier = Modifier.alpha(0f)
                )
                val hours = minutes / 60
                val remMinutes = minutes % 60
                val label = when {
                    hours > 0 && remMinutes > 0 -> "${hours}h ${remMinutes}m"
                    hours > 0 -> "${hours}h"
                    else -> "${remMinutes}m"
                }
                BasicText(text = label, style = typography.s.semiBold)
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .alpha(if (minutes >= 600) 0.5f else 1f)
                    .size(44.dp)
                    .glassSurface(
                        shape = CircleShape,
                        elevation = GlassElevation.Subtle,
                        solidColor = colorPalette.background0
                    )
                    .clickable(enabled = minutes < 600) { minutes = (minutes + 10).coerceAtMost(600) }
            ) {
                Image(
                    painter = painterResource(R.drawable.add),
                    contentDescription = "Increase",
                    colorFilter = ColorFilter.tint(colorPalette.text),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            SecondaryTextButton(
                text = "End of current track",
                onClick = {
                    binder?.startSleepAfterCurrentTrack()
                    onDismiss()
                }
            )
            BasicText(
                text = "Pauses cleanly without closing your queue",
                style = typography.xxs.medium.secondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            DialogTextButton(
                text = "Cancel",
                onClick = onDismiss
            )

            DialogTextButton(
                text = "Set",
                enabled = minutes > 0,
                primary = true,
                onClick = {
                    binder?.startSleepTimer(minutes * 60_000L)
                    onDismiss()
                }
            )
        }
    }
}
