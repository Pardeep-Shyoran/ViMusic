package com.pardeepshyoran.vimusic.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.enums.ColorPaletteMode
import com.pardeepshyoran.vimusic.enums.ColorPaletteName
import com.pardeepshyoran.vimusic.enums.PlayerLayout
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.enums.ThumbnailRoundness
import com.pardeepshyoran.vimusic.enums.WavySeekBarQuality
import com.pardeepshyoran.vimusic.ui.components.themed.Header
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.SurfaceStyle
import com.pardeepshyoran.vimusic.utils.applyFontPaddingKey
import com.pardeepshyoran.vimusic.utils.colorPaletteModeKey
import com.pardeepshyoran.vimusic.utils.colorPaletteNameKey
import com.pardeepshyoran.vimusic.utils.fullScreenLockscreenPlayerKey
import com.pardeepshyoran.vimusic.utils.horizontalSwipeToCloseKey
import com.pardeepshyoran.vimusic.utils.horizontalSwipeToRemoveItemKey
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid13
import com.pardeepshyoran.vimusic.utils.isShowingPrevButtonCollapsedKey
import com.pardeepshyoran.vimusic.utils.isShowingThumbnailInLockscreenKey
import com.pardeepshyoran.vimusic.utils.playerLayoutKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.seekBarStyleKey
import com.pardeepshyoran.vimusic.utils.showLikeKey
import com.pardeepshyoran.vimusic.utils.surfaceStyleKey
import com.pardeepshyoran.vimusic.utils.thumbnailRoundnessKey
import com.pardeepshyoran.vimusic.utils.useSystemFontKey
import com.pardeepshyoran.vimusic.utils.wavySeekBarQualityKey

@ExperimentalAnimationApi
@Composable
fun AppearanceSettings() {
    val (colorPalette) = LocalAppearance.current

    var colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    var colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.System)
    val (surfaceStyle, onSurfaceStyleChanged) = rememberPreference(
        surfaceStyleKey,
        SurfaceStyle.Glass
    )
    var thumbnailRoundness by rememberPreference(
        thumbnailRoundnessKey,
        ThumbnailRoundness.Light
    )
    var useSystemFont by rememberPreference(useSystemFontKey, false)
    var applyFontPadding by rememberPreference(applyFontPaddingKey, false)
    var isShowingThumbnailInLockscreen by rememberPreference(
        isShowingThumbnailInLockscreenKey,
        false
    )
    var fullScreenLockscreenPlayer by rememberPreference(
        fullScreenLockscreenPlayerKey,
        true
    )
    var isShowingPrevButtonCollapsed by rememberPreference(isShowingPrevButtonCollapsedKey, false)
    var horizontalSwipeToClose by rememberPreference(horizontalSwipeToCloseKey, false)
    var playerLayout by rememberPreference(playerLayoutKey, PlayerLayout.New)
    var showLike by rememberPreference(showLikeKey, false)
    var seekBarStyle by rememberPreference(seekBarStyleKey, SeekBarStyle.Wavy)
    var wavySeekBarQuality by rememberPreference(wavySeekBarQualityKey, WavySeekBarQuality.Great)
    var horizontalSwipeToRemoveItem by rememberPreference(horizontalSwipeToRemoveItemKey, false)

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
        Header(title = "Appearance")

        SettingsEntryGroupText(title = "COLORS")

        EnumValueSelectorSettingsEntry(
            title = "Theme",
            selectedValue = colorPaletteName,
            onValueSelected = { colorPaletteName = it }
        )

        EnumValueSelectorSettingsEntry(
            title = "Theme mode",
            selectedValue = colorPaletteMode,
            isEnabled = colorPaletteName != ColorPaletteName.PureBlack,
            onValueSelected = { colorPaletteMode = it }
        )

        EnumValueSelectorSettingsEntry(
            title = "Surface style",
            selectedValue = surfaceStyle,
            onValueSelected = onSurfaceStyleChanged,
            valueText = { it.displayName }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "SHAPES")

        EnumValueSelectorSettingsEntry(
            title = "Thumbnail roundness",
            selectedValue = thumbnailRoundness,
            onValueSelected = { thumbnailRoundness = it },
            trailingContent = {
                Spacer(
                    modifier = Modifier
                        .border(width = 1.dp, color = colorPalette.accent,  shape = thumbnailRoundness.shape())
                        .background(color = colorPalette.background1, shape = thumbnailRoundness.shape())
                        .size(36.dp)
                )
            }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "TEXT")

        SwitchSettingEntry(
            title = "Use system font",
            text = "Use the font applied by the system",
            isChecked = useSystemFont,
            onCheckedChange = { useSystemFont = it }
        )

        SwitchSettingEntry(
            title = "Apply font padding",
            text = "Add spacing around texts",
            isChecked = applyFontPadding,
            onCheckedChange = { applyFontPadding = it }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "LOCKSCREEN")

        if (!isAtLeastAndroid13) {
            SwitchSettingEntry(
                title = "Show song cover",
                text = "Use the playing song cover as the lockscreen wallpaper",
                isChecked = isShowingThumbnailInLockscreen,
                onCheckedChange = { isShowingThumbnailInLockscreen = it }
            )
        }

        SwitchSettingEntry(
            title = "Full-screen lockscreen player",
            text = "Show a full-screen player with animated seekbar on the lockscreen while playing",
            isChecked = fullScreenLockscreenPlayer,
            onCheckedChange = { fullScreenLockscreenPlayer = it }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "PLAYER")

        SwitchSettingEntry(
            title = "Previous button while collapsed",
            text = "Show the previous track button in the collapsed mini-player",
            isChecked = isShowingPrevButtonCollapsed,
            onCheckedChange = { isShowingPrevButtonCollapsed = it }
        )

        SwitchSettingEntry(
            title = "Swipe horizontally to close",
            text = "Swipe the collapsed mini-player horizontally to dismiss playback",
            isChecked = horizontalSwipeToClose,
            onCheckedChange = { horizontalSwipeToClose = it }
        )

        EnumValueSelectorSettingsEntry(
            title = "Player layout",
            selectedValue = playerLayout,
            onValueSelected = { playerLayout = it },
            valueText = { it.displayName }
        )

        AnimatedVisibility(visible = playerLayout == PlayerLayout.New) {
            SwitchSettingEntry(
                title = "Show like button",
                text = "Show the favorite button alongside the seekbar in the modern player",
                isChecked = showLike,
                onCheckedChange = { showLike = it }
            )
        }

        EnumValueSelectorSettingsEntry(
            title = "Seekbar style",
            selectedValue = seekBarStyle,
            onValueSelected = { seekBarStyle = it },
            valueText = { it.displayName }
        )

        AnimatedVisibility(visible = seekBarStyle == SeekBarStyle.Wavy) {
            EnumValueSelectorSettingsEntry(
                title = "Wavy seekbar quality",
                selectedValue = wavySeekBarQuality,
                onValueSelected = { wavySeekBarQuality = it },
                valueText = { it.displayName }
            )
        }

        SwitchSettingEntry(
            title = "Swipe to remove item",
            text = "Swipe queue items left to remove them from the queue",
            isChecked = horizontalSwipeToRemoveItem,
            onCheckedChange = { horizontalSwipeToRemoveItem = it }
        )
    }
}
