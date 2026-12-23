package com.pardeepshyoran.vimusic.utils

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class EqualizerPreset(
    val displayName: String,
    val defaultBandLevelsMb: List<Int>?
) {
    Flat("Flat", listOf(0, 0, 0, 0, 0)),
    BassBoost("Bass Boost", listOf(600, 400, 0, -100, 100)),
    Rock("Rock", listOf(500, 300, -100, 300, 500)),
    Pop("Pop", listOf(-100, 300, 500, 300, -100)),
    Jazz("Jazz", listOf(400, 200, -150, 200, 400)),
    Classical("Classical", listOf(300, 200, 0, 150, 350)),
    Vocal("Vocal", listOf(-200, 0, 400, 300, -100)),
    Custom("Custom", null);

    companion object {
        fun fromName(name: String?): EqualizerPreset {
            if (name.isNullOrBlank()) return Flat
            return entries.firstOrNull {
                it.name.equals(name, ignoreCase = true) ||
                    it.displayName.equals(name, ignoreCase = true)
            } ?: Flat
        }
    }
}

object EqualizerMath {
    const val DEFAULT_BAND_COUNT = 5
    const val DEFAULT_MIN_LEVEL_MB = -1500
    const val DEFAULT_MAX_LEVEL_MB = 1500
    const val BAND_STEP_MB = 100

    const val MIN_BASS_BOOST_STRENGTH = 0
    const val MAX_BASS_BOOST_STRENGTH = 1000
    const val DEFAULT_BASS_BOOST_STRENGTH = 0

    val DEFAULT_BAND_CENTER_FREQS_HZ: List<Int> = listOf(60, 230, 910, 3600, 14000)

    fun millibelsToDb(millibels: Int): Float = millibels / 100f

    fun dbToMillibels(db: Float): Int =
        if (!db.isFinite()) 0 else (db * 100f).roundToInt()

    fun clampLevelMb(
        levelMb: Int,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB
    ): Int {
        val low = minOf(minLevelMb, maxLevelMb)
        val high = maxOf(minLevelMb, maxLevelMb)
        return levelMb.coerceIn(low, high)
    }

    fun clampLevelDb(
        db: Float,
        minDb: Float = millibelsToDb(DEFAULT_MIN_LEVEL_MB),
        maxDb: Float = millibelsToDb(DEFAULT_MAX_LEVEL_MB)
    ): Float {
        if (!minDb.isFinite() || !maxDb.isFinite()) return 0f
        val low = minOf(minDb, maxDb)
        val high = maxOf(minDb, maxDb)
        val safeDb = if (db.isFinite()) db else 0f
        return safeDb.coerceIn(low, high)
    }

    fun clampBandLevels(
        levelsMb: List<Int>,
        bandCount: Int = levelsMb.size,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB
    ): List<Int> {
        if (bandCount <= 0) return emptyList()
        return List(bandCount) { index ->
            clampLevelMb(levelsMb.getOrElse(index) { 0 }, minLevelMb, maxLevelMb)
        }
    }

    fun clampBassBoostStrength(strength: Int): Int =
        strength.coerceIn(MIN_BASS_BOOST_STRENGTH, MAX_BASS_BOOST_STRENGTH)

    fun bassBoostPercent(strength: Int): Int =
        clampBassBoostStrength(strength) / 10

    fun serializeBands(levelsMb: List<Int>): String =
        levelsMb.joinToString(separator = ",")

    fun deserializeBands(
        serialized: String?,
        bandCount: Int = DEFAULT_BAND_COUNT,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB
    ): List<Int> {
        if (bandCount <= 0) return emptyList()
        if (serialized.isNullOrBlank()) {
            return List(bandCount) { clampLevelMb(0, minLevelMb, maxLevelMb) }
        }
        val parsed = serialized
            .split(',')
            .map { token -> token.trim().toIntOrNull() ?: 0 }
        return clampBandLevels(parsed, bandCount, minLevelMb, maxLevelMb)
    }

    fun presetBandLevels(
        preset: EqualizerPreset,
        bandCount: Int = DEFAULT_BAND_COUNT,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB
    ): List<Int> {
        if (bandCount <= 0) return emptyList()
        val template = preset.defaultBandLevelsMb
            ?: return List(bandCount) { clampLevelMb(0, minLevelMb, maxLevelMb) }

        if (bandCount == template.size) {
            return clampBandLevels(template, bandCount, minLevelMb, maxLevelMb)
        }
        if (bandCount == 1) {
            return listOf(clampLevelMb(template[template.size / 2], minLevelMb, maxLevelMb))
        }

        val lastTemplateIndex = template.lastIndex.toFloat()
        val lastOutputIndex = (bandCount - 1).toFloat()
        return List(bandCount) { index ->
            val position = (index / lastOutputIndex) * lastTemplateIndex
            val lower = position.toInt().coerceIn(0, template.lastIndex)
            val upper = (lower + 1).coerceIn(0, template.lastIndex)
            val fraction = position - lower
            val interpolated = template[lower] + (template[upper] - template[lower]) * fraction
            clampLevelMb(interpolated.roundToInt(), minLevelMb, maxLevelMb)
        }
    }

    fun detectPreset(
        levelsMb: List<Int>,
        bandCount: Int = levelsMb.size,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB
    ): EqualizerPreset {
        if (bandCount <= 0) return EqualizerPreset.Flat
        val clamped = clampBandLevels(levelsMb, bandCount, minLevelMb, maxLevelMb)
        return EqualizerPreset.entries
            .filter { it != EqualizerPreset.Custom }
            .firstOrNull { preset ->
                presetBandLevels(preset, bandCount, minLevelMb, maxLevelMb) == clamped
            } ?: EqualizerPreset.Custom
    }

    fun stepCount(
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB,
        stepMb: Int = BAND_STEP_MB
    ): Long {
        val low = minOf(minLevelMb, maxLevelMb)
        val high = maxOf(minLevelMb, maxLevelMb)
        val safeStep = stepMb.coerceAtLeast(1)
        return ((high - low).toFloat() / safeStep).roundToLong().coerceAtLeast(1L)
    }

    fun toStepIndex(
        levelMb: Int,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB,
        stepMb: Int = BAND_STEP_MB
    ): Long {
        val low = minOf(minLevelMb, maxLevelMb)
        val high = maxOf(minLevelMb, maxLevelMb)
        val safeStep = stepMb.coerceAtLeast(1)
        val maxStep = stepCount(low, high, safeStep)
        val clamped = clampLevelMb(levelMb, low, high)
        return ((clamped - low).toFloat() / safeStep).roundToLong().coerceIn(0L, maxStep)
    }

    fun fromStepIndex(
        step: Long,
        minLevelMb: Int = DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = DEFAULT_MAX_LEVEL_MB,
        stepMb: Int = BAND_STEP_MB
    ): Int {
        val low = minOf(minLevelMb, maxLevelMb)
        val high = maxOf(minLevelMb, maxLevelMb)
        val safeStep = stepMb.coerceAtLeast(1)
        val maxStep = stepCount(low, high, safeStep)
        val safeStepIndex = step.coerceIn(0L, maxStep)
        return clampLevelMb((low + safeStepIndex * safeStep).toInt(), low, high)
    }

    fun formatFrequencyLabel(freqHz: Int): String {
        if (freqHz <= 0) return "0 Hz"
        return if (freqHz < 1000) {
            "$freqHz Hz"
        } else if (freqHz % 1000 == 0) {
            "${freqHz / 1000} kHz"
        } else {
            String.format(Locale.US, "%.1f kHz", freqHz / 1000f)
        }
    }

    fun formatDbLabel(millibels: Int): String {
        if (millibels == 0) return "0 dB"
        return if (millibels % 100 == 0) {
            String.format(Locale.US, "%+d dB", millibels / 100)
        } else {
            String.format(Locale.US, "%+.1f dB", millibelsToDb(millibels))
        }
    }
}
