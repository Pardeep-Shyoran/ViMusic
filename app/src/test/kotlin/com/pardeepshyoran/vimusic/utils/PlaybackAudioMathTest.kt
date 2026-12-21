package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlaybackAudioMathTest {
    @Test
    fun `clampPlaybackSpeed enforces bounds and falls back on non-finite values`() {
        assertEquals(MIN_PLAYBACK_SPEED, clampPlaybackSpeed(0.0f), 0.0001f)
        assertEquals(MIN_PLAYBACK_SPEED, clampPlaybackSpeed(-1.5f), 0.0001f)
        assertEquals(0.25f, clampPlaybackSpeed(0.25f), 0.0001f)
        assertEquals(1.35f, clampPlaybackSpeed(1.35f), 0.0001f)
        assertEquals(2.50f, clampPlaybackSpeed(2.50f), 0.0001f)
        assertEquals(MAX_PLAYBACK_SPEED, clampPlaybackSpeed(4.0f), 0.0001f)

        assertEquals(DEFAULT_PLAYBACK_SPEED, clampPlaybackSpeed(Float.NaN), 0.0001f)
        assertEquals(DEFAULT_PLAYBACK_SPEED, clampPlaybackSpeed(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(DEFAULT_PLAYBACK_SPEED, clampPlaybackSpeed(Float.NEGATIVE_INFINITY), 0.0001f)
    }

    @Test
    fun `clampPlaybackPitch enforces bounds and falls back on non-finite values`() {
        assertEquals(MIN_PLAYBACK_PITCH, clampPlaybackPitch(0.1f), 0.0001f)
        assertEquals(0.50f, clampPlaybackPitch(0.50f), 0.0001f)
        assertEquals(1.25f, clampPlaybackPitch(1.25f), 0.0001f)
        assertEquals(2.00f, clampPlaybackPitch(2.00f), 0.0001f)
        assertEquals(MAX_PLAYBACK_PITCH, clampPlaybackPitch(2.50f), 0.0001f)

        assertEquals(DEFAULT_PLAYBACK_PITCH, clampPlaybackPitch(Float.NaN), 0.0001f)
        assertEquals(DEFAULT_PLAYBACK_PITCH, clampPlaybackPitch(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(DEFAULT_PLAYBACK_PITCH, clampPlaybackPitch(Float.NEGATIVE_INFINITY), 0.0001f)
    }

    @Test
    fun `snapToStep eliminates IEEE-754 drift and clamps to bounds`() {
        assertEquals(1.15f, snapToStep(1.1500001f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
        assertEquals(1.05f, snapToStep(1.0499999f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
        assertEquals(0.75f, snapToStep(0.73f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
        assertEquals(MIN_PLAYBACK_SPEED, snapToStep(0.10f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
        assertEquals(MAX_PLAYBACK_SPEED, snapToStep(3.10f, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)

        assertEquals(16f, snapToStep(15.6f, 2f, MIN_LYRICS_FONT_SIZE_SP, MAX_LYRICS_FONT_SIZE_SP), 0f)
        assertEquals(MIN_PLAYBACK_SPEED, snapToStep(Float.NaN, PLAYBACK_SPEED_STEP, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
        assertEquals(MIN_PLAYBACK_SPEED, snapToStep(1.2f, 0f, MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED), 0f)
    }

    @Test
    fun `computeLinkedPitch matches speed within pitch bounds and clamps extremes`() {
        assertEquals(1.25f, computeLinkedPitch(1.25f), 0.0001f)
        assertEquals(2.00f, computeLinkedPitch(2.50f), 0.0001f)
        assertEquals(0.50f, computeLinkedPitch(0.25f), 0.0001f)
        assertEquals(1.00f, computeLinkedPitch(Float.NaN), 0.0001f)
    }

    @Test
    fun `volume boost clamping, percent, and clipping warning threshold`() {
        assertEquals(0, clampVolumeBoostMb(-500))
        assertEquals(0, clampVolumeBoostMb(0))
        assertEquals(750, clampVolumeBoostMb(750))
        assertEquals(2000, clampVolumeBoostMb(2000))
        assertEquals(2000, clampVolumeBoostMb(3500))

        assertEquals(0, volumeBoostPercent(-100))
        assertEquals(150, volumeBoostPercent(1500))
        assertEquals(200, volumeBoostPercent(2500))

        assertFalse(shouldShowClippingWarning(0))
        assertFalse(shouldShowClippingWarning(1500))
        assertTrue(shouldShowClippingWarning(1501))
        assertTrue(shouldShowClippingWarning(1550))
        assertTrue(shouldShowClippingWarning(2500))
    }

    @Test
    fun `shouldEnableLoudnessEnhancer reflects normalization and positive boost`() {
        assertFalse(shouldEnableLoudnessEnhancer(normalizationEnabled = false, volumeBoostMb = 0))
        assertFalse(shouldEnableLoudnessEnhancer(normalizationEnabled = false, volumeBoostMb = -100))
        assertTrue(shouldEnableLoudnessEnhancer(normalizationEnabled = true, volumeBoostMb = 0))
        assertTrue(shouldEnableLoudnessEnhancer(normalizationEnabled = false, volumeBoostMb = 50))
        assertTrue(shouldEnableLoudnessEnhancer(normalizationEnabled = true, volumeBoostMb = 500))
    }

    @Test
    fun `computeCombinedTargetGainMb combines normalization, boost, and clamps range`() {
        // Normalization disabled -> only clamped boost
        assertEquals(0, computeCombinedTargetGainMb(false, -8.5f, 0))
        assertEquals(650, computeCombinedTargetGainMb(false, 10.0f, 650))
        assertEquals(2000, computeCombinedTargetGainMb(false, -20.0f, 2500))

        // Normalization enabled with null / NaN / Infinity loudnessDb falls back to 0 dB (+500 mB offset)
        assertEquals(500, computeCombinedTargetGainMb(true, null, 0))
        assertEquals(500, computeCombinedTargetGainMb(true, Float.NaN, 0))
        assertEquals(500, computeCombinedTargetGainMb(true, Float.POSITIVE_INFINITY, 0))
        assertEquals(900, computeCombinedTargetGainMb(true, null, 400))

        // Positive and negative loudnessDb combined with boost
        // -((-6.0f * 100)) + 500 + 300 = 600 + 500 + 300 = 1400
        assertEquals(1400, computeCombinedTargetGainMb(true, -6.0f, 300))
        // -((10.0f * 100)) + 500 + 0 = -500
        assertEquals(-500, computeCombinedTargetGainMb(true, 10.0f, 0))

        // Combined gain clamped to [-2000, 2500]
        assertEquals(MIN_COMBINED_GAIN_MB, computeCombinedTargetGainMb(true, 40.0f, 0))
        assertEquals(MAX_COMBINED_GAIN_MB, computeCombinedTargetGainMb(true, -25.0f, 1000))
    }

    @Test
    fun `isPlaybackModified detects any deviation from defaults`() {
        assertFalse(isPlaybackModified(1.0f, 1.0f, 0))
        assertFalse(isPlaybackModified(1.0005f, 0.9995f, -10))
        assertFalse(isPlaybackModified(Float.NaN, Float.NaN, 0))

        assertTrue(isPlaybackModified(1.05f, 1.0f, 0))
        assertTrue(isPlaybackModified(1.0f, 0.95f, 0))
        assertTrue(isPlaybackModified(1.0f, 1.0f, 50))
    }

    @Test
    fun `formatPlaybackBadgeText always uses dot decimal separator regardless of locale`() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("1.0x", formatPlaybackBadgeText(1.0f, 1.0f, 0))
            assertEquals("1.25x", formatPlaybackBadgeText(1.25f, 1.0f, 0))
            assertEquals("1.5x", formatPlaybackBadgeText(1.5f, 1.0f, 0))
            assertEquals("P1.15x", formatPlaybackBadgeText(1.0f, 1.15f, 0))
            assertEquals("+50%", formatPlaybackBadgeText(1.0f, 1.0f, 500))
            assertEquals("1.5x · P1.2x · +50%", formatPlaybackBadgeText(1.5f, 1.2f, 500))
            assertEquals("2.5x · P0.5x · +200%", formatPlaybackBadgeText(5.0f, 0.1f, 3000))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `clampLyricsFontSize enforces bounds and falls back on non-finite values`() {
        assertEquals(MIN_LYRICS_FONT_SIZE_SP, clampLyricsFontSize(8f), 0.0001f)
        assertEquals(12f, clampLyricsFontSize(12f), 0.0001f)
        assertEquals(20f, clampLyricsFontSize(20f), 0.0001f)
        assertEquals(28f, clampLyricsFontSize(28f), 0.0001f)
        assertEquals(MAX_LYRICS_FONT_SIZE_SP, clampLyricsFontSize(40f), 0.0001f)
        assertEquals(DEFAULT_LYRICS_FONT_SIZE_SP, clampLyricsFontSize(Float.NaN), 0.0001f)
        assertEquals(DEFAULT_LYRICS_FONT_SIZE_SP, clampLyricsFontSize(Float.POSITIVE_INFINITY), 0.0001f)
    }
}
