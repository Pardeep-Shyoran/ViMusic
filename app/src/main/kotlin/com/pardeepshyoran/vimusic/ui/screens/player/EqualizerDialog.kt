package com.pardeepshyoran.vimusic.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.audio.InAppEqualizerManager
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.ui.components.SeekBar
import com.pardeepshyoran.vimusic.ui.components.themed.DefaultDialog
import com.pardeepshyoran.vimusic.ui.components.themed.DialogTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.SecondaryTextButton
import com.pardeepshyoran.vimusic.ui.components.themed.Switch
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.utils.EqualizerMath
import com.pardeepshyoran.vimusic.utils.EqualizerPreset
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold

private const val BASS_BOOST_MIN_PERCENT = 0L
private const val BASS_BOOST_MAX_PERCENT = 100L

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerDialog(
    onDismiss: () -> Unit,
    equalizerManager: InAppEqualizerManager? = null,
    onOpenSystemEqualizer: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val (colorPalette, typography) = LocalAppearance.current

    val audioSessionId = binder?.player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET

    val ownsManager = equalizerManager == null
    val activeManager = remember(equalizerManager, context.applicationContext) {
        equalizerManager ?: InAppEqualizerManager(context.applicationContext)
    }

    DisposableEffect(activeManager, ownsManager, audioSessionId) {
        if (audioSessionId > 0 && (ownsManager || !activeManager.state.value.isAttachedToSession)) {
            activeManager.attach(audioSessionId)
        }
        onDispose {
            if (ownsManager) {
                activeManager.release()
            }
        }
    }

    val eqState by activeManager.state.collectAsState()
    val pendingBandSteps = remember { mutableStateMapOf<Int, Long>() }
    var pendingBassBoostPercent by remember { mutableStateOf<Long?>(null) }
    var isDraggingSlider by remember { mutableStateOf(false) }

    val maxBandStep = EqualizerMath.stepCount(
        minLevelMb = eqState.minLevelMb,
        maxLevelMb = eqState.maxLevelMb,
        stepMb = EqualizerMath.BAND_STEP_MB
    )

    DefaultDialog(onDismiss = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState(), enabled = !isDraggingSlider)
        ) {
            // Header + enable switch
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        pendingBandSteps.clear()
                        pendingBassBoostPercent = null
                        activeManager.setEnabled(!eqState.enabled)
                    }
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.equalizer),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colorPalette.text),
                        modifier = Modifier.size(20.dp)
                    )
                    BasicText(
                        text = "Equalizer",
                        style = typography.s.semiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(isChecked = eqState.enabled)
            }

            // Availability / playback session notices
            AnimatedVisibility(
                visible = !eqState.isEqualizerSupported,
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
                        text = "In-app equalizer is not supported on this device",
                        style = typography.xxs.medium.color(colorPalette.red)
                    )
                }
            }

            AnimatedVisibility(
                visible = eqState.isEqualizerSupported && eqState.isAttachedToSession && !eqState.hasControl,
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
                        text = "Another equalizer controls audio output. Disable it or use System EQ.",
                        style = typography.xxs.medium.color(colorPalette.red)
                    )
                }
            }

            AnimatedVisibility(
                visible = eqState.isEqualizerSupported && eqState.hasControl && eqState.lastError != null,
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
                        text = eqState.lastError.orEmpty(),
                        style = typography.xxs.medium.color(colorPalette.red)
                    )
                }
            }

            AnimatedVisibility(
                visible = eqState.isEqualizerSupported && !eqState.isAttachedToSession,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                BasicText(
                    text = if (eqState.enabled) {
                        "Settings are saved and will apply when playback starts"
                    } else {
                        "Start playback to attach the equalizer to the active audio session"
                    },
                    style = typography.xxs.medium.secondary
                )
            }

            // Controls container (dimmed when disabled)
            val controlsEnabled = eqState.enabled
            val bandsEnabled = controlsEnabled && eqState.isEqualizerSupported && eqState.hasControl
            val bassBoostEnabled = controlsEnabled && eqState.isBassBoostSupported && eqState.isBassBoostStrengthSupported
            val activeAccent = if (controlsEnabled) colorPalette.accent else colorPalette.textDisabled
            val bandsAccent = if (bandsEnabled) colorPalette.accent else colorPalette.textDisabled
            val bassBoostAccent = if (bassBoostEnabled) colorPalette.accent else colorPalette.textDisabled

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (controlsEnabled) 1f else 0.45f)
            ) {
                // Presets
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Presets",
                        style = typography.xs.semiBold
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val glassMode = isGlassSurface
                        EqualizerPreset.entries.forEach { preset ->
                            val isSelected = eqState.preset == preset
                            SecondaryTextButton(
                                text = preset.displayName,
                                enabled = controlsEnabled,
                                alternative = !isSelected,
                                glassElevation = if (isSelected) GlassElevation.Accent else GlassElevation.Subtle,
                                onClick = {
                                    pendingBandSteps.clear()
                                    activeManager.applyPreset(preset)
                                },
                                modifier = if (isSelected && !glassMode) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = activeAccent,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }

                // Frequency bands
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText(
                        text = "Bands",
                        style = typography.xs.semiBold
                    )

                    eqState.bandLevelsMb.forEachIndexed { index, levelMb ->
                        val freqHz = eqState.bandCenterFreqsHz.getOrElse(index) {
                            EqualizerMath.DEFAULT_BAND_CENTER_FREQS_HZ.getOrElse(index) { 0 }
                        }
                        val currentStep = EqualizerMath.toStepIndex(
                            levelMb = levelMb,
                            minLevelMb = eqState.minLevelMb,
                            maxLevelMb = eqState.maxLevelMb,
                            stepMb = EqualizerMath.BAND_STEP_MB
                        )
                        val pendingStep = pendingBandSteps[index]
                        val displayStep = pendingStep ?: currentStep
                        val displayLevelMb = if (pendingStep != null) {
                            EqualizerMath.fromStepIndex(
                                step = pendingStep,
                                minLevelMb = eqState.minLevelMb,
                                maxLevelMb = eqState.maxLevelMb,
                                stepMb = EqualizerMath.BAND_STEP_MB
                            )
                        } else {
                            levelMb
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                BasicText(
                                    text = EqualizerMath.formatFrequencyLabel(freqHz),
                                    style = typography.xxs.medium.secondary
                                )
                                BasicText(
                                    text = EqualizerMath.formatDbLabel(displayLevelMb),
                                    style = typography.xxs.semiBold.color(bandsAccent)
                                )
                            }

                            SeekBar(
                                value = displayStep,
                                minimumValue = 0L,
                                maximumValue = maxBandStep,
                                onDragStart = { startStep ->
                                    if (!bandsEnabled) return@SeekBar
                                    isDraggingSlider = true
                                    val clampedStep = startStep.coerceIn(0L, maxBandStep)
                                    val previousStep = pendingBandSteps[index] ?: currentStep
                                    pendingBandSteps[index] = clampedStep
                                    if (clampedStep != previousStep) {
                                        val level = EqualizerMath.fromStepIndex(
                                            step = clampedStep,
                                            minLevelMb = eqState.minLevelMb,
                                            maxLevelMb = eqState.maxLevelMb,
                                            stepMb = EqualizerMath.BAND_STEP_MB
                                        )
                                        activeManager.setBandLevel(index, level)
                                    }
                                },
                                onDrag = { delta ->
                                    if (!bandsEnabled) return@SeekBar
                                    val base = pendingBandSteps[index] ?: currentStep
                                    val nextStep = (base + delta).coerceIn(0L, maxBandStep)
                                    pendingBandSteps[index] = nextStep
                                    if (nextStep != base) {
                                        val level = EqualizerMath.fromStepIndex(
                                            step = nextStep,
                                            minLevelMb = eqState.minLevelMb,
                                            maxLevelMb = eqState.maxLevelMb,
                                            stepMb = EqualizerMath.BAND_STEP_MB
                                        )
                                        activeManager.setBandLevel(index, level)
                                    }
                                },
                                onDragEnd = {
                                    isDraggingSlider = false
                                    if (!bandsEnabled) return@SeekBar
                                    val finalStep = pendingBandSteps.remove(index) ?: return@SeekBar
                                    val finalLevelMb = EqualizerMath.fromStepIndex(
                                        step = finalStep,
                                        minLevelMb = eqState.minLevelMb,
                                        maxLevelMb = eqState.maxLevelMb,
                                        stepMb = EqualizerMath.BAND_STEP_MB
                                    )
                                    activeManager.setBandLevel(index, finalLevelMb)
                                },
                                color = bandsAccent,
                                backgroundColor = colorPalette.elevatedBackground2,
                                scrubberColor = bandsAccent,
                                shape = RoundedCornerShape(8.dp),
                                drawSteps = false,
                                showDurationRow = false,
                                style = SeekBarStyle.Static,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Bass boost
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val currentBoostPercent = EqualizerMath.bassBoostPercent(eqState.bassBoostStrength).toLong()
                    val displayBoostPercent = pendingBassBoostPercent ?: currentBoostPercent

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BasicText(
                            text = "Bass boost",
                            style = typography.xs.semiBold
                        )
                        BasicText(
                            text = "${displayBoostPercent}%",
                            style = typography.xs.semiBold.color(bassBoostAccent)
                        )
                    }

                    SeekBar(
                        value = displayBoostPercent,
                        minimumValue = BASS_BOOST_MIN_PERCENT,
                        maximumValue = BASS_BOOST_MAX_PERCENT,
                        onDragStart = { startPercent ->
                            if (!bassBoostEnabled) return@SeekBar
                            isDraggingSlider = true
                            val clamped = startPercent.coerceIn(
                                BASS_BOOST_MIN_PERCENT,
                                BASS_BOOST_MAX_PERCENT
                            )
                            val previous = pendingBassBoostPercent ?: currentBoostPercent
                            pendingBassBoostPercent = clamped
                            if (clamped != previous) {
                                activeManager.setBassBoostStrength((clamped * 10L).toInt())
                            }
                        },
                        onDrag = { delta ->
                            if (!bassBoostEnabled) return@SeekBar
                            val base = pendingBassBoostPercent ?: currentBoostPercent
                            val nextPercent = (base + delta).coerceIn(
                                BASS_BOOST_MIN_PERCENT,
                                BASS_BOOST_MAX_PERCENT
                            )
                            pendingBassBoostPercent = nextPercent
                            if (nextPercent != base) {
                                activeManager.setBassBoostStrength((nextPercent * 10L).toInt())
                            }
                        },
                        onDragEnd = {
                            isDraggingSlider = false
                            if (!bassBoostEnabled) return@SeekBar
                            val finalPercent = pendingBassBoostPercent ?: return@SeekBar
                            pendingBassBoostPercent = null
                            activeManager.setBassBoostStrength((finalPercent * 10L).toInt())
                        },
                        color = bassBoostAccent,
                        backgroundColor = colorPalette.elevatedBackground2,
                        scrubberColor = bassBoostAccent,
                        shape = RoundedCornerShape(8.dp),
                        drawSteps = false,
                        showDurationRow = false,
                        style = SeekBarStyle.Static,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!eqState.isBassBoostSupported) {
                        BasicText(
                            text = "Bass boost is not supported on this device",
                            style = typography.xxs.medium.secondary
                        )
                    } else if (!eqState.isBassBoostStrengthSupported) {
                        BasicText(
                            text = "Adjustable bass boost is not supported on this audio output",
                            style = typography.xxs.medium.secondary
                        )
                    }
                }
            }

            if (onOpenSystemEqualizer != null) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SecondaryTextButton(
                        text = "System EQ",
                        onClick = {
                            onDismiss()
                            onOpenSystemEqualizer()
                        }
                    )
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
                    pendingBandSteps.clear()
                    pendingBassBoostPercent = null
                    activeManager.reset()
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
