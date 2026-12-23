package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.ui.components.SeekBar
import com.pardeepshyoran.vimusic.ui.components.themed.DefaultDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DialogTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.Switch
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.ui.styling.primaryButton
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.MAX_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.MAX_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.MAX_VOLUME_BOOST_MB
import com.pardeepshyoran.vimusic.utils.MIN_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.MIN_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.MIN_VOLUME_BOOST_MB
import com.pardeepshyoran.vimusic.utils.PLAYBACK_PITCH_STEP
import com.pardeepshyoran.vimusic.utils.PLAYBACK_SPEED_STEP
import com.pardeepshyoran.vimusic.utils.VOLUME_BOOST_STEP_MB
import com.pardeepshyoran.vimusic.utils.clampPlaybackPitch
import com.pardeepshyoran.vimusic.utils.clampPlaybackSpeed
import com.pardeepshyoran.vimusic.utils.clampVolumeBoostMb
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.computeLinkedPitch
import com.pardeepshyoran.vimusic.utils.linkSpeedAndPitchKey
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.playbackPitchKey
import com.pardeepshyoran.vimusic.utils.playbackSpeedKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.shouldShowClippingWarning
import com.pardeepshyoran.vimusic.utils.snapToStep
import com.pardeepshyoran.vimusic.utils.volumeBoostKey
import com.pardeepshyoran.vimusic.utils.volumeBoostPercent
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val SPEED_MIN_STEP = 5L
private const val SPEED_MAX_STEP = 50L
private const val PITCH_MIN_STEP = 10L
private const val PITCH_MAX_STEP = 40L
private const val BOOST_MIN_STEP = 0L
private const val BOOST_MAX_STEP = 40L

private val SpeedPresets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsDialog(
    onDismiss: () -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current

    var playbackSpeed by rememberPreference(playbackSpeedKey, DEFAULT_PLAYBACK_SPEED)
    var playbackPitch by rememberPreference(playbackPitchKey, DEFAULT_PLAYBACK_PITCH)
    var linkSpeedAndPitch by rememberPreference(linkSpeedAndPitchKey, false)
    var volumeBoost by rememberPreference(volumeBoostKey, MIN_VOLUME_BOOST_MB)

    var pendingSpeedStep by remember { mutableStateOf<Long?>(null) }
    var pendingPitchStep by remember { mutableStateOf<Long?>(null) }
    var pendingBoostStep by remember { mutableStateOf<Long?>(null) }

    fun updateSpeed(newSpeed: Float) {
        val clampedSpeed = snapToStep(
            value = newSpeed,
            step = PLAYBACK_SPEED_STEP,
            min = MIN_PLAYBACK_SPEED,
            max = MAX_PLAYBACK_SPEED
        )
        pendingSpeedStep = null
        playbackSpeed = clampedSpeed
        if (linkSpeedAndPitch) {
            pendingPitchStep = null
            playbackPitch = computeLinkedPitch(clampedSpeed)
        }
    }

    fun updatePitch(newPitch: Float) {
        val clampedPitch = snapToStep(
            value = newPitch,
            step = PLAYBACK_PITCH_STEP,
            min = MIN_PLAYBACK_PITCH,
            max = MAX_PLAYBACK_PITCH
        )
        pendingPitchStep = null
        playbackPitch = clampedPitch
        linkSpeedAndPitch = false
    }

    fun updateBoostMb(newBoostMb: Int) {
        pendingBoostStep = null
        volumeBoost = clampVolumeBoostMb(newBoostMb)
    }

    val clampedSpeed = clampPlaybackSpeed(playbackSpeed)
    val currentSpeedStep = (clampedSpeed * 20f).roundToLong().coerceIn(SPEED_MIN_STEP, SPEED_MAX_STEP)
    val displaySpeed = pendingSpeedStep?.let { step ->
        snapToStep(step / 20f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
    } ?: clampedSpeed

    val clampedPitch = clampPlaybackPitch(playbackPitch)
    val currentPitchStep = (clampedPitch * 20f).roundToLong().coerceIn(PITCH_MIN_STEP, PITCH_MAX_STEP)
    val displayPitch = pendingPitchStep?.let { step ->
        snapToStep(step / 20f, PLAYBACK_PITCH_STEP, MIN_PLAYBACK_PITCH, MAX_PLAYBACK_PITCH)
    } ?: clampedPitch

    val clampedBoostMb = clampVolumeBoostMb(volumeBoost)
    val currentBoostStep = (clampedBoostMb / VOLUME_BOOST_STEP_MB).toLong().coerceIn(BOOST_MIN_STEP, BOOST_MAX_STEP)
    val displayBoostMb = pendingBoostStep?.let { step ->
        clampVolumeBoostMb((step * VOLUME_BOOST_STEP_MB).toInt())
    } ?: clampedBoostMb
    val displayBoostPercent = volumeBoostPercent(displayBoostMb)

    DefaultDialog(
        onDismiss = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            BasicText(
                text = "Playback settings",
                style = typography.s.semiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )

            // Playback Speed
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BasicText(
                        text = "Playback speed",
                        style = typography.xs.semiBold
                    )
                    BasicText(
                        text = String.format(Locale.US, "%.2fx", displaySpeed),
                        style = typography.xs.semiBold.color(colorPalette.accent)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StepperButton(
                        icon = R.drawable.remove,
                        contentDescription = "Decrease",
                        enabled = displaySpeed > MIN_PLAYBACK_SPEED + 0.001f,
                        onClick = { updateSpeed(displaySpeed - PLAYBACK_SPEED_STEP) }
                    )

                    SeekBar(
                        value = pendingSpeedStep ?: currentSpeedStep,
                        minimumValue = SPEED_MIN_STEP,
                        maximumValue = SPEED_MAX_STEP,
                        onDragStart = { startStep ->
                            pendingSpeedStep = startStep.coerceIn(SPEED_MIN_STEP, SPEED_MAX_STEP)
                        },
                        onDrag = { delta ->
                            pendingSpeedStep = (pendingSpeedStep ?: currentSpeedStep)
                                .plus(delta)
                                .coerceIn(SPEED_MIN_STEP, SPEED_MAX_STEP)
                        },
                        onDragEnd = {
                            pendingSpeedStep?.let { step ->
                                updateSpeed(step / 20f)
                            }
                            pendingSpeedStep = null
                        },
                        color = colorPalette.accent,
                        backgroundColor = colorPalette.elevatedBackground2,
                        scrubberColor = colorPalette.accent,
                        shape = RoundedCornerShape(8.dp),
                        drawSteps = false,
                        showDurationRow = false,
                        style = SeekBarStyle.Static,
                        modifier = Modifier.weight(1f)
                    )

                    StepperButton(
                        icon = R.drawable.add,
                        contentDescription = "Increase",
                        enabled = displaySpeed < MAX_PLAYBACK_SPEED - 0.001f,
                        onClick = { updateSpeed(displaySpeed + PLAYBACK_SPEED_STEP) }
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val glassMode = isGlassSurface
                    SpeedPresets.forEach { preset ->
                        val isSelected = abs(displaySpeed - preset) < 0.001f
                        SecondaryTextButton(
                            text = formatPresetSpeed(preset),
                            onClick = { updateSpeed(preset) },
                            alternative = !isSelected,
                            glassElevation = if (isSelected) GlassElevation.Accent else GlassElevation.Subtle,
                            modifier = if (isSelected && !glassMode) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = colorPalette.accent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }

            // Pitch
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BasicText(
                        text = "Pitch",
                        style = typography.xs.semiBold
                    )
                    BasicText(
                        text = String.format(Locale.US, "%.2fx", displayPitch),
                        style = typography.xs.semiBold.color(colorPalette.accent)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StepperButton(
                        icon = R.drawable.remove,
                        contentDescription = "Decrease",
                        enabled = displayPitch > MIN_PLAYBACK_PITCH + 0.001f,
                        onClick = { updatePitch(displayPitch - PLAYBACK_PITCH_STEP) }
                    )

                    SeekBar(
                        value = pendingPitchStep ?: currentPitchStep,
                        minimumValue = PITCH_MIN_STEP,
                        maximumValue = PITCH_MAX_STEP,
                        onDragStart = { startStep ->
                            pendingPitchStep = startStep.coerceIn(PITCH_MIN_STEP, PITCH_MAX_STEP)
                        },
                        onDrag = { delta ->
                            pendingPitchStep = (pendingPitchStep ?: currentPitchStep)
                                .plus(delta)
                                .coerceIn(PITCH_MIN_STEP, PITCH_MAX_STEP)
                        },
                        onDragEnd = {
                            pendingPitchStep?.let { step ->
                                updatePitch(step / 20f)
                            }
                            pendingPitchStep = null
                        },
                        color = colorPalette.accent,
                        backgroundColor = colorPalette.elevatedBackground2,
                        scrubberColor = colorPalette.accent,
                        shape = RoundedCornerShape(8.dp),
                        drawSteps = false,
                        showDurationRow = false,
                        style = SeekBarStyle.Static,
                        modifier = Modifier.weight(1f)
                    )

                    StepperButton(
                        icon = R.drawable.add,
                        contentDescription = "Increase",
                        enabled = displayPitch < MAX_PLAYBACK_PITCH - 0.001f,
                        onClick = { updatePitch(displayPitch + PLAYBACK_PITCH_STEP) }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val newLink = !linkSpeedAndPitch
                            linkSpeedAndPitch = newLink
                            if (newLink) {
                                pendingPitchStep = null
                                playbackPitch = computeLinkedPitch(clampPlaybackSpeed(playbackSpeed))
                            }
                        }
                        .padding(vertical = 6.dp)
                ) {
                    BasicText(
                        text = "Link pitch to speed",
                        style = typography.xs.medium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )
                    Switch(isChecked = linkSpeedAndPitch)
                }
            }

            // Volume Boost
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BasicText(
                        text = "Volume boost",
                        style = typography.xs.semiBold
                    )
                    BasicText(
                        text = if (displayBoostPercent > 0) {
                            String.format(Locale.US, "+%d%%", displayBoostPercent)
                        } else {
                            "0%"
                        },
                        style = typography.xs.semiBold.color(
                            if (shouldShowClippingWarning(displayBoostMb)) colorPalette.red else colorPalette.accent
                        )
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StepperButton(
                        icon = R.drawable.remove,
                        contentDescription = "Decrease",
                        enabled = displayBoostMb > MIN_VOLUME_BOOST_MB,
                        onClick = { updateBoostMb(displayBoostMb - VOLUME_BOOST_STEP_MB) }
                    )

                    SeekBar(
                        value = pendingBoostStep ?: currentBoostStep,
                        minimumValue = BOOST_MIN_STEP,
                        maximumValue = BOOST_MAX_STEP,
                        onDragStart = { startStep ->
                            pendingBoostStep = startStep.coerceIn(BOOST_MIN_STEP, BOOST_MAX_STEP)
                        },
                        onDrag = { delta ->
                            pendingBoostStep = (pendingBoostStep ?: currentBoostStep)
                                .plus(delta)
                                .coerceIn(BOOST_MIN_STEP, BOOST_MAX_STEP)
                        },
                        onDragEnd = {
                            pendingBoostStep?.let { step ->
                                updateBoostMb((step * VOLUME_BOOST_STEP_MB).toInt())
                            }
                            pendingBoostStep = null
                        },
                        color = if (shouldShowClippingWarning(displayBoostMb)) colorPalette.red else colorPalette.accent,
                        backgroundColor = colorPalette.elevatedBackground2,
                        scrubberColor = if (shouldShowClippingWarning(displayBoostMb)) colorPalette.red else colorPalette.accent,
                        shape = RoundedCornerShape(8.dp),
                        drawSteps = false,
                        showDurationRow = false,
                        style = SeekBarStyle.Static,
                        modifier = Modifier.weight(1f)
                    )

                    StepperButton(
                        icon = R.drawable.add,
                        contentDescription = "Increase",
                        enabled = displayBoostMb < MAX_VOLUME_BOOST_MB,
                        onClick = { updateBoostMb(displayBoostMb + VOLUME_BOOST_STEP_MB) }
                    )
                }

                AnimatedVisibility(
                    visible = shouldShowClippingWarning(displayBoostMb),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            painter = painterResource(R.drawable.alert_circle),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(colorPalette.red),
                            modifier = Modifier.size(16.dp)
                        )
                        BasicText(
                            text = "High boost levels may cause audio clipping",
                            style = typography.xxs.medium.color(colorPalette.red)
                        )
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
        ) {
            DialogTextButton(
                text = "Reset",
                onClick = {
                    pendingSpeedStep = null
                    pendingPitchStep = null
                    pendingBoostStep = null
                    playbackSpeed = DEFAULT_PLAYBACK_SPEED
                    playbackPitch = DEFAULT_PLAYBACK_PITCH
                    linkSpeedAndPitch = false
                    volumeBoost = MIN_VOLUME_BOOST_MB
                }
            )

            DialogTextButton(
                text = "Done",
                primary = true,
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun StepperButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorPalette = LocalAppearance.current.colorPalette

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .size(32.dp)
            .glassSurface(
                shape = CircleShape,
                elevation = GlassElevation.Subtle,
                solidColor = colorPalette.primaryButton
            )
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(colorPalette.text),
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun formatPresetSpeed(speed: Float): String {
    val hundredths = (speed * 100f).roundToInt()
    return if (hundredths % 10 == 0) {
        String.format(Locale.US, "%.1fx", hundredths / 100f)
    } else {
        String.format(Locale.US, "%.2fx", hundredths / 100f)
    }
}
