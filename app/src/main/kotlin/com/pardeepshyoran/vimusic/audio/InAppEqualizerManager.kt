package com.pardeepshyoran.vimusic.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.pardeepshyoran.vimusic.utils.EqualizerMath
import com.pardeepshyoran.vimusic.utils.EqualizerPreset
import com.pardeepshyoran.vimusic.utils.preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InAppEqualizerState(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.Flat,
    val bandLevelsMb: List<Int> = List(EqualizerMath.DEFAULT_BAND_COUNT) { 0 },
    val bandCenterFreqsHz: List<Int> = EqualizerMath.DEFAULT_BAND_CENTER_FREQS_HZ,
    val minLevelMb: Int = EqualizerMath.DEFAULT_MIN_LEVEL_MB,
    val maxLevelMb: Int = EqualizerMath.DEFAULT_MAX_LEVEL_MB,
    val bassBoostStrength: Int = EqualizerMath.DEFAULT_BASS_BOOST_STRENGTH,
    val isEqualizerSupported: Boolean = true,
    val isBassBoostSupported: Boolean = true,
    val isAttachedToSession: Boolean = false
)

@androidx.annotation.OptIn(UnstableApi::class)
class InAppEqualizerManager(context: Context) {
    private val appContext: Context = context.applicationContext
    private val sharedPreferences: SharedPreferences = appContext.preferences
    private val lock = Any()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var isListenerRegistered = false

    private val _state = MutableStateFlow(loadPersistedState())
    val state: StateFlow<InAppEqualizerState> = _state.asStateFlow()

    private val preferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == null || changedKey.startsWith(PREF_PREFIX)) {
                refreshFromPreferences()
            }
        }

    init {
        registerPreferenceListener()
    }

    fun attach(audioSessionId: Int) {
        synchronized(lock) {
            registerPreferenceListener()

            if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
                detachAudioSessionLocked()
                return
            }

            if (attachedSessionId == audioSessionId && (equalizer != null || bassBoost != null)) {
                applyCurrentStateToEffectsLocked()
                return
            }

            detachAudioSessionLocked()
            attachedSessionId = audioSessionId

            var eqSupported = true
            var bbSupported = true
            var minLevelMb = _state.value.minLevelMb
            var maxLevelMb = _state.value.maxLevelMb
            var bandCount = _state.value.bandLevelsMb.size.coerceAtLeast(1)
            var centerFreqsHz = _state.value.bandCenterFreqsHz

            equalizer = try {
                Equalizer(0, audioSessionId).also { eq ->
                    val range = eq.bandLevelRange
                    if (range != null && range.size >= 2) {
                        val rangeMin = range[0].toInt()
                        val rangeMax = range[1].toInt()
                        if (rangeMin < rangeMax) {
                            minLevelMb = rangeMin
                            maxLevelMb = rangeMax
                        }
                    }

                    val reportedBands = eq.numberOfBands.toInt()
                    if (reportedBands > 0) {
                        bandCount = reportedBands
                        centerFreqsHz = List(reportedBands) { index ->
                            try {
                                // Android Equalizer.getCenterFreq returns milliHertz.
                                (eq.getCenterFreq(index.toShort()) / 1000).coerceAtLeast(0)
                            } catch (_: RuntimeException) {
                                EqualizerMath.DEFAULT_BAND_CENTER_FREQS_HZ.getOrElse(index) { 0 }
                            }
                        }
                    }
                }
            } catch (_: UnsupportedOperationException) {
                eqSupported = false
                null
            } catch (_: RuntimeException) {
                eqSupported = false
                null
            }

            bassBoost = try {
                BassBoost(0, audioSessionId)
            } catch (_: UnsupportedOperationException) {
                bbSupported = false
                null
            } catch (_: RuntimeException) {
                bbSupported = false
                null
            }

            val persisted = loadPersistedState(
                bandCount = bandCount,
                minLevelMb = minLevelMb,
                maxLevelMb = maxLevelMb
            )

            _state.value = persisted.copy(
                bandCenterFreqsHz = centerFreqsHz,
                minLevelMb = minLevelMb,
                maxLevelMb = maxLevelMb,
                isEqualizerSupported = eqSupported,
                isBassBoostSupported = bbSupported,
                isAttachedToSession = equalizer != null || bassBoost != null
            )

            applyCurrentStateToEffectsLocked()
        }
    }

    fun detachAudioSession() {
        synchronized(lock) {
            detachAudioSessionLocked()
        }
    }

    fun release() {
        synchronized(lock) {
            unregisterPreferenceListener()
            detachAudioSessionLocked()
        }
    }

    fun setEnabled(enabled: Boolean) {
        synchronized(lock) {
            val updated = _state.value.copy(enabled = enabled)
            _state.value = updated
            persistState(updated)
            applyCurrentStateToEffectsLocked()
        }
    }

    fun applyPreset(preset: EqualizerPreset) {
        synchronized(lock) {
            val current = _state.value
            val levels = if (preset == EqualizerPreset.Custom) {
                EqualizerMath.clampBandLevels(
                    levelsMb = current.bandLevelsMb,
                    bandCount = current.bandLevelsMb.size,
                    minLevelMb = current.minLevelMb,
                    maxLevelMb = current.maxLevelMb
                )
            } else {
                EqualizerMath.presetBandLevels(
                    preset = preset,
                    bandCount = current.bandLevelsMb.size,
                    minLevelMb = current.minLevelMb,
                    maxLevelMb = current.maxLevelMb
                )
            }
            val updated = current.copy(
                preset = preset,
                bandLevelsMb = levels
            )
            _state.value = updated
            persistState(updated)
            applyCurrentStateToEffectsLocked()
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        synchronized(lock) {
            val current = _state.value
            if (bandIndex !in current.bandLevelsMb.indices) return

            val clamped = EqualizerMath.clampLevelMb(
                levelMb = levelMb,
                minLevelMb = current.minLevelMb,
                maxLevelMb = current.maxLevelMb
            )
            val updatedLevels = current.bandLevelsMb.toMutableList().apply {
                this[bandIndex] = clamped
            }
            val detectedPreset = EqualizerMath.detectPreset(
                levelsMb = updatedLevels,
                bandCount = updatedLevels.size,
                minLevelMb = current.minLevelMb,
                maxLevelMb = current.maxLevelMb
            )
            val updated = current.copy(
                preset = detectedPreset,
                bandLevelsMb = updatedLevels
            )
            _state.value = updated
            persistState(updated)
            applyBandLevelToEffectLocked(bandIndex, clamped)
        }
    }

    fun setBassBoostStrength(strength: Int) {
        synchronized(lock) {
            val current = _state.value
            val clamped = EqualizerMath.clampBassBoostStrength(strength)
            val updated = current.copy(bassBoostStrength = clamped)
            _state.value = updated
            persistState(updated)
            applyBassBoostToEffectLocked(enabled = updated.enabled, strength = clamped)
        }
    }

    fun reset() {
        synchronized(lock) {
            val current = _state.value
            val flatLevels = EqualizerMath.presetBandLevels(
                preset = EqualizerPreset.Flat,
                bandCount = current.bandLevelsMb.size,
                minLevelMb = current.minLevelMb,
                maxLevelMb = current.maxLevelMb
            )
            val updated = current.copy(
                preset = EqualizerPreset.Flat,
                bandLevelsMb = flatLevels,
                bassBoostStrength = EqualizerMath.DEFAULT_BASS_BOOST_STRENGTH
            )
            _state.value = updated
            persistState(updated)
            applyCurrentStateToEffectsLocked()
        }
    }

    fun refreshFromPreferences() {
        synchronized(lock) {
            val current = _state.value
            val reloaded = loadPersistedState(
                bandCount = current.bandLevelsMb.size.coerceAtLeast(1),
                minLevelMb = current.minLevelMb,
                maxLevelMb = current.maxLevelMb
            )
            _state.value = current.copy(
                enabled = reloaded.enabled,
                preset = reloaded.preset,
                bandLevelsMb = reloaded.bandLevelsMb,
                bassBoostStrength = reloaded.bassBoostStrength
            )
            applyCurrentStateToEffectsLocked()
        }
    }

    private fun registerPreferenceListener() {
        if (!isListenerRegistered) {
            sharedPreferences.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
            isListenerRegistered = true
        }
    }

    private fun unregisterPreferenceListener() {
        if (isListenerRegistered) {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(preferenceChangeListener)
            isListenerRegistered = false
        }
    }

    private fun detachAudioSessionLocked() {
        equalizer?.let { eq ->
            try {
                eq.enabled = false
            } catch (_: RuntimeException) {
            }
            try {
                eq.release()
            } catch (_: RuntimeException) {
            }
        }
        equalizer = null

        bassBoost?.let { bb ->
            try {
                bb.enabled = false
            } catch (_: RuntimeException) {
            }
            try {
                bb.release()
            } catch (_: RuntimeException) {
            }
        }
        bassBoost = null

        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
        _state.value = _state.value.copy(isAttachedToSession = false)
    }

    private fun applyCurrentStateToEffectsLocked() {
        val current = _state.value

        equalizer?.let { eq ->
            try {
                val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
                for (index in 0 until minOf(bandCount, current.bandLevelsMb.size)) {
                    val safeLevel = EqualizerMath.clampLevelMb(
                        levelMb = current.bandLevelsMb[index],
                        minLevelMb = current.minLevelMb,
                        maxLevelMb = current.maxLevelMb
                    ).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    eq.setBandLevel(index.toShort(), safeLevel.toShort())
                }
                eq.enabled = current.enabled
            } catch (_: UnsupportedOperationException) {
                _state.value = _state.value.copy(isEqualizerSupported = false)
            } catch (_: RuntimeException) {
            }
        }

        applyBassBoostToEffectLocked(
            enabled = current.enabled,
            strength = current.bassBoostStrength
        )
    }

    private fun applyBandLevelToEffectLocked(bandIndex: Int, levelMb: Int) {
        val eq = equalizer ?: return
        val current = _state.value
        try {
            if (bandIndex in 0 until eq.numberOfBands.toInt()) {
                val safeLevel = EqualizerMath.clampLevelMb(
                    levelMb = levelMb,
                    minLevelMb = current.minLevelMb,
                    maxLevelMb = current.maxLevelMb
                ).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                eq.setBandLevel(bandIndex.toShort(), safeLevel.toShort())
                eq.enabled = current.enabled
            }
        } catch (_: UnsupportedOperationException) {
            _state.value = _state.value.copy(isEqualizerSupported = false)
        } catch (_: RuntimeException) {
        }
    }

    private fun applyBassBoostToEffectLocked(enabled: Boolean, strength: Int) {
        val bb = bassBoost ?: return
        val clampedStrength = EqualizerMath.clampBassBoostStrength(strength)
        try {
            if (bb.strengthSupported) {
                bb.setStrength(clampedStrength.toShort())
            }
            bb.enabled = enabled && clampedStrength > 0
        } catch (_: UnsupportedOperationException) {
            _state.value = _state.value.copy(isBassBoostSupported = false)
        } catch (_: RuntimeException) {
        }
    }

    private fun loadPersistedState(
        bandCount: Int = EqualizerMath.DEFAULT_BAND_COUNT,
        minLevelMb: Int = EqualizerMath.DEFAULT_MIN_LEVEL_MB,
        maxLevelMb: Int = EqualizerMath.DEFAULT_MAX_LEVEL_MB
    ): InAppEqualizerState {
        val enabled = sharedPreferences.getBoolean(KEY_ENABLED, false)
        val preset = EqualizerPreset.fromName(sharedPreferences.getString(KEY_PRESET, null))
        val serializedBands = sharedPreferences.getString(KEY_BAND_LEVELS, null)
        val bandLevels = if (serializedBands.isNullOrBlank()) {
            EqualizerMath.presetBandLevels(preset, bandCount, minLevelMb, maxLevelMb)
        } else {
            EqualizerMath.deserializeBands(serializedBands, bandCount, minLevelMb, maxLevelMb)
        }
        val resolvedPreset = if (preset == EqualizerPreset.Custom) {
            EqualizerMath.detectPreset(bandLevels, bandCount, minLevelMb, maxLevelMb)
        } else {
            preset
        }
        val bassBoostStrength = EqualizerMath.clampBassBoostStrength(
            sharedPreferences.getInt(KEY_BASS_BOOST, EqualizerMath.DEFAULT_BASS_BOOST_STRENGTH)
        )

        return InAppEqualizerState(
            enabled = enabled,
            preset = resolvedPreset,
            bandLevelsMb = bandLevels,
            minLevelMb = minLevelMb,
            maxLevelMb = maxLevelMb,
            bassBoostStrength = bassBoostStrength
        )
    }

    private fun persistState(state: InAppEqualizerState) {
        sharedPreferences.edit {
            putBoolean(KEY_ENABLED, state.enabled)
            putString(KEY_PRESET, state.preset.name)
            putString(KEY_BAND_LEVELS, EqualizerMath.serializeBands(state.bandLevelsMb))
            putInt(KEY_BASS_BOOST, EqualizerMath.clampBassBoostStrength(state.bassBoostStrength))
        }
    }

    companion object {
        const val PREF_PREFIX = "in_app_eq_"
        const val KEY_ENABLED = "${PREF_PREFIX}enabled"
        const val KEY_PRESET = "${PREF_PREFIX}preset"
        const val KEY_BAND_LEVELS = "${PREF_PREFIX}band_levels"
        const val KEY_BASS_BOOST = "${PREF_PREFIX}bass_boost"
    }
}
