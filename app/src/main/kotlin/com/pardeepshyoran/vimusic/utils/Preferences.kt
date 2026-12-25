package com.pardeepshyoran.vimusic.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit

const val colorPaletteNameKey = "colorPaletteName"
const val colorPaletteModeKey = "colorPaletteMode"
const val surfaceStyleKey = "surfaceStyle"
const val thumbnailRoundnessKey = "thumbnailRoundness"
const val coilDiskCacheMaxSizeKey = "coilDiskCacheMaxSize"
const val exoPlayerDiskCacheMaxSizeKey = "exoPlayerDiskCacheMaxSize"
const val isInvincibilityEnabledKey = "isInvincibilityEnabled"
const val useSystemFontKey = "useSystemFont"
const val applyFontPaddingKey = "applyFontPadding"
const val songSortOrderKey = "songSortOrder"
const val songSortByKey = "songSortBy"
const val playlistSortOrderKey = "playlistSortOrder"
const val playlistSortByKey = "playlistSortBy"
const val albumSortOrderKey = "albumSortOrder"
const val albumSortByKey = "albumSortBy"
const val artistSortOrderKey = "artistSortOrder"
const val artistSortByKey = "artistSortBy"
const val trackLoopEnabledKey = "trackLoopEnabled"
const val queueLoopEnabledKey = "queueLoopEnabled"
const val skipSilenceKey = "skipSilence"
const val volumeNormalizationKey = "volumeNormalization"
const val resumePlaybackWhenDeviceConnectedKey = "resumePlaybackWhenDeviceConnected"
const val persistentQueueKey = "persistentQueue"
const val isShowingSynchronizedLyricsKey = "isShowingSynchronizedLyrics"
const val isShowingThumbnailInLockscreenKey = "isShowingThumbnailInLockscreen"
const val homeScreenTabIndexKey = "homeScreenTabIndex"
const val searchResultScreenTabIndexKey = "searchResultScreenTabIndex"
const val artistScreenTabIndexKey = "artistScreenTabIndex"
const val pauseSearchHistoryKey = "pauseSearchHistory"
const val playerLayoutKey = "playerLayout"
const val seekBarStyleKey = "seekBarStyle"
const val wavySeekBarQualityKey = "wavySeekBarQuality"
const val showLikeKey = "showLike"
const val showRemainingKey = "showRemaining"
const val isShowingPrevButtonCollapsedKey = "isShowingPrevButtonCollapsed"
const val horizontalSwipeToCloseKey = "horizontalSwipeToClose"
const val horizontalSwipeToRemoveItemKey = "horizontalSwipeToRemoveItem"
const val lyricsFontSizeKey = "lyricsFontSize"
const val playbackSpeedKey = "playbackSpeed"
const val playbackPitchKey = "playbackPitch"
const val linkSpeedAndPitchKey = "linkSpeedAndPitch"
const val volumeBoostKey = "volumeBoost"
const val autoQueueRadioKey = "autoQueueRadio"
const val autoPipOnLeaveKey = "autoPipOnLeave"
const val pipShowLyricsKey = "pipShowLyrics"
const val fullScreenLockscreenPlayerKey = "fullScreenLockscreenPlayer"
const val poTokenEnabledKey = "poTokenEnabled"
const val http3EnabledKey = "http3Enabled"
const val notificationPermissionRequestedKey = "notificationPermissionRequested"
const val wifiAudioQualityKey = "wifiAudioQuality"
const val mobileAudioQualityKey = "mobileAudioQuality"
const val downloadAudioQualityKey = "downloadAudioQuality"
const val preferredAudioCodecKey = "preferredAudioCodec"
const val downloadOnMobileDataKey = "downloadOnMobileData"
const val exportDownloadsToDeviceKey = "exportDownloadsToDevice"
const val lyricsProviderOrderKey = "lyricsProviderOrder"
const val trendingRegionKey = "trendingRegion"

inline fun <reified T : Enum<T>> SharedPreferences.getEnum(
    key: String,
    defaultValue: T
): T =
    getString(key, null)?.let {
        try {
            enumValueOf<T>(it)
        } catch (e: IllegalArgumentException) {
            null
        }
    } ?: defaultValue

inline fun <reified T : Enum<T>> SharedPreferences.Editor.putEnum(
    key: String,
    value: T
): SharedPreferences.Editor =
    putString(key, value.name)

val Context.preferences: SharedPreferences
    get() = getSharedPreferences("preferences", Context.MODE_PRIVATE)

@Composable
fun rememberPreference(key: String, defaultValue: Boolean): MutableState<Boolean> {
    val context = LocalContext.current
    val state = remember(context, key) {
        mutableStatePreferenceOf(context.preferences.getBoolean(key, defaultValue)) {
            context.preferences.edit { putBoolean(key, it) }
        }
    }

    DisposableEffect(context, key) {
        val preferences = context.preferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key || changedKey == null) {
                val updated = prefs.getBoolean(key, defaultValue)
                if (state.value != updated) state.value = updated
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val current = preferences.getBoolean(key, defaultValue)
        if (state.value != current) state.value = current
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: Int): MutableState<Int> {
    val context = LocalContext.current
    val state = remember(context, key) {
        mutableStatePreferenceOf(context.preferences.getInt(key, defaultValue)) {
            context.preferences.edit { putInt(key, it) }
        }
    }

    DisposableEffect(context, key) {
        val preferences = context.preferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key || changedKey == null) {
                val updated = prefs.getInt(key, defaultValue)
                if (state.value != updated) state.value = updated
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val current = preferences.getInt(key, defaultValue)
        if (state.value != current) state.value = current
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: Float): MutableState<Float> {
    val context = LocalContext.current
    val state = remember(context, key) {
        mutableStatePreferenceOf(context.preferences.getFloat(key, defaultValue)) {
            context.preferences.edit { putFloat(key, it) }
        }
    }

    DisposableEffect(context, key) {
        val preferences = context.preferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key || changedKey == null) {
                val updated = prefs.getFloat(key, defaultValue)
                if (state.value != updated) state.value = updated
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val current = preferences.getFloat(key, defaultValue)
        if (state.value != current) state.value = current
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
fun rememberPreference(key: String, defaultValue: String): MutableState<String> {
    val context = LocalContext.current
    val state = remember(context, key) {
        mutableStatePreferenceOf(context.preferences.getString(key, null) ?: defaultValue) {
            context.preferences.edit { putString(key, it) }
        }
    }

    DisposableEffect(context, key) {
        val preferences = context.preferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key || changedKey == null) {
                val updated = prefs.getString(key, null) ?: defaultValue
                if (state.value != updated) state.value = updated
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val current = preferences.getString(key, null) ?: defaultValue
        if (state.value != current) state.value = current
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

@Composable
inline fun <reified T : Enum<T>> rememberPreference(key: String, defaultValue: T): MutableState<T> {
    val context = LocalContext.current
    val state = remember(context, key) {
        mutableStatePreferenceOf(context.preferences.getEnum(key, defaultValue)) {
            context.preferences.edit { putEnum(key, it) }
        }
    }

    DisposableEffect(context, key) {
        val preferences = context.preferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (changedKey == key || changedKey == null) {
                val updated = prefs.getEnum(key, defaultValue)
                if (state.value != updated) state.value = updated
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val current = preferences.getEnum(key, defaultValue)
        if (state.value != current) state.value = current
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return state
}

inline fun <T> mutableStatePreferenceOf(
    value: T,
    crossinline onStructuralInequality: (newValue: T) -> Unit
) =
    mutableStateOf(
        value = value,
        policy = object : SnapshotMutationPolicy<T> {
            override fun equivalent(a: T, b: T): Boolean {
                val areEquals = a == b
                if (!areEquals) onStructuralInequality(b)
                return areEquals
            }
        })
