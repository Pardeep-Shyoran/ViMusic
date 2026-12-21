package com.pardeepshyoran.vimusic.utils

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

const val MIN_PLAYBACK_SPEED = 0.25f
const val MAX_PLAYBACK_SPEED = 2.50f
const val DEFAULT_PLAYBACK_SPEED = 1.0f
const val PLAYBACK_SPEED_STEP = 0.05f

const val MIN_PLAYBACK_PITCH = 0.50f
const val MAX_PLAYBACK_PITCH = 2.00f
const val DEFAULT_PLAYBACK_PITCH = 1.0f
const val PLAYBACK_PITCH_STEP = 0.05f

const val MIN_VOLUME_BOOST_MB = 0
const val MAX_VOLUME_BOOST_MB = 2000
const val VOLUME_BOOST_STEP_MB = 50
const val VOLUME_BOOST_CLIPPING_WARNING_MB = 1500 // 150%

const val NORMALIZATION_TARGET_OFFSET_MB = 500
const val MIN_COMBINED_GAIN_MB = -2000
const val MAX_COMBINED_GAIN_MB = 2500

const val MIN_LYRICS_FONT_SIZE_SP = 12f
const val MAX_LYRICS_FONT_SIZE_SP = 28f
const val DEFAULT_LYRICS_FONT_SIZE_SP = 16f

fun clampPlaybackSpeed(speed: Float): Float =
    if (!speed.isFinite()) DEFAULT_PLAYBACK_SPEED
    else speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)

fun clampPlaybackPitch(pitch: Float): Float =
    if (!pitch.isFinite()) DEFAULT_PLAYBACK_PITCH
    else pitch.coerceIn(MIN_PLAYBACK_PITCH, MAX_PLAYBACK_PITCH)

fun snapToStep(value: Float, step: Float, min: Float, max: Float): Float {
    if (!value.isFinite() || !min.isFinite() || !max.isFinite() || !step.isFinite() || step <= 0f) {
        return if (min.isFinite()) min else 0f
    }
    val clamped = value.coerceIn(min, max)
    val snapped = if (step < 1f) {
        val invStep = (1f / step).roundToInt().coerceAtLeast(1)
        (clamped * invStep).roundToInt() / invStep.toFloat()
    } else {
        (clamped / step).roundToInt() * step
    }
    return snapped.coerceIn(min, max)
}

fun computeLinkedPitch(newSpeed: Float): Float =
    clampPlaybackPitch(clampPlaybackSpeed(newSpeed))

fun clampVolumeBoostMb(boostMb: Int): Int =
    boostMb.coerceIn(MIN_VOLUME_BOOST_MB, MAX_VOLUME_BOOST_MB)

fun volumeBoostPercent(boostMb: Int): Int =
    clampVolumeBoostMb(boostMb) / 10

fun shouldShowClippingWarning(boostMb: Int): Boolean =
    clampVolumeBoostMb(boostMb) > VOLUME_BOOST_CLIPPING_WARNING_MB

fun shouldEnableLoudnessEnhancer(normalizationEnabled: Boolean, volumeBoostMb: Int): Boolean =
    normalizationEnabled || clampVolumeBoostMb(volumeBoostMb) > 0

fun computeCombinedTargetGainMb(
    normalizationEnabled: Boolean,
    loudnessDb: Float?,
    volumeBoostMb: Int
): Int {
    val normMb = if (normalizationEnabled) {
        -(((loudnessDb?.takeIf { it.isFinite() } ?: 0f) * 100f).toInt()) + NORMALIZATION_TARGET_OFFSET_MB
    } else {
        0
    }
    val boostMb = clampVolumeBoostMb(volumeBoostMb)
    return (normMb + boostMb).coerceIn(MIN_COMBINED_GAIN_MB, MAX_COMBINED_GAIN_MB)
}

fun isPlaybackModified(speed: Float, pitch: Float, volumeBoostMb: Int): Boolean {
    val clampedSpeed = clampPlaybackSpeed(speed)
    val clampedPitch = clampPlaybackPitch(pitch)
    val clampedBoost = clampVolumeBoostMb(volumeBoostMb)
    return abs(clampedSpeed - DEFAULT_PLAYBACK_SPEED) > 0.001f ||
        abs(clampedPitch - DEFAULT_PLAYBACK_PITCH) > 0.001f ||
        clampedBoost > 0
}

private fun formatMultiplier(value: Float): String {
    val hundredths = (value * 100f).roundToInt()
    return if (hundredths % 10 == 0) {
        String.format(Locale.US, "%.1fx", hundredths / 100f)
    } else {
        String.format(Locale.US, "%.2fx", hundredths / 100f)
    }
}

fun formatPlaybackBadgeText(speed: Float, pitch: Float, volumeBoostMb: Int): String {
    val clampedSpeed = clampPlaybackSpeed(speed)
    val clampedPitch = clampPlaybackPitch(pitch)
    val clampedBoost = clampVolumeBoostMb(volumeBoostMb)

    val parts = buildList {
        if (abs(clampedSpeed - DEFAULT_PLAYBACK_SPEED) > 0.001f) {
            add(formatMultiplier(clampedSpeed))
        }
        if (abs(clampedPitch - DEFAULT_PLAYBACK_PITCH) > 0.001f) {
            add("P${formatMultiplier(clampedPitch)}")
        }
        if (clampedBoost > 0) {
            add(String.format(Locale.US, "+%d%%", volumeBoostPercent(clampedBoost)))
        }
    }

    return if (parts.isEmpty()) "1.0x" else parts.joinToString(" · ")
}

fun clampLyricsFontSize(sizeSp: Float): Float =
    if (!sizeSp.isFinite()) DEFAULT_LYRICS_FONT_SIZE_SP
    else sizeSp.coerceIn(MIN_LYRICS_FONT_SIZE_SP, MAX_LYRICS_FONT_SIZE_SP)
