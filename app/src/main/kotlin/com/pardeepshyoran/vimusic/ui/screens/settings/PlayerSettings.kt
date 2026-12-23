package com.pardeepshyoran.vimusic.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.enums.LyricsProviderOrder
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.screens.player.EqualizerDialog
import com.pardeepshyoran.vimusic.ui.screens.player.PlaybackSettingsDialog
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.DEFAULT_AUTO_PIP_ON_LEAVE
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.MIN_VOLUME_BOOST_MB
import com.pardeepshyoran.vimusic.utils.autoPipOnLeaveKey
import com.pardeepshyoran.vimusic.utils.downloadAudioQualityKey
import com.pardeepshyoran.vimusic.utils.formatPlaybackBadgeText
import com.pardeepshyoran.vimusic.utils.http3EnabledKey
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid6
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid8
import com.pardeepshyoran.vimusic.utils.isPlaybackModified
import com.pardeepshyoran.vimusic.utils.lyricsProviderOrderKey
import com.pardeepshyoran.vimusic.utils.mobileAudioQualityKey
import com.pardeepshyoran.vimusic.utils.persistentQueueKey
import com.pardeepshyoran.vimusic.utils.pipShowLyricsKey
import com.pardeepshyoran.vimusic.utils.playbackPitchKey
import com.pardeepshyoran.vimusic.utils.playbackSpeedKey
import com.pardeepshyoran.vimusic.utils.poTokenEnabledKey
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.resumePlaybackWhenDeviceConnectedKey
import com.pardeepshyoran.vimusic.utils.skipSilenceKey
import com.pardeepshyoran.vimusic.utils.toast
import com.pardeepshyoran.vimusic.utils.volumeBoostKey
import com.pardeepshyoran.vimusic.utils.volumeNormalizationKey
import com.pardeepshyoran.vimusic.utils.wifiAudioQualityKey

@OptIn(UnstableApi::class)
@ExperimentalAnimationApi
@Composable
fun PlayerSettings() {
    val context = LocalContext.current
    val (colorPalette) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current

    var persistentQueue by rememberPreference(persistentQueueKey, false)
    var resumePlaybackWhenDeviceConnected by rememberPreference(
        resumePlaybackWhenDeviceConnectedKey,
        false
    )
    var autoPipOnLeave by rememberPreference(autoPipOnLeaveKey, DEFAULT_AUTO_PIP_ON_LEAVE)
    var pipShowLyrics by rememberPreference(pipShowLyricsKey, true)
    var skipSilence by rememberPreference(skipSilenceKey, false)
    var volumeNormalization by rememberPreference(volumeNormalizationKey, false)
    var poTokenEnabled by rememberPreference(poTokenEnabledKey, true)
    var http3Enabled by rememberPreference(http3EnabledKey, true)
    var wifiAudioQuality by rememberPreference(wifiAudioQualityKey, AudioQuality.High)
    var mobileAudioQuality by rememberPreference(mobileAudioQualityKey, AudioQuality.Medium)
    var downloadAudioQuality by rememberPreference(downloadAudioQualityKey, AudioQuality.High)
    var preferredAudioCodec by rememberPreference(preferredAudioCodecKey, AudioCodec.Auto)
    var lyricsProviderOrder by rememberPreference(lyricsProviderOrderKey, LyricsProviderOrder.LrcLibFirst)
    val playbackSpeed by rememberPreference(playbackSpeedKey, DEFAULT_PLAYBACK_SPEED)
    val playbackPitch by rememberPreference(playbackPitchKey, DEFAULT_PLAYBACK_PITCH)
    val volumeBoost by rememberPreference(volumeBoostKey, MIN_VOLUME_BOOST_MB)

    var isShowingPlaybackSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var isShowingEqualizerDialog by rememberSaveable { mutableStateOf(false) }

    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    if (isShowingPlaybackSettingsDialog) {
        PlaybackSettingsDialog(
            onDismiss = { isShowingPlaybackSettingsDialog = false }
        )
    }

    if (isShowingEqualizerDialog) {
        EqualizerDialog(
            onDismiss = { isShowingEqualizerDialog = false },
            equalizerManager = binder?.equalizerManager,
            onOpenSystemEqualizer = {
                val sessionId = binder?.player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
                if (sessionId <= 0) {
                    context.toast("Start playback before opening the system equalizer")
                    return@EqualizerDialog
                }
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
                try {
                    activityResultLauncher.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to equalize audio")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .background(colorPalette.background0)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    .asPaddingValues()
            )
    ) {
        Header(title = "Player & Audio")

        SettingsEntryGroupText(title = "PLAYER")

        SwitchSettingEntry(
            title = "Persistent queue",
            text = "Save and restore playing songs",
            isChecked = persistentQueue,
            onCheckedChange = {
                persistentQueue = it
            }
        )

        if (isAtLeastAndroid6) {
            SwitchSettingEntry(
                title = "Resume playback",
                text = "When a wired or bluetooth device is connected",
                isChecked = resumePlaybackWhenDeviceConnected,
                onCheckedChange = {
                    resumePlaybackWhenDeviceConnected = it
                }
            )
        }

        if (isAtLeastAndroid8 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            SwitchSettingEntry(
                title = "Auto-PiP on leave",
                text = "Enter Picture-in-Picture when leaving the app while playing (never on lockscreen)",
                isChecked = autoPipOnLeave,
                onCheckedChange = {
                    autoPipOnLeave = it
                }
            )

            SwitchSettingEntry(
                title = "Show lyrics in PiP",
                text = "Display synchronized lyric line in Picture-in-Picture",
                isChecked = pipShowLyrics,
                onCheckedChange = {
                    pipShowLyrics = it
                }
            )
        }

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "AUDIO")

        SwitchSettingEntry(
            title = "Skip silence",
            text = "Skip silent parts during playback",
            isChecked = skipSilence,
            onCheckedChange = {
                skipSilence = it
            }
        )

        SwitchSettingEntry(
            title = "Loudness normalization",
            text = "Adjust the volume to a fixed level",
            isChecked = volumeNormalization,
            onCheckedChange = {
                volumeNormalization = it
            }
        )

        val playbackSummary = if (isPlaybackModified(playbackSpeed, playbackPitch, volumeBoost)) {
            formatPlaybackBadgeText(playbackSpeed, playbackPitch, volumeBoost)
        } else {
            "Default (1.0x)"
        }

        SettingsEntry(
            title = "Playback speed, pitch & boost",
            text = playbackSummary,
            onClick = { isShowingPlaybackSettingsDialog = true }
        )

        SettingsEntry(
            title = "Equalizer",
            text = "In-app 5-band equalizer, bass boost & presets",
            onClick = { isShowingEqualizerDialog = true }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "STREAMING & TRANSPORT")

        SwitchSettingEntry(
            title = "BotGuard PO Token",
            text = "Mint YouTube integrity tokens to reduce playback restrictions",
            isChecked = poTokenEnabled,
            onCheckedChange = {
                poTokenEnabled = it
            }
        )

        if (BuildConfig.HTTP3_ENABLED && isAtLeastAndroid8) {
            SwitchSettingEntry(
                title = "HTTP/3 transport",
                text = "Use QUIC/HTTP/3 for faster and more resilient audio streaming",
                isChecked = http3Enabled,
                onCheckedChange = {
                    http3Enabled = it
                }
            )
        }

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "AUDIO QUALITY")

        EnumValueSelectorSettingsEntry(
            title = "Wi-Fi streaming quality",
            selectedValue = wifiAudioQuality,
            onValueSelected = { wifiAudioQuality = it },
            valueText = { it.displayName }
        )

        EnumValueSelectorSettingsEntry(
            title = "Mobile data streaming quality",
            selectedValue = mobileAudioQuality,
            onValueSelected = { mobileAudioQuality = it },
            valueText = { it.displayName }
        )

        EnumValueSelectorSettingsEntry(
            title = "Download quality",
            selectedValue = downloadAudioQuality,
            onValueSelected = { downloadAudioQuality = it },
            valueText = { it.displayName }
        )

        EnumValueSelectorSettingsEntry(
            title = "Preferred codec",
            selectedValue = preferredAudioCodec,
            onValueSelected = { preferredAudioCodec = it },
            valueText = { it.displayName }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "LYRICS")

        EnumValueSelectorSettingsEntry(
            title = "Synced lyrics provider order",
            selectedValue = lyricsProviderOrder,
            onValueSelected = { lyricsProviderOrder = it },
            valueText = { it.displayName }
        )
    }
}
