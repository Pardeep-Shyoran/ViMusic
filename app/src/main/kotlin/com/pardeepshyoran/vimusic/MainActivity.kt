package com.pardeepshyoran.vimusic

import android.Manifest
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.valentinilk.shimmer.LocalShimmerTheme
import com.valentinilk.shimmer.defaultShimmerTheme
import com.pardeepshyoran.compose.persist.PersistMap
import com.pardeepshyoran.compose.persist.PersistMapOwner
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.BrowseBody
import com.pardeepshyoran.innertube.requests.playlistPage
import com.pardeepshyoran.innertube.requests.song
import com.pardeepshyoran.vimusic.enums.ColorPaletteMode
import com.pardeepshyoran.vimusic.enums.ColorPaletteName
import com.pardeepshyoran.vimusic.enums.ThumbnailRoundness
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.service.PlayerService
import com.pardeepshyoran.vimusic.ui.components.BottomSheetMenu
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.rememberBottomSheetState
import com.pardeepshyoran.vimusic.ui.screens.albumRoute
import com.pardeepshyoran.vimusic.ui.screens.artistRoute
import com.pardeepshyoran.vimusic.ui.screens.home.HomeScreen
import com.pardeepshyoran.vimusic.ui.screens.player.LocalOnEnterPipMode
import com.pardeepshyoran.vimusic.ui.screens.player.PipPlayer
import com.pardeepshyoran.vimusic.ui.screens.player.Player
import com.pardeepshyoran.vimusic.ui.screens.playlistRoute
import com.pardeepshyoran.vimusic.ui.screens.searchResultRoute
import com.pardeepshyoran.vimusic.ui.styling.Appearance
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.LocalGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.LocalSurfaceStyle
import com.pardeepshyoran.vimusic.ui.styling.LocalThemeRippleConfiguration
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.SurfaceStyle
import com.pardeepshyoran.vimusic.ui.styling.colorPaletteOf
import com.pardeepshyoran.vimusic.ui.styling.dynamicColorPaletteOf
import com.pardeepshyoran.vimusic.ui.styling.glassBackdropSource
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropState
import com.pardeepshyoran.vimusic.ui.styling.rememberThemeRipple
import com.pardeepshyoran.vimusic.ui.styling.themeRippleConfiguration
import com.pardeepshyoran.vimusic.ui.styling.typographyOf
import com.pardeepshyoran.vimusic.utils.ACTION_SCREEN_LOCK_SUPPRESS_PIP
import com.pardeepshyoran.vimusic.utils.DEFAULT_AUTO_PIP_ON_LEAVE
import com.pardeepshyoran.vimusic.utils.PipEligibilityInput
import com.pardeepshyoran.vimusic.utils.PipLockscreenCoordinator
import com.pardeepshyoran.vimusic.utils.applyFontPaddingKey
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.autoPipOnLeaveKey
import com.pardeepshyoran.vimusic.utils.colorPaletteModeKey
import com.pardeepshyoran.vimusic.utils.colorPaletteNameKey
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.getEnum
import com.pardeepshyoran.vimusic.utils.intent
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid6
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid8
import com.pardeepshyoran.vimusic.utils.notificationPermissionRequestedKey
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.shouldAutoEnterPip
import com.pardeepshyoran.vimusic.utils.shouldBePlaying
import com.pardeepshyoran.vimusic.utils.shouldShowPipContent
import com.pardeepshyoran.vimusic.utils.surfaceStyleKey
import com.pardeepshyoran.vimusic.utils.thumbnailRoundnessKey
import com.pardeepshyoran.vimusic.utils.useSystemFontKey
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI

private val ALLOWED_YOUTUBE_HOSTS = setOf(
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
    "music.youtube.com",
    "youtu.be",
    "youtube-nocookie.com",
    "www.youtube-nocookie.com"
)

private val SAFE_YOUTUBE_ID_REGEX = Regex("^[A-Za-z0-9_-]{2,64}$")

internal fun validateYouTubeHttpsUrl(rawUrl: String?): String? {
    val trimmed = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!parsed.scheme.equals("https", ignoreCase = true)) return null
    if (parsed.rawUserInfo != null) return null
    val host = parsed.host?.lowercase() ?: return null
    if (host !in ALLOWED_YOUTUBE_HOSTS) return null
    return parsed.toASCIIString()
}

internal fun validateYouTubePlaylistOrChannelId(id: String?): String? {
    val trimmed = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed.takeIf { SAFE_YOUTUBE_ID_REGEX.matches(it) }
}

internal fun extractSafeDeepLinkUrl(
    url: String,
    intentDataExtractor: (String) -> String? = { raw ->
        runCatching {
            Intent.parseUri(raw, Intent.URI_INTENT_SCHEME).dataString
        }.getOrNull()
    }
): String? {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return null

    validateYouTubeHttpsUrl(trimmed)?.let { return it }

    if (!trimmed.startsWith("intent://", ignoreCase = true)) {
        return null
    }

    val extractedData = intentDataExtractor(trimmed) ?: return null
    return validateYouTubeHttpsUrl(extractedData)
}

internal fun parseSafeDeepLinkIntent(
    url: String,
    intentDataExtractor: (String) -> String? = { raw ->
        runCatching {
            Intent.parseUri(raw, Intent.URI_INTENT_SCHEME).dataString
        }.getOrNull()
    }
): Intent? {
    val safeUrl = extractSafeDeepLinkUrl(url, intentDataExtractor) ?: return null
    return Intent(Intent.ACTION_VIEW, safeUrl.toUri()).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
    }
}

class MainActivity : ComponentActivity(), PersistMapOwner {
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service is PlayerService.Binder) {
                this@MainActivity.binder = service
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }

    private var binder by mutableStateOf<PlayerService.Binder?>(null)
    private var isServiceBound = false
    private var isInPipMode by mutableStateOf(false)
    private var isDeviceLockedOrOff by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        preferences.edit { putBoolean(notificationPermissionRequestedKey, true) }
    }

    private val supportsPip: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private val pipModeChangedListener = Consumer<PictureInPictureModeChangedInfo> { info ->
        isInPipMode = info.isInPictureInPictureMode
        isDeviceLockedOrOff = !isScreenInteractiveNow() || isKeyguardLockedNow()
        if (!info.isInPictureInPictureMode) {
            ensureServiceBound()
            updatePipParams()
        }
    }

    private val screenLockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isDeviceLockedOrOff = true
                    updatePipParams()
                }
                ACTION_SCREEN_LOCK_SUPPRESS_PIP -> {
                    isDeviceLockedOrOff = !isScreenInteractiveNow() || isKeyguardLockedNow()
                    updatePipParams()
                }
                Intent.ACTION_SCREEN_ON -> {
                    val locked = isKeyguardLockedNow()
                    isDeviceLockedOrOff = locked
                    if (!locked) {
                        PipLockscreenCoordinator.clearLockscreenLaunchPending()
                        ensureServiceBound()
                    }
                    updatePipParams()
                }
                Intent.ACTION_USER_PRESENT -> {
                    isDeviceLockedOrOff = false
                    PipLockscreenCoordinator.clearLockscreenLaunchPending()
                    ensureServiceBound()
                    updatePipParams()
                }
            }
        }
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val player = binder?.player ?: return
            when (intent?.action) {
                ACTION_PIP_PREVIOUS -> player.forceSeekToPrevious()
                ACTION_PIP_PLAY_PAUSE -> {
                    if (player.shouldBePlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        } else if (player.playbackState == Player.STATE_ENDED) {
                            player.seekToDefaultPosition()
                        }
                        player.play()
                    }
                }
                ACTION_PIP_NEXT -> player.forceSeekToNext()
            }
        }
    }

    override lateinit var persistMap: PersistMap

    override fun onStart() {
        super.onStart()
        ensureServiceBound()
        isDeviceLockedOrOff = !isScreenInteractiveNow() || isKeyguardLockedNow()
        updatePipParams()
    }

    override fun onResume() {
        super.onResume()
        isDeviceLockedOrOff = !isScreenInteractiveNow() || isKeyguardLockedNow()
        if (!isDeviceLockedOrOff) {
            PipLockscreenCoordinator.clearLockscreenLaunchPending()
        }
        updatePipParams()
    }

    private fun ensureServiceBound() {
        if (!isServiceBound) {
            isServiceBound = bindService(
                intent<PlayerService>(),
                serviceConnection,
                Context.BIND_AUTO_CREATE
            )
        }
    }

    private fun isScreenInteractiveNow(): Boolean {
        val powerManager = ContextCompat.getSystemService(this, PowerManager::class.java)
        return powerManager?.isInteractive != false
    }

    private fun isKeyguardLockedNow(): Boolean {
        val keyguardManager = ContextCompat.getSystemService(this, KeyguardManager::class.java)
        return keyguardManager?.isKeyguardLocked == true
    }

    private fun isAutoPipAllowedNow(): Boolean {
        PipLockscreenCoordinator.clearLockscreenLaunchPendingIfExpired()
        val player = binder?.player
        return shouldAutoEnterPip(
            PipEligibilityInput(
                supportsPip = supportsPip,
                autoPipOnLeave = preferences.getBoolean(autoPipOnLeaveKey, DEFAULT_AUTO_PIP_ON_LEAVE),
                hasMediaItem = player?.currentMediaItem != null,
                shouldBePlaying = player?.shouldBePlaying == true,
                isScreenInteractive = isScreenInteractiveNow(),
                isKeyguardLocked = isKeyguardLockedNow() || isDeviceLockedOrOff,
                isLockscreenPlayerActive = PipLockscreenCoordinator.isLockscreenPlayerActive.value,
                isLockscreenLaunchPending = PipLockscreenCoordinator.isLockscreenLaunchPending.value,
            )
        )
    }

    @OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        persistMap = lastCustomNonConfigurationInstance as? PersistMap ?: PersistMap()

        WindowCompat.setDecorFitsSystemWindows(window, false)

        isInPipMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPictureInPictureMode
        } else {
            false
        }
        addOnPictureInPictureModeChangedListener(pipModeChangedListener)

        val pipFilter = IntentFilter().apply {
            addAction(ACTION_PIP_PREVIOUS)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_NEXT)
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            pipFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val lockFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(ACTION_SCREEN_LOCK_SUPPRESS_PIP)
        }
        ContextCompat.registerReceiver(
            this,
            screenLockReceiver,
            lockFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isDeviceLockedOrOff = !isScreenInteractiveNow() || isKeyguardLockedNow()

        if (supportsPip) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    PipLockscreenCoordinator.lockStateRevision.collect {
                        updatePipParams()
                    }
                }
            }
        }

        val launchedFromNotification = intent?.extras?.getBoolean("expandPlayerBottomSheet") == true

        setContent {
            val coroutineScope = rememberCoroutineScope()
            val isSystemInDarkTheme = isSystemInDarkTheme()
            val surfaceStyle by rememberPreference(surfaceStyleKey, SurfaceStyle.Glass)

            var appearance by rememberSaveable(
                isSystemInDarkTheme,
                stateSaver = Appearance.Companion
            ) {
                with(preferences) {
                    val colorPaletteName = getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
                    val colorPaletteMode = getEnum(colorPaletteModeKey, ColorPaletteMode.System)
                    val thumbnailRoundness =
                        getEnum(thumbnailRoundnessKey, ThumbnailRoundness.Light)

                    val useSystemFont = getBoolean(useSystemFontKey, false)
                    val applyFontPadding = getBoolean(applyFontPaddingKey, false)

                    val colorPalette =
                        colorPaletteOf(colorPaletteName, colorPaletteMode, isSystemInDarkTheme)

                    setSystemBarAppearance(colorPalette.isDark)

                    mutableStateOf(
                        Appearance(
                            colorPalette = colorPalette,
                            typography = typographyOf(colorPalette.text, useSystemFont, applyFontPadding),
                            thumbnailShape = thumbnailRoundness.shape()
                        )
                    )
                }
            }

            DisposableEffect(binder, isSystemInDarkTheme) {
                var bitmapListenerJob: Job? = null

                fun setDynamicPalette(colorPaletteMode: ColorPaletteMode) {
                    val isDark =
                        colorPaletteMode == ColorPaletteMode.Dark || (colorPaletteMode == ColorPaletteMode.System && isSystemInDarkTheme)

                    binder?.setBitmapListener { bitmap: Bitmap? ->
                        if (bitmap == null) {
                            val colorPalette =
                                colorPaletteOf(
                                    ColorPaletteName.Dynamic,
                                    colorPaletteMode,
                                    isSystemInDarkTheme
                                )

                            setSystemBarAppearance(colorPalette.isDark)

                            appearance = appearance.copy(
                                colorPalette = colorPalette,
                                typography = appearance.typography.copy(colorPalette.text)
                            )

                            return@setBitmapListener
                        }

                        bitmapListenerJob?.cancel()
                        bitmapListenerJob = coroutineScope.launch(Dispatchers.IO) {
                            dynamicColorPaletteOf(bitmap, isDark)?.let {
                                withContext(Dispatchers.Main) {
                                    setSystemBarAppearance(it.isDark)
                                    appearance = appearance.copy(
                                        colorPalette = it,
                                        typography = appearance.typography.copy(it.text)
                                    )
                                }
                            }
                        }
                    }
                }

                val listener =
                    SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
                        when (key) {
                            colorPaletteNameKey, colorPaletteModeKey -> {
                                val colorPaletteName =
                                    sharedPreferences.getEnum(
                                        colorPaletteNameKey,
                                        ColorPaletteName.Dynamic
                                    )

                                val colorPaletteMode =
                                    sharedPreferences.getEnum(
                                        colorPaletteModeKey,
                                        ColorPaletteMode.System
                                    )

                                if (colorPaletteName == ColorPaletteName.Dynamic) {
                                    setDynamicPalette(colorPaletteMode)
                                } else {
                                    bitmapListenerJob?.cancel()
                                    binder?.setBitmapListener(null)

                                    val colorPalette = colorPaletteOf(
                                        colorPaletteName,
                                        colorPaletteMode,
                                        isSystemInDarkTheme
                                    )

                                    setSystemBarAppearance(colorPalette.isDark)

                                    appearance = appearance.copy(
                                        colorPalette = colorPalette,
                                        typography = appearance.typography.copy(colorPalette.text),
                                    )
                                }
                            }

                            thumbnailRoundnessKey -> {
                                val thumbnailRoundness =
                                    sharedPreferences.getEnum(key, ThumbnailRoundness.Light)

                                appearance = appearance.copy(
                                    thumbnailShape = thumbnailRoundness.shape()
                                )
                            }

                            useSystemFontKey, applyFontPaddingKey -> {
                                val useSystemFont = sharedPreferences.getBoolean(useSystemFontKey, false)
                                val applyFontPadding = sharedPreferences.getBoolean(applyFontPaddingKey, false)

                                appearance = appearance.copy(
                                    typography = typographyOf(appearance.colorPalette.text, useSystemFont, applyFontPadding),
                                )
                            }
                        }
                    }

                with(preferences) {
                    registerOnSharedPreferenceChangeListener(listener)

                    val colorPaletteName = getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
                    if (colorPaletteName == ColorPaletteName.Dynamic) {
                        setDynamicPalette(getEnum(colorPaletteModeKey, ColorPaletteMode.System))
                    }

                    onDispose {
                        bitmapListenerJob?.cancel()
                        binder?.setBitmapListener(null)
                        unregisterOnSharedPreferenceChangeListener(listener)
                    }
                }
            }

            val rippleConfiguration =
                remember(appearance.colorPalette.text, appearance.colorPalette.isDark) {
                    themeRippleConfiguration(appearance.colorPalette)
                }

            val shimmerTheme = remember {
                defaultShimmerTheme.copy(
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = 800,
                            easing = LinearEasing,
                            delayMillis = 250,
                        ),
                        repeatMode = RepeatMode.Restart
                    ),
                    shaderColors = listOf(
                        Color.Unspecified.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.50f),
                        Color.Unspecified.copy(alpha = 0.25f),
                    ),
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(appearance.colorPalette.background0)
            ) {
                val density = LocalDensity.current
                val windowsInsets = WindowInsets.systemBars
                val bottomDp = with(density) { windowsInsets.getBottom(density).toDp() }

                val validBoundsCache = remember {
                    object {
                        var expandedBound = 0.dp
                        var bottomDp = bottomDp
                    }
                }
                if (!isInPipMode && maxHeight > 0.dp) {
                    validBoundsCache.expandedBound = maxHeight
                    validBoundsCache.bottomDp = bottomDp
                }
                val effectiveExpandedBound = if (validBoundsCache.expandedBound > 0.dp) {
                    validBoundsCache.expandedBound
                } else {
                    maxHeight
                }
                val effectiveBottomDp = validBoundsCache.bottomDp

                val playerBottomSheetState = rememberBottomSheetState(
                    dismissedBound = 0.dp,
                    collapsedBound = Dimensions.collapsedPlayer + effectiveBottomDp + Dimensions.floatingPillBottomPadding,
                    expandedBound = effectiveExpandedBound,
                )

                val playerAwareWindowInsets by remember(effectiveBottomDp, playerBottomSheetState, windowsInsets) {
                    derivedStateOf {
                        val bottom = playerBottomSheetState.value.coerceIn(effectiveBottomDp, playerBottomSheetState.collapsedBound)

                        windowsInsets
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                            .add(WindowInsets(bottom = bottom))
                    }
                }

                val saveableStateHolder = rememberSaveableStateHolder()

                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalSurfaceStyle provides surfaceStyle,
                    LocalIndication provides rememberThemeRipple(bounded = true),
                    LocalThemeRippleConfiguration provides rippleConfiguration,
                    LocalShimmerTheme provides shimmerTheme,
                    LocalPlayerServiceBinder provides binder,
                    LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalOnEnterPipMode provides (if (supportsPip) ::enterPipMode else null)
                ) {
                    val isLockscreenActive by PipLockscreenCoordinator.isLockscreenPlayerActive.collectAsState()
                    if (isInPipMode) {
                        val isPipSuppressed = !shouldShowPipContent(
                            isDeviceLocked = isDeviceLockedOrOff,
                            isLockscreenPlayerActive = isLockscreenActive
                        )
                        LaunchedEffect(isPipSuppressed) {
                            if (!isPipSuppressed) return@LaunchedEffect
                            var unlockedTicks = 0
                            while (isActive) {
                                val lockedNow = !isScreenInteractiveNow() || isKeyguardLockedNow()
                                if (lockedNow) {
                                    unlockedTicks = 0
                                } else {
                                    if (isDeviceLockedOrOff) {
                                        isDeviceLockedOrOff = false
                                        PipLockscreenCoordinator.clearLockscreenLaunchPending()
                                        ensureServiceBound()
                                        updatePipParams()
                                    }
                                    if (!PipLockscreenCoordinator.isLockscreenPlayerActive.value) {
                                        break
                                    }
                                    unlockedTicks++
                                    if (unlockedTicks >= 3) {
                                        PipLockscreenCoordinator.clearLockscreenLaunchPending()
                                        PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                                        ensureServiceBound()
                                        updatePipParams()
                                        break
                                    }
                                }
                                delay(250L)
                            }
                        }
                        PipPlayer(
                            binder = binder,
                            isSuppressed = isPipSuppressed
                        )
                    } else {
                        saveableStateHolder.SaveableStateProvider("main") {
                            val rootBackdropState = rememberGlassBackdropState()
                            val rootBackdropProvider = rememberGlassBackdropProvider(rootBackdropState)

                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .glassBackdropSource(rootBackdropState)
                                ) {
                                    HomeScreen(
                                        onPlaylistUrl = { url ->
                                            parseSafeDeepLinkIntent(url)?.let(::handleDeepLinkIntent)
                                        }
                                    )
                                }

                                CompositionLocalProvider(
                                    LocalGlassBackdropProvider provides rootBackdropProvider
                                ) {
                                    Player(
                                        layoutState = playerBottomSheetState,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                    )

                                    BottomSheetMenu(
                                        state = LocalMenuState.current,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                    )
                                }
                            }
                        }
                    }
                }

                DisposableEffect(binder?.player) {
                    if (!supportsPip) {
                        return@DisposableEffect onDispose { }
                    }

                    updatePipParams()

                    val prefListener =
                        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                            if (key == autoPipOnLeaveKey || key == null) {
                                updatePipParams()
                            }
                        }
                    preferences.registerOnSharedPreferenceChangeListener(prefListener)

                    val player = binder?.player
                    val playerListener = if (player != null) {
                        object : Player.Listener {
                            override fun onEvents(player: Player, events: Player.Events) {
                                if (events.containsAny(
                                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                                        Player.EVENT_IS_PLAYING_CHANGED,
                                        Player.EVENT_MEDIA_ITEM_TRANSITION
                                    )
                                ) {
                                    updatePipParams()
                                }
                            }
                        }.also(player::addListener)
                    } else {
                        null
                    }

                    onDispose {
                        preferences.unregisterOnSharedPreferenceChangeListener(prefListener)
                        if (player != null && playerListener != null) {
                            player.removeListener(playerListener)
                        }
                    }
                }

                DisposableEffect(binder?.player) {
                    val player = binder?.player ?: return@DisposableEffect onDispose { }

                    if (player.currentMediaItem == null) {
                        if (!playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.dismiss()
                        }
                    } else {
                        if (playerBottomSheetState.isDismissed) {
                            if (launchedFromNotification) {
                                intent?.replaceExtras(Bundle())
                                playerBottomSheetState.expand(PillMotion.SheetSpring)
                            } else {
                                playerBottomSheetState.collapse(PillMotion.SheetSpring)
                            }
                        }
                    }

                    val listener = object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem != null) {
                                if (mediaItem.mediaMetadata.extras?.getBoolean("isFromPersistentQueue") != true) {
                                    playerBottomSheetState.expand(PillMotion.SheetSpring)
                                } else {
                                    playerBottomSheetState.collapse(PillMotion.SheetSpring)
                                }
                            }
                        }
                    }

                    player.addListener(listener)

                    onDispose { player.removeListener(listener) }
                }
            }
        }

        handleDeepLinkIntent(intent)
        requestNotificationPermissionIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (preferences.getBoolean(notificationPermissionRequestedKey, false)) {
            return
        }
        preferences.edit { putBoolean(notificationPermissionRequestedKey, true) }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun handleDeepLinkIntent(intent: Intent?) {
        val rawUri = intent?.data ?: return

        intent.data = null
        if (this.intent === intent) {
            this.intent?.data = null
        }

        val validatedUrl = validateYouTubeHttpsUrl(rawUri.toString())
        if (validatedUrl == null) {
            Toast.makeText(this, "Unsupported YouTube URL", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = validatedUrl.toUri()

        Toast.makeText(this, "Opening url...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch(Dispatchers.IO) {
            when (uri.pathSegments.firstOrNull()) {
                "playlist" -> {
                    val playlistId = validateYouTubePlaylistOrChannelId(uri.getQueryParameter("list"))
                    if (playlistId == null) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Invalid playlist URL", Toast.LENGTH_SHORT).show()
                        }
                        return@launch
                    }
                    val browseId = "VL$playlistId"

                    if (playlistId.startsWith("OLAK5uy_")) {
                        val albumBrowseId = Innertube.playlistPage(BrowseBody(browseId = browseId))
                            ?.getOrNull()
                            ?.songsPage
                            ?.items
                            ?.firstOrNull()
                            ?.album
                            ?.endpoint
                            ?.browseId
                        if (albumBrowseId != null) {
                            albumRoute.ensureGlobal(albumBrowseId)
                        } else {
                            playlistRoute.ensureGlobal(browseId)
                        }
                    } else {
                        playlistRoute.ensureGlobal(browseId)
                    }
                }

                "channel" -> {
                    val channelId = validateYouTubePlaylistOrChannelId(uri.pathSegments.getOrNull(1))
                    if (channelId != null) {
                        artistRoute.ensureGlobal(channelId)
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Invalid channel URL", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                "c" -> {
                    val segment = uri.pathSegments.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                    val validatedChannelId = segment
                        ?.takeIf { it.startsWith("UC") }
                        ?.let(::validateYouTubePlaylistOrChannelId)
                    when {
                        validatedChannelId != null -> artistRoute.ensureGlobal(validatedChannelId)
                        segment != null -> searchResultRoute.ensureGlobal(segment)
                        else -> withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Invalid channel URL", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                else -> {
                    val videoId = extractYouTubeVideoId(validatedUrl)
                    if (videoId == null) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Unsupported YouTube URL", Toast.LENGTH_SHORT).show()
                        }
                        return@launch
                    }

                    val song = Innertube.song(videoId)?.getOrNull()
                    val mediaItem = song?.asMediaItem ?: MediaItem.Builder()
                        .setMediaId(videoId)
                        .setUri(videoId)
                        .setCustomCacheKey(videoId)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(videoId)
                                .build()
                        )
                        .build()

                    val activeBinder = withContext(Dispatchers.Main) {
                        withTimeoutOrNull(5_000L) {
                            snapshotFlow { binder }.filterNotNull().first()
                        }
                    }

                    withContext(Dispatchers.Main) {
                        if (activeBinder != null) {
                            activeBinder.player.forcePlay(mediaItem)
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "Couldn't connect to player service",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRetainCustomNonConfigurationInstance() = persistMap

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            isAutoPipAllowedNow()
        ) {
            enterPipMode()
        }
    }

    override fun onPause() {
        if (!isScreenInteractiveNow() ||
            isKeyguardLockedNow() ||
            PipLockscreenCoordinator.isLockscreenLaunchPending.value ||
            PipLockscreenCoordinator.isLockscreenPlayerActive.value
        ) {
            updatePipParams()
        }
        super.onPause()
    }

    override fun onStop() {
        // Keep PlayerService bound while PiP is alive so RemoteActions and state survive lock/unlock.
        val stayingBoundForPip = isInPipMode && !isFinishing
        if (!stayingBoundForPip && isServiceBound) {
            unbindService(serviceConnection)
            isServiceBound = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (isServiceBound) {
            runCatching { unbindService(serviceConnection) }
                .onFailure { Log.w("MainActivity", "Failed to unbind player service", it) }
            isServiceBound = false
        }
        removeOnPictureInPictureModeChangedListener(pipModeChangedListener)
        runCatching { unregisterReceiver(pipActionReceiver) }
            .onFailure { Log.w("MainActivity", "Failed to unregister PiP action receiver", it) }
        runCatching { unregisterReceiver(screenLockReceiver) }
            .onFailure { Log.w("MainActivity", "Failed to unregister screen lock receiver", it) }

        if (!isChangingConfigurations) {
            persistMap.clear()
        }

        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(
        shouldBePlaying: Boolean,
        autoEnterAllowed: Boolean
    ): PictureInPictureParams {
        val previousPendingIntent = PendingIntent.getBroadcast(
            this,
            1,
            Intent(ACTION_PIP_PREVIOUS).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playPausePendingIntent = PendingIntent.getBroadcast(
            this,
            2,
            Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextPendingIntent = PendingIntent.getBroadcast(
            this,
            3,
            Intent(ACTION_PIP_NEXT).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val actions = listOf(
            RemoteAction(
                Icon.createWithResource(this, R.drawable.play_skip_back),
                "Previous",
                "Previous",
                previousPendingIntent
            ),
            RemoteAction(
                Icon.createWithResource(
                    this,
                    if (shouldBePlaying) R.drawable.pause else R.drawable.play
                ),
                if (shouldBePlaying) "Pause" else "Play",
                if (shouldBePlaying) "Pause" else "Play",
                playPausePendingIntent
            ),
            RemoteAction(
                Icon.createWithResource(this, R.drawable.play_skip_forward),
                "Next",
                "Next",
                nextPendingIntent
            )
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(1, 1))
            .setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterAllowed)
        }

        return builder.build()
    }

    fun enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !supportsPip) {
            return
        }
        if (isDeviceLockedOrOff ||
            isKeyguardLockedNow() ||
            !isScreenInteractiveNow() ||
            PipLockscreenCoordinator.isLockscreenPlayerActive.value ||
            PipLockscreenCoordinator.isLockscreenLaunchPending.value
        ) {
            return
        }
        val player = binder?.player ?: return
        if (player.currentMediaItem == null) return
        runCatching {
            enterPictureInPictureMode(
                buildPipParams(
                    shouldBePlaying = player.shouldBePlaying,
                    autoEnterAllowed = isAutoPipAllowedNow()
                )
            )
        }.onFailure { Log.w("MainActivity", "Failed to enter picture-in-picture mode", it) }
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !supportsPip) {
            return
        }
        val shouldBePlaying = binder?.player?.shouldBePlaying == true
        val autoEnterAllowed = isAutoPipAllowedNow()
        runCatching {
            setPictureInPictureParams(
                buildPipParams(
                    shouldBePlaying = shouldBePlaying,
                    autoEnterAllowed = autoEnterAllowed
                )
            )
        }.onFailure { Log.w("MainActivity", "Failed to update picture-in-picture params", it) }
    }

    private fun setSystemBarAppearance(isDark: Boolean) {
        with(WindowCompat.getInsetsController(window, window.decorView.rootView)) {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }

        if (!isAtLeastAndroid6) {
            @Suppress("DEPRECATION")
            window.statusBarColor =
                (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }

        if (!isAtLeastAndroid8) {
            @Suppress("DEPRECATION")
            window.navigationBarColor =
                (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
    }

    private companion object {
        const val ACTION_PIP_PREVIOUS = "com.pardeepshyoran.vimusic.pip.PREVIOUS"
        const val ACTION_PIP_PLAY_PAUSE = "com.pardeepshyoran.vimusic.pip.PLAY_PAUSE"
        const val ACTION_PIP_NEXT = "com.pardeepshyoran.vimusic.pip.NEXT"
    }
}

val LocalPlayerServiceBinder = staticCompositionLocalOf<PlayerService.Binder?> { null }

val LocalPlayerAwareWindowInsets = staticCompositionLocalOf<WindowInsets> { TODO() }
