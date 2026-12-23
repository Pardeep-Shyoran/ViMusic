package com.pardeepshyoran.vimusic.ui.components.themed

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.downloadAudioQualityKey
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold

private val DownloadQualityOptions = listOf(
    AudioQuality.High to "Best available bitrate",
    AudioQuality.Medium to "Balanced (~128 kbps)",
    AudioQuality.Low to "Data saver (~64 kbps)",
)

@Composable
fun DownloadQualityDialog(
    title: String = "Download quality",
    subtitle: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (quality: AudioQuality, codec: AudioCodec) -> Unit,
) {
    val (_, typography) = LocalAppearance.current

    var defaultQuality by rememberPreference(downloadAudioQualityKey, AudioQuality.High)
    var defaultCodec by rememberPreference(preferredAudioCodecKey, AudioCodec.Auto)

    var selectedQuality by remember(defaultQuality) {
        mutableStateOf(
            if (defaultQuality == AudioQuality.Auto) AudioQuality.High else defaultQuality
        )
    }
    var selectedCodec by remember(defaultCodec) { mutableStateOf(defaultCodec) }
    var rememberAsDefault by remember { mutableStateOf(false) }

    DefaultDialog(onDismiss = onDismiss) {
        BasicText(
            text = title,
            style = typography.s.semiBold,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (subtitle != null) 4.dp else 12.dp)
        )

        if (subtitle != null) {
            BasicText(
                text = subtitle,
                style = typography.xxs.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )
        }

        DownloadQualitySelectorBody(
            selectedQuality = selectedQuality,
            onQualitySelected = { selectedQuality = it },
            selectedCodec = selectedCodec,
            onCodecSelected = { selectedCodec = it },
            rememberAsDefault = rememberAsDefault,
            onRememberAsDefaultChanged = { rememberAsDefault = it },
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            DialogTextButton(
                text = "Cancel",
                onClick = onDismiss
            )

            DialogTextButton(
                text = "Download",
                primary = true,
                onClick = {
                    if (rememberAsDefault) {
                        defaultQuality = selectedQuality
                        defaultCodec = selectedCodec
                    }
                    onConfirm(selectedQuality, selectedCodec)
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadQualitySelectorBody(
    selectedQuality: AudioQuality,
    onQualitySelected: (AudioQuality) -> Unit,
    selectedCodec: AudioCodec,
    onCodecSelected: (AudioCodec) -> Unit,
    rememberAsDefault: Boolean,
    onRememberAsDefaultChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val glassMode = isGlassSurface
    val cardShape = RoundedCornerShape(12.dp)

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        BasicText(
            text = "QUALITY",
            style = typography.xxs.semiBold.color(colorPalette.accent)
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DownloadQualityOptions.forEach { (quality, description) ->
                val isSelected = selectedQuality == quality
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassSurface(
                            shape = cardShape,
                            elevation = if (isSelected) GlassElevation.Accent else GlassElevation.Subtle,
                            solidColor = if (isSelected) colorPalette.background2 else colorPalette.background0
                        )
                        .then(
                            if (!glassMode) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = if (isSelected) colorPalette.accent else colorPalette.textDisabled.copy(alpha = 0.25f),
                                    shape = cardShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onQualitySelected(quality) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 5.dp else 1.5.dp,
                                color = when {
                                    glassMode && isSelected -> colorPalette.onAccent
                                    isSelected -> colorPalette.accent
                                    else -> colorPalette.textSecondary
                                },
                                shape = CircleShape
                            )
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(
                            text = quality.displayName,
                            style = if (glassMode && isSelected) {
                                typography.xs.semiBold.color(colorPalette.onAccent)
                            } else {
                                typography.xs.semiBold
                            }
                        )
                        BasicText(
                            text = description,
                            style = if (glassMode && isSelected) {
                                typography.xxs.secondary.color(colorPalette.onAccent.copy(alpha = 0.80f))
                            } else {
                                typography.xxs.secondary
                            }
                        )
                    }
                }
            }
        }

        BasicText(
            text = "CODEC",
            style = typography.xxs.semiBold.color(colorPalette.accent)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AudioCodec.entries.forEach { codec ->
                val isSelected = selectedCodec == codec
                SecondaryTextButton(
                    text = codec.displayName.substringBefore(" "),
                    alternative = !isSelected,
                    glassElevation = if (isSelected) GlassElevation.Accent else GlassElevation.Subtle,
                    onClick = { onCodecSelected(codec) },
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onRememberAsDefaultChanged(!rememberAsDefault) }
                .padding(vertical = 4.dp)
        ) {
            BasicText(
                text = "Save as default",
                style = typography.xs.medium,
                modifier = Modifier.weight(1f)
            )
            Switch(isChecked = rememberAsDefault)
        }
    }
}
