package com.pardeepshyoran.vimusic.ui.screens.settings

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pardeepshyoran.vimusic.utils.toast
import com.pardeepshyoran.vimusic.LocalPlayerAwareWindowInsets
import com.pardeepshyoran.vimusic.enums.ColorPaletteMode
import com.pardeepshyoran.vimusic.enums.ColorPaletteName
import com.pardeepshyoran.vimusic.enums.PlayerLayout
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.enums.ThumbnailRoundness
import com.pardeepshyoran.vimusic.enums.WavySeekBarQuality
import com.pardeepshyoran.vimusic.service.PlayerService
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
    val context = LocalContext.current
    val notificationManager = remember(context) { context.getSystemService<NotificationManager>() }
    var canDrawOverlays by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context)
        )
    }
    var canUseFullScreenIntent by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                notificationManager?.canUseFullScreenIntent() == true
        )
    }
    var notificationsEnabled by remember {
        mutableStateOf(notificationManager?.areNotificationsEnabled() != false)
    }
    var isLockscreenChannelHigh by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                (notificationManager
                    ?.getNotificationChannel(PlayerService.LockscreenPlayerNotificationChannelId)
                    ?.let { it.importance >= NotificationManager.IMPORTANCE_HIGH }
                    ?: true)
        )
    }
    val refreshLockscreenPermissions: () -> Unit = {
        canDrawOverlays =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context)
        canUseFullScreenIntent =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                notificationManager?.canUseFullScreenIntent() == true
        notificationsEnabled = notificationManager?.areNotificationsEnabled() != false
        isLockscreenChannelHigh =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                (notificationManager
                    ?.getNotificationChannel(PlayerService.LockscreenPlayerNotificationChannelId)
                    ?.let { it.importance >= NotificationManager.IMPORTANCE_HIGH }
                    ?: true)
    }
    val permissionSettingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refreshLockscreenPermissions()
        }
    DisposableEffect(context) {
        val lifecycleOwner = context.findLifecycleOwner()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshLockscreenPermissions()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        refreshLockscreenPermissions()
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }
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

        AnimatedVisibility(
            visible = fullScreenLockscreenPlayer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            Column {
                val hasOverlay = canDrawOverlays
                val hasFsi = canUseFullScreenIntent
                val requiresFsiPrompt =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasFsi

                if (!hasOverlay) {
                    SettingsEntry(
                        title = "Allow display over other apps",
                        text = "Recommended for instant launch when locking the screen",
                        onClick = {
                            val packageUri = Uri.parse("package:${context.packageName}")
                            try {
                                permissionSettingsLauncher.launch(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
                                )
                            } catch (_: ActivityNotFoundException) {
                                try {
                                    permissionSettingsLauncher.launch(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                                    )
                                } catch (_: ActivityNotFoundException) {
                                    context.toast("Couldn't open overlay permission settings")
                                }
                            }
                        }
                    )
                }

                if (requiresFsiPrompt) {
                    SettingsEntry(
                        title = "Allow full-screen notifications",
                        text = "Fallback permission to display the player over the lockscreen",
                        onClick = {
                            try {
                                permissionSettingsLauncher.launch(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            } catch (_: ActivityNotFoundException) {
                                try {
                                    permissionSettingsLauncher.launch(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                    )
                                } catch (_: ActivityNotFoundException) {
                                    context.toast("Couldn't open full-screen notification settings")
                                }
                            }
                        }
                    )
                }

                if (!notificationsEnabled) {
                    SettingsEntry(
                        title = "Allow notifications",
                        text = "Required for the full-screen lockscreen notification fallback",
                        onClick = {
                            try {
                                permissionSettingsLauncher.launch(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                )
                            } catch (_: ActivityNotFoundException) {
                                context.toast("Couldn't open notification settings")
                            }
                        }
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    notificationsEnabled &&
                    !isLockscreenChannelHigh
                ) {
                    SettingsEntry(
                        title = "Set Lockscreen player channel to High",
                        text = "Required so Android can show the player over the lockscreen",
                        onClick = {
                            try {
                                permissionSettingsLauncher.launch(
                                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        putExtra(
                                            Settings.EXTRA_CHANNEL_ID,
                                            PlayerService.LockscreenPlayerNotificationChannelId
                                        )
                                    }
                                )
                            } catch (_: ActivityNotFoundException) {
                                try {
                                    permissionSettingsLauncher.launch(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                    )
                                } catch (_: ActivityNotFoundException) {
                                    context.toast("Couldn't open notification channel settings")
                                }
                            }
                        }
                    )
                }

                val fsiFallbackReady = hasFsi && notificationsEnabled && isLockscreenChannelHigh
                val missingFsiParts = buildList {
                    if (!notificationsEnabled) add("notifications")
                    if (notificationsEnabled && !isLockscreenChannelHigh) add("High channel importance")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !hasFsi) {
                        add("full-screen notifications")
                    }
                }
                val statusText = when {
                    hasOverlay && fsiFallbackReady ->
                        "Ready (display over other apps & full-screen notifications enabled)"
                    hasOverlay && missingFsiParts.isNotEmpty() ->
                        "Ready (display over other apps enabled; fallback missing ${missingFsiParts.joinToString(", ")})"
                    fsiFallbackReady ->
                        "Ready (full-screen notification fallback enabled)"
                    hasOverlay ->
                        "Ready (display over other apps enabled)"
                    missingFsiParts.isNotEmpty() ->
                        "Grant display over other apps, or enable ${missingFsiParts.joinToString(", ")} so the lockscreen player can appear when the screen locks"
                    else ->
                        "Grant either permission above so the lockscreen player can appear when the screen locks"
                }
                SettingsDescription(text = statusText)
            }
        }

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

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
