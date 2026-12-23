package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerMathTest {

    @Test
    fun `millibel and dB conversions round-trip accurately`() {
        assertEquals(0f, EqualizerMath.millibelsToDb(0), 0.0001f)
        assertEquals(3.5f, EqualizerMath.millibelsToDb(350), 0.0001f)
        assertEquals(-12.25f, EqualizerMath.millibelsToDb(-1225), 0.0001f)

        assertEquals(0, EqualizerMath.dbToMillibels(0f))
        assertEquals(350, EqualizerMath.dbToMillibels(3.5f))
        assertEquals(-1225, EqualizerMath.dbToMillibels(-12.25f))
        assertEquals(0, EqualizerMath.dbToMillibels(Float.NaN))
        assertEquals(0, EqualizerMath.dbToMillibels(Float.POSITIVE_INFINITY))
    }

    @Test
    fun `clamping enforces bounds and handles swapped min max`() {
        assertEquals(-1500, EqualizerMath.clampLevelMb(-2500))
        assertEquals(1500, EqualizerMath.clampLevelMb(3000))
        assertEquals(400, EqualizerMath.clampLevelMb(400))

        // Swapped bounds
        assertEquals(-500, EqualizerMath.clampLevelMb(-900, minLevelMb = 500, maxLevelMb = -500))
        assertEquals(500, EqualizerMath.clampLevelMb(900, minLevelMb = 500, maxLevelMb = -500))

        assertEquals(-15f, EqualizerMath.clampLevelDb(-30f), 0.0001f)
        assertEquals(15f, EqualizerMath.clampLevelDb(30f), 0.0001f)
        assertEquals(0f, EqualizerMath.clampLevelDb(Float.NaN), 0.0001f)
    }

    @Test
    fun `bass boost strength clamps to 0 through 1000`() {
        assertEquals(0, EqualizerMath.clampBassBoostStrength(-50))
        assertEquals(0, EqualizerMath.clampBassBoostStrength(0))
        assertEquals(420, EqualizerMath.clampBassBoostStrength(420))
        assertEquals(1000, EqualizerMath.clampBassBoostStrength(1500))

        assertEquals(0, EqualizerMath.bassBoostPercent(-10))
        assertEquals(65, EqualizerMath.bassBoostPercent(650))
        assertEquals(100, EqualizerMath.bassBoostPercent(2000))
    }

    @Test
    fun `serialize and deserialize bands round-trip and handle malformed input`() {
        val original = listOf(600, 300, 0, -200, 400)
        val serialized = EqualizerMath.serializeBands(original)
        assertEquals("600,300,0,-200,400", serialized)
        assertEquals(original, EqualizerMath.deserializeBands(serialized))

        // Blank and null default to zeros
        assertEquals(listOf(0, 0, 0, 0, 0), EqualizerMath.deserializeBands(null))
        assertEquals(listOf(0, 0, 0, 0, 0), EqualizerMath.deserializeBands("   "))

        // Malformed token stays aligned as 0; out-of-range values clamp
        assertEquals(
            listOf(1500, 0, -1500, 200, 0),
            EqualizerMath.deserializeBands("9999, abc, -9999, 200")
        )

        // Extra values truncated to requested band count
        assertEquals(
            listOf(100, 200, 300),
            EqualizerMath.deserializeBands("100,200,300,400,500", bandCount = 3)
        )

        // Non-positive band count returns empty
        assertTrue(EqualizerMath.deserializeBands("100,200", bandCount = 0).isEmpty())
    }

    @Test
    fun `all required presets exist and preset detection works`() {
        val names = EqualizerPreset.entries.map { it.displayName }
        assertEquals(
            listOf("Flat", "Bass Boost", "Rock", "Pop", "Jazz", "Classical", "Vocal", "Custom"),
            names
        )

        EqualizerPreset.entries
            .filter { it != EqualizerPreset.Custom }
            .forEach { preset ->
                val levels = EqualizerMath.presetBandLevels(preset)
                assertEquals(5, levels.size)
                assertEquals(preset, EqualizerMath.detectPreset(levels))
            }

        assertEquals(
            EqualizerPreset.Custom,
            EqualizerMath.detectPreset(listOf(123, -456, 789, 0, 250))
        )
    }

    @Test
    fun `preset resampling handles non-default band counts`() {
        val single = EqualizerMath.presetBandLevels(EqualizerPreset.Pop, bandCount = 1)
        assertEquals(listOf(500), single)

        val tenBand = EqualizerMath.presetBandLevels(EqualizerPreset.Rock, bandCount = 10)
        assertEquals(10, tenBand.size)
        assertEquals(500, tenBand.first())
        assertEquals(500, tenBand.last())

        val resampledClamped = EqualizerMath.presetBandLevels(
            preset = EqualizerPreset.BassBoost,
            bandCount = 5,
            minLevelMb = -300,
            maxLevelMb = 300
        )
        assertTrue(resampledClamped.all { it in -300..300 })
    }

    @Test
    fun `preset fromName supports name displayName and safe fallback`() {
        assertEquals(EqualizerPreset.BassBoost, EqualizerPreset.fromName("BassBoost"))
        assertEquals(EqualizerPreset.BassBoost, EqualizerPreset.fromName("Bass Boost"))
        assertEquals(EqualizerPreset.Jazz, EqualizerPreset.fromName("jazz"))
        assertEquals(EqualizerPreset.Flat, EqualizerPreset.fromName("UnknownPreset"))
        assertEquals(EqualizerPreset.Flat, EqualizerPreset.fromName(null))
    }

    @Test
    fun `step index conversions handle negative and asymmetric ranges`() {
        val min = -1500
        val max = 1500
        assertEquals(30L, EqualizerMath.stepCount(min, max, 100))
        assertEquals(0L, EqualizerMath.toStepIndex(-1500, min, max, 100))
        assertEquals(15L, EqualizerMath.toStepIndex(0, min, max, 100))
        assertEquals(30L, EqualizerMath.toStepIndex(1500, min, max, 100))
        assertEquals(-1500, EqualizerMath.fromStepIndex(0L, min, max, 100))
        assertEquals(0, EqualizerMath.fromStepIndex(15L, min, max, 100))
        assertEquals(1500, EqualizerMath.fromStepIndex(30L, min, max, 100))

        // Asymmetric range
        assertEquals(27L, EqualizerMath.stepCount(-1200, 1500, 100))
        assertEquals(0, EqualizerMath.fromStepIndex(12L, -1200, 1500, 100))
        assertEquals(1500, EqualizerMath.fromStepIndex(99L, -1200, 1500, 100))
    }

    @Test
    fun `frequency and dB labels format cleanly`() {
        assertEquals("0 Hz", EqualizerMath.formatFrequencyLabel(0))
        assertEquals("60 Hz", EqualizerMath.formatFrequencyLabel(60))
        assertEquals("230 Hz", EqualizerMath.formatFrequencyLabel(230))
        assertEquals("1 kHz", EqualizerMath.formatFrequencyLabel(1000))
        assertEquals("3.6 kHz", EqualizerMath.formatFrequencyLabel(3600))
        assertEquals("14 kHz", EqualizerMath.formatFrequencyLabel(14000))

        assertEquals("0 dB", EqualizerMath.formatDbLabel(0))
        assertEquals("+3 dB", EqualizerMath.formatDbLabel(300))
        assertEquals("-6 dB", EqualizerMath.formatDbLabel(-600))
        assertEquals("+1.5 dB", EqualizerMath.formatDbLabel(150))
        assertEquals("-2.5 dB", EqualizerMath.formatDbLabel(-250))
    }
}
