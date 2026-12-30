package com.pardeepshyoran.vimusic.ui.screens.player

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.valentinilk.shimmer.LocalShimmerTheme
import com.valentinilk.shimmer.defaultShimmerTheme
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.ColorPaletteName
import com.pardeepshyoran.vimusic.enums.SeekBarStyle
import com.pardeepshyoran.vimusic.enums.ThumbnailRoundness
import com.pardeepshyoran.vimusic.enums.WavySeekBarQuality
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.service.PlayerService
import com.pardeepshyoran.vimusic.ui.components.BottomSheetMenu
import com.pardeepshyoran.vimusic.ui.components.FadingRow
import com.pardeepshyoran.vimusic.ui.components.LocalMenuState
import com.pardeepshyoran.vimusic.ui.components.MenuState
import com.pardeepshyoran.vimusic.ui.components.MusicBars
import com.pardeepshyoran.vimusic.ui.components.SeekBar
import com.pardeepshyoran.vimusic.ui.components.themed.BigIconButton
import com.pardeepshyoran.vimusic.ui.components.themed.IconButton
import com.pardeepshyoran.vimusic.ui.items.SongItem
import com.pardeepshyoran.vimusic.ui.modifiers.onSwipe
import com.pardeepshyoran.vimusic.ui.styling.Appearance
import com.pardeepshyoran.vimusic.ui.styling.DefaultDarkColorPalette
import com.pardeepshyoran.vimusic.ui.styling.Dimensions
import com.pardeepshyoran.vimusic.ui.styling.GlassElevation
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.ui.styling.LocalGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.LocalSurfaceStyle
import com.pardeepshyoran.vimusic.ui.styling.LocalThemeRippleConfiguration
import com.pardeepshyoran.vimusic.ui.styling.PillMotion
import com.pardeepshyoran.vimusic.ui.styling.PureBlackColorPalette
import com.pardeepshyoran.vimusic.ui.styling.SurfaceStyle
import com.pardeepshyoran.vimusic.ui.styling.dynamicColorPaletteOf
import com.pardeepshyoran.vimusic.ui.styling.glassBackdropSource
import com.pardeepshyoran.vimusic.ui.styling.glassSurface
import com.pardeepshyoran.vimusic.ui.styling.isGlassSurface
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropProvider
import com.pardeepshyoran.vimusic.ui.styling.rememberGlassBackdropState
import com.pardeepshyoran.vimusic.ui.styling.rememberThemeRipple
import com.pardeepshyoran.vimusic.ui.styling.themeRippleConfiguration
import com.pardeepshyoran.vimusic.ui.styling.elevatedBackground2
import com.pardeepshyoran.vimusic.ui.styling.favoritesIcon
import com.pardeepshyoran.vimusic.ui.styling.onOverlay
import com.pardeepshyoran.vimusic.ui.styling.px
import com.pardeepshyoran.vimusic.ui.styling.typographyOf
import com.pardeepshyoran.vimusic.utils.DisposableListener
import com.pardeepshyoran.vimusic.utils.PipLockscreenCoordinator
import com.pardeepshyoran.vimusic.utils.applyFontPaddingKey
import com.pardeepshyoran.vimusic.utils.bold
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.colorPaletteNameKey
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.getEnum
import com.pardeepshyoran.vimusic.utils.intent
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid12
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid6
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid8
import com.pardeepshyoran.vimusic.utils.isLandscape
import com.pardeepshyoran.vimusic.utils.positionAndDurationState
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.seekBarStyleKey
import com.pardeepshyoran.vimusic.utils.semiBold
import com.pardeepshyoran.vimusic.utils.shouldBePlaying
import com.pardeepshyoran.vimusic.utils.shuffleQueue
import com.pardeepshyoran.vimusic.utils.surfaceStyleKey
import com.pardeepshyoran.vimusic.utils.thumbnail
import com.pardeepshyoran.vimusic.utils.thumbnailRoundnessKey
import com.pardeepshyoran.vimusic.utils.trackLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.useSystemFontKey
import com.pardeepshyoran.vimusic.utils.wavySeekBarQualityKey
import com.pardeepshyoran.vimusic.utils.windows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

class LockscreenPlayerActivity : ComponentActivity() {
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service is PlayerService.Binder) {
                binder = service
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }

    private var binder by mutableStateOf<PlayerService.Binder?>(null)
    private var isServiceBound = false
    private var isUserPresentReceiverRegistered = false
    private var launchedAtElapsedMs = 0L
    private val unlockGuardRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            val powerManager = ContextCompat.getSystemService(this, PowerManager::class.java)
            val keyguardManager = ContextCompat.getSystemService(this, KeyguardManager::class.java)
            if (powerManager?.isInteractive == true && keyguardManager?.isKeyguardLocked == false) {
                PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                finish()
            }
        }
    }

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        launchedAtElapsedMs = SystemClock.elapsedRealtime()
        PipLockscreenCoordinator.setLockscreenPlayerActive(true)
        isServiceBound = bindService(
            intent<PlayerService>(),
            serviceConnection,
            Context.BIND_AUTO_CREATE
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.getSystemService(this, NotificationManager::class.java)
            ?.cancel(PlayerService.LockscreenPlayerNotificationId)

        window.decorView.removeCallbacks(unlockGuardRunnable)
        val powerManager = ContextCompat.getSystemService(this, PowerManager::class.java)
        val keyguardManager = ContextCompat.getSystemService(this, KeyguardManager::class.java)
        // Only auto-finish if the screen is actually awake AND unlocked. Guard briefly when
        // launched from ACTION_SCREEN_ON / right after creation so OEM keyguard transitions
        // do not dismiss the player before isKeyguardLocked settles.
        if (powerManager?.isInteractive == true && keyguardManager?.isKeyguardLocked == false) {
            val elapsed = SystemClock.elapsedRealtime() - launchedAtElapsedMs
            if (elapsed < WAKE_UNLOCK_GUARD_MS) {
                PipLockscreenCoordinator.setLockscreenPlayerActive(true)
                window.decorView.postDelayed(unlockGuardRunnable, WAKE_UNLOCK_GUARD_MS - elapsed)
            } else {
                PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                finish()
            }
        } else {
            PipLockscreenCoordinator.setLockscreenPlayerActive(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchedAtElapsedMs = SystemClock.elapsedRealtime()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setDarkSystemBarAppearance()

        ContextCompat.registerReceiver(
            this,
            userPresentReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isUserPresentReceiverRegistered = true

        setContent {
            val context = LocalContext.current
            val surfaceStyle by rememberPreference(surfaceStyleKey, SurfaceStyle.Glass)
            var colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
            var appearance by remember {
                with(preferences) {
                    val paletteName = getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
                    val thumbnailRoundness = getEnum(thumbnailRoundnessKey, ThumbnailRoundness.Light)
                    val useSystemFont = getBoolean(useSystemFontKey, false)
                    val applyFontPadding = getBoolean(applyFontPaddingKey, false)
                    val basePalette = lockscreenBasePalette(paletteName)

                    mutableStateOf(
                        Appearance(
                            colorPalette = basePalette,
                            typography = typographyOf(basePalette.text, useSystemFont, applyFontPadding),
                            thumbnailShape = thumbnailRoundness.shape()
                        )
                    )
                }
            }

            DisposableEffect(Unit) {
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
                    when (key) {
                        colorPaletteNameKey -> {
                            val paletteName = sharedPreferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
                            colorPaletteName = paletteName
                            if (paletteName != ColorPaletteName.Dynamic) {
                                val palette = lockscreenBasePalette(paletteName)
                                appearance = appearance.copy(
                                    colorPalette = palette,
                                    typography = appearance.typography.copy(palette.text)
                                )
                            }
                        }

                        thumbnailRoundnessKey -> {
                            val roundness = sharedPreferences.getEnum(key, ThumbnailRoundness.Light)
                            appearance = appearance.copy(thumbnailShape = roundness.shape())
                        }

                        useSystemFontKey, applyFontPaddingKey -> {
                            val useSystemFont = sharedPreferences.getBoolean(useSystemFontKey, false)
                            val applyFontPadding = sharedPreferences.getBoolean(applyFontPaddingKey, false)
                            appearance = appearance.copy(
                                typography = typographyOf(appearance.colorPalette.text, useSystemFont, applyFontPadding)
                            )
                        }
                    }
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                onDispose {
                    preferences.unregisterOnSharedPreferenceChangeListener(listener)
                }
            }

            val player = binder?.player
            var currentMediaItem by remember(player) {
                mutableStateOf(player?.currentMediaItem, neverEqualPolicy())
            }
            var shouldBePlaying by remember(player) {
                mutableStateOf(player?.shouldBePlaying == true)
            }

            LaunchedEffect(binder, currentMediaItem) {
                if (binder != null && currentMediaItem == null) {
                    PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                    finish()
                }
            }

            if (player != null) {
                player.DisposableListener {
                    object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            currentMediaItem = mediaItem
                        }

                        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                            currentMediaItem = player.currentMediaItem
                        }

                        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                            shouldBePlaying = player.shouldBePlaying
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            shouldBePlaying = player.shouldBePlaying
                        }
                    }
                }
            }

            val artworkUri = currentMediaItem?.mediaMetadata?.artworkUri
            LaunchedEffect(artworkUri, colorPaletteName) {
                if (colorPaletteName != ColorPaletteName.Dynamic) {
                    val palette = lockscreenBasePalette(colorPaletteName)
                    appearance = appearance.copy(
                        colorPalette = palette,
                        typography = appearance.typography.copy(palette.text)
                    )
                    return@LaunchedEffect
                }

                val dynamicPalette = if (artworkUri != null) {
                    withContext(Dispatchers.IO) {
                        val request = ImageRequest.Builder(context)
                            .data(artworkUri.thumbnail(512))
                            .allowHardware(false)
                            .build()
                        val result = context.imageLoader.execute(request)
                        val bitmap = (result as? SuccessResult)?.image?.toBitmap()
                        bitmap?.let { dynamicColorPaletteOf(it, isDark = true) }
                    }
                } else {
                    null
                } ?: DefaultDarkColorPalette

                appearance = appearance.copy(
                    colorPalette = dynamicPalette,
                    typography = appearance.typography.copy(dynamicPalette.text)
                )
            }

            val rippleConfiguration = remember(appearance.colorPalette.text) {
                themeRippleConfiguration(appearance.colorPalette)
            }

            val shimmerTheme = remember {
                defaultShimmerTheme.copy(
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = 800,
                            easing = LinearEasing,
                            delayMillis = 250
                        ),
                        repeatMode = RepeatMode.Restart
                    ),
                    shaderColors = listOf(
                        Color.Unspecified.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.50f),
                        Color.Unspecified.copy(alpha = 0.25f)
                    )
                )
            }

            val menuState = remember { MenuState() }

            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalSurfaceStyle provides surfaceStyle,
                LocalIndication provides rememberThemeRipple(bounded = true),
                LocalThemeRippleConfiguration provides rippleConfiguration,
                LocalShimmerTheme provides shimmerTheme,
                LocalPlayerServiceBinder provides binder,
                LocalMenuState provides menuState,
                LocalLayoutDirection provides LayoutDirection.Ltr
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LockscreenPlayerContent(
                        player = player,
                        mediaItem = currentMediaItem,
                        shouldBePlaying = shouldBePlaying,
                        onUnlock = ::requestUnlockAndDismiss,
                        onDismiss = ::finish
                    )

                    BottomSheetMenu(
                        state = menuState,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    override fun onStop() {
        window.decorView.removeCallbacks(unlockGuardRunnable)
        PipLockscreenCoordinator.setLockscreenPlayerActive(false)
        if (isServiceBound) {
            unbindService(serviceConnection)
            isServiceBound = false
        }
        binder = null
        super.onStop()
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(unlockGuardRunnable)
        PipLockscreenCoordinator.setLockscreenPlayerActive(false)
        if (isUserPresentReceiverRegistered) {
            runCatching { unregisterReceiver(userPresentReceiver) }
                .onFailure {
                    Log.w("LockscreenPlayerActivity", "Failed to unregister user-present receiver", it)
                }
            isUserPresentReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun requestUnlockAndDismiss() {
        val keyguardManager = ContextCompat.getSystemService(this, KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && keyguardManager?.isKeyguardLocked == true) {
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        PipLockscreenCoordinator.setLockscreenPlayerActive(false)
                        finish()
                    }
                }
            )
        } else {
            PipLockscreenCoordinator.setLockscreenPlayerActive(false)
            finish()
        }
    }

    private fun setDarkSystemBarAppearance() {
        with(WindowCompat.getInsetsController(window, window.decorView.rootView)) {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (!isAtLeastAndroid6) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
        }

        if (!isAtLeastAndroid8) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()
        }
    }

    private fun lockscreenBasePalette(name: ColorPaletteName) = when (name) {
        ColorPaletteName.PureBlack -> PureBlackColorPalette
        ColorPaletteName.Default, ColorPaletteName.Dynamic -> DefaultDarkColorPalette
    }

    companion object {
        const val EXTRA_FROM_SCREEN_ON = "fromScreenOn"
        private const val WAKE_UNLOCK_GUARD_MS = 600L
    }
}

@Composable
private fun LockscreenPlayerContent(
    player: Player?,
    mediaItem: MediaItem?,
    shouldBePlaying: Boolean,
    onUnlock: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography, thumbnailShape) = LocalAppearance.current
    val systemBarsPadding = WindowInsets.safeDrawing.asPaddingValues()

    var isShowingQueue by rememberSaveable {
        mutableStateOf(false)
    }

    BackHandler(enabled = isShowingQueue) {
        isShowingQueue = false
    }

    val backdropState = rememberGlassBackdropState()
    val backdropProvider = rememberGlassBackdropProvider(backdropState)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .let {
                if (!isShowingQueue) {
                    it.onSwipe(
                        animateOffset = true,
                        orientation = Orientation.Vertical,
                        onSwipeLeft = { animationJob ->
                            animationJob.join()
                            onUnlock()
                        },
                        onSwipeRight = { animationJob ->
                            animationJob.join()
                            onDismiss()
                        }
                    )
                } else {
                    it
                }
            }
    ) {
        // Record blurred artwork + scrim as backdrop source strictly outside consumer overlays.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(backdropState)
        ) {
            if (mediaItem != null) {
                AsyncImage(
                    model = mediaItem.mediaMetadata.artworkUri.thumbnail(512),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .let {
                            if (isAtLeastAndroid12) {
                                it.blur(radius = 28.dp)
                            } else {
                                it
                            }
                        }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = if (isAtLeastAndroid12) 0.45f else 0.72f),
                            0.5f to Color.Black.copy(alpha = if (isAtLeastAndroid12) 0.55f else 0.80f),
                            1f to Color.Black.copy(alpha = if (isAtLeastAndroid12) 0.78f else 0.92f)
                        )
                    )
            )
        }

        if (player == null || mediaItem == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(systemBarsPadding)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                BasicText(
                    text = if (player == null) "Connecting..." else "Nothing playing",
                    style = typography.s.semiBold.color(colorPalette.textSecondary)
                )
            }
            return@Box
        }

        var isShowingLyrics by rememberSaveable(mediaItem.mediaId) {
            mutableStateOf(false)
        }

        var likedAt by remember(mediaItem.mediaId) {
            mutableStateOf<Long?>(null)
        }

        LaunchedEffect(mediaItem.mediaId) {
            Database.likedAt(mediaItem.mediaId).distinctUntilChanged().collect { likedAt = it }
        }

        var mediaItemIndex by remember(player) {
            mutableStateOf(if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex)
        }

        var windows by remember(player) {
            mutableStateOf(player.currentTimeline.windows)
        }

        val currentMediaId by rememberUpdatedState(mediaItem.mediaId)

        var error by remember(player, mediaItem.mediaId) {
            mutableStateOf<PlaybackException?>(
                player.playerError?.takeIf {
                    player.currentMediaItem?.mediaId == mediaItem.mediaId
                }
            )
        }

        player.DisposableListener {
            object : Player.Listener {
                override fun onMediaItemTransition(transitionMediaItem: MediaItem?, reason: Int) {
                    mediaItemIndex =
                        if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
                    error = player.playerError?.takeIf {
                        player.currentMediaItem?.mediaId == transitionMediaItem?.mediaId
                    }
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    windows = timeline.windows
                    mediaItemIndex =
                        if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
                    error = player.playerError?.takeIf {
                        player.currentMediaItem?.mediaId == currentMediaId
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    error = if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                        null
                    } else {
                        player.playerError?.takeIf {
                            player.currentMediaItem?.mediaId == currentMediaId
                        }
                    }
                }

                override fun onPlayerError(playbackException: PlaybackException) {
                    error = playbackException
                    val display = classifyPlaybackError(playbackException)
                    if (BuildConfig.DEBUG) {
                        Log.w(
                            "PlaybackError",
                            "mediaId=${player.currentMediaItem?.mediaId} category=${display.category} detail=${display.diagnosticDetail}",
                            playbackException
                        )
                    } else {
                        Log.w(
                            "PlaybackError",
                            "category=${display.category} error=${playbackException.cause?.javaClass?.simpleName ?: playbackException::class.java.simpleName}"
                        )
                    }
                }
            }
        }

        val toggleLike: () -> Unit = {
            val currentMediaItem = player.currentMediaItem
            val targetLikedAt = if (likedAt == null) System.currentTimeMillis() else null
            query {
                if (Database.like(mediaItem.mediaId, targetLikedAt) == 0) {
                    currentMediaItem
                        ?.takeIf { it.mediaId == mediaItem.mediaId }
                        ?.let {
                            Database.insert(it, Song::toggleLike)
                        }
                }
            }
        }

        val onTogglePlayPause: () -> Unit = {
            if (shouldBePlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_IDLE) {
                    error = null
                    player.prepare()
                } else if (player.playbackState == Player.STATE_ENDED) {
                    player.seekToDefaultPosition()
                }
                player.play()
            }
        }

        val seekBarStyle by rememberPreference(seekBarStyleKey, SeekBarStyle.Wavy)
        val wavySeekBarQuality by rememberPreference(wavySeekBarQualityKey, WavySeekBarQuality.Great)
        var trackLoopEnabled by rememberPreference(trackLoopEnabledKey, false)

        val positionAndDuration by player.positionAndDurationState()
        val (position, duration) = positionAndDuration
        var scrubbingPosition by remember(mediaItem.mediaId) {
            mutableStateOf<Long?>(null)
        }

        val playButtonRadius by animateDpAsState(
            targetValue = if (shouldBePlaying) 16.dp else 32.dp,
            animationSpec = PillMotion.CornerSpring,
            label = "lockscreenPlayButtonRadius"
        )

        val isPlaybackError = error != null && player.currentMediaItem?.mediaId == mediaItem.mediaId
        val errorDisplay = remember(error, isPlaybackError) {
            if (isPlaybackError) classifyPlaybackError(error) else null
        }

        val artworkBlock: @Composable (Modifier) -> Unit = { blockModifier ->
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = blockModifier
            ) {
                val artworkSize = minOf(maxWidth, maxHeight)
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .aspectRatio(1f)
                        .shadow(elevation = 12.dp, shape = thumbnailShape, clip = false)
                        .clip(thumbnailShape)
                ) {
                    AsyncImage(
                        model = mediaItem.mediaMetadata.artworkUri.thumbnail(512),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(enabled = !isPlaybackError) { isShowingLyrics = !isShowingLyrics }
                            .let {
                                if (isAtLeastAndroid12 && (isShowingLyrics || isPlaybackError)) {
                                    it.blur(radius = 8.dp)
                                } else {
                                    it
                                }
                            }
                    )

                    Lyrics(
                        mediaId = mediaItem.mediaId,
                        isDisplayed = isShowingLyrics && !isPlaybackError,
                        onDismiss = { isShowingLyrics = false },
                        size = artworkSize,
                        mediaMetadataProvider = mediaItem::mediaMetadata,
                        durationProvider = player::getDuration,
                        ensureSongInserted = { Database.insert(mediaItem) }
                    )

                    PlaybackError(
                        isDisplayed = isPlaybackError,
                        categoryProvider = { errorDisplay?.category ?: "Playback Error" },
                        messageProvider = { errorDisplay?.message ?: "An unknown playback error has occurred." },
                        onDismiss = {
                            error = null
                            player.prepare()
                            player.play()
                        }
                    )
                }
            }
        }

        val controlsBlock: @Composable (Modifier) -> Unit = { blockModifier ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = blockModifier
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "lockscreenMediaTitle"
                    ) { currentTitle ->
                        FadingRow(modifier = Modifier.fillMaxWidth(0.9f)) {
                            BasicText(
                                text = currentTitle,
                                style = typography.l.bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = mediaItem.mediaMetadata.artist?.toString().orEmpty(),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "lockscreenMediaArtist"
                    ) { currentArtist ->
                        FadingRow(modifier = Modifier.fillMaxWidth(0.9f)) {
                            BasicText(
                                text = currentArtist,
                                style = typography.s.semiBold.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .height(64.dp)
                            .weight(4f)
                            .glassSurface(
                                shape = RoundedCornerShape(playButtonRadius),
                                elevation = GlassElevation.Accent,
                                solidColor = colorPalette.accent
                            )
                            .clickable(onClick = onTogglePlayPause)
                    ) {
                        AnimatedPlayPauseButton(
                            playing = shouldBePlaying,
                            color = colorPalette.onAccent,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(32.dp)
                        )
                    }

                    LockscreenSkipButton(
                        iconId = R.drawable.play_skip_forward,
                        onClick = player::forceSeekToNext,
                        contentDescription = "Next",
                        offsetOnPress = 24.dp,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LockscreenSkipButton(
                        iconId = R.drawable.play_skip_back,
                        onClick = player::forceSeekToPrevious,
                        contentDescription = "Previous",
                        offsetOnPress = (-24).dp,
                        modifier = Modifier.weight(1f)
                    )

                    Column(modifier = Modifier.weight(4f)) {
                        SeekBar(
                            value = scrubbingPosition ?: position,
                            minimumValue = 0,
                            maximumValue = duration,
                            onDragStart = { scrubbingPosition = it },
                            onDrag = { delta ->
                                scrubbingPosition = if (duration != C.TIME_UNSET) {
                                    scrubbingPosition?.plus(delta)?.coerceIn(0, duration)
                                } else {
                                    null
                                }
                            },
                            onDragEnd = {
                                scrubbingPosition?.let(player::seekTo)
                                scrubbingPosition = null
                            },
                            color = colorPalette.text,
                            backgroundColor = Color.White.copy(alpha = 0.24f),
                            shape = RoundedCornerShape(8.dp),
                            isActive = shouldBePlaying,
                            alwaysShowDuration = false,
                            showDurationRow = true,
                            style = seekBarStyle,
                            wavyQuality = wavySeekBarQuality.quality,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val inactiveIconColor = colorPalette.textSecondary.copy(alpha = 0.72f)
                val glassEnabled = isGlassSurface
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .glassSurface(
                            shape = RoundedCornerShape(28.dp),
                            elevation = GlassElevation.Default,
                            solidColor = null,
                            enabled = glassEnabled,
                            useBackdropBlur = true
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            icon = R.drawable.queue_music,
                            color = if (isShowingQueue) colorPalette.accent else inactiveIconColor,
                            onClick = { isShowingQueue = !isShowingQueue },
                            contentDescription = if (isShowingQueue) "Hide queue" else "Show queue",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            icon = if (likedAt == null) R.drawable.heart_outline else R.drawable.heart,
                            color = if (likedAt == null) inactiveIconColor else colorPalette.favoritesIcon,
                            onClick = toggleLike,
                            contentDescription = if (likedAt == null) "Like" else "Unlike",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            icon = R.drawable.infinite,
                            color = if (trackLoopEnabled) colorPalette.accent else inactiveIconColor,
                            onClick = { trackLoopEnabled = !trackLoopEnabled },
                            contentDescription = "Repeat track",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            icon = R.drawable.shuffle,
                            color = if (windows.size > 1) inactiveIconColor else colorPalette.textDisabled,
                            enabled = windows.size > 1,
                            onClick = {
                                if (player.mediaItemCount > 1 && player.currentMediaItemIndex in 0 until player.mediaItemCount) {
                                    player.shuffleQueue()
                                }
                            },
                            contentDescription = "Shuffle queue",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            icon = R.drawable.lyrics,
                            color = if (isShowingLyrics) colorPalette.accent else inactiveIconColor,
                            onClick = { isShowingLyrics = !isShowingLyrics },
                            contentDescription = if (isShowingLyrics) "Hide lyrics" else "Show lyrics",
                            modifier = Modifier
                                .padding(6.dp)
                                .size(20.dp)
                        )
                    }
                }
            }
        }

        CompositionLocalProvider(LocalGlassBackdropProvider provides backdropProvider) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(systemBarsPadding)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                if (isLandscape) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        artworkBlock(
                            Modifier
                                .fillMaxHeight()
                                .weight(1f)
                                .padding(vertical = 8.dp)
                        )
                        controlsBlock(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))

                        artworkBlock(
                            Modifier
                                .fillMaxWidth()
                                .weight(1.25f)
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        controlsBlock(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isShowingQueue,
                enter = fadeIn(PillMotion.FloatSpring),
                exit = fadeOut(PillMotion.FloatSpring)
            ) {
                LockscreenQueueOverlay(
                    windows = windows,
                    currentMediaItemIndex = mediaItemIndex,
                    shouldBePlaying = shouldBePlaying,
                    onSelectItem = { index ->
                        if (index in 0 until player.mediaItemCount) {
                            player.seekToDefaultPosition(index)
                            if (!shouldBePlaying) {
                                if (player.playbackState == Player.STATE_IDLE) {
                                    player.prepare()
                                }
                                player.play()
                            }
                        }
                    },
                    onDismiss = { isShowingQueue = false }
                )
            }
        }
    }
}

@Composable
private fun LockscreenSkipButton(
    @DrawableRes iconId: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    offsetOnPress: Dp = 24.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offset by animateDpAsState(
        targetValue = if (pressed) offsetOnPress else 0.dp,
        label = "lockscreenSkipButtonOffset"
    )

    BigIconButton(
        iconId = iconId,
        contentDescription = contentDescription,
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .offset {
                IntOffset(x = offset.roundToPx(), y = 0)
            }
    )
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedVisibilityScope.LockscreenQueueOverlay(
    windows: List<Timeline.Window>,
    currentMediaItemIndex: Int,
    shouldBePlaying: Boolean,
    onSelectItem: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val (colorPalette, typography, thumbnailShape) = LocalAppearance.current
    val horizontalBottomPadding = WindowInsets.safeDrawing
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        .asPaddingValues()
    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSizePx = thumbnailSizeDp.px
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentMediaItemIndex.coerceAtLeast(0)
    )

    LaunchedEffect(currentMediaItemIndex) {
        if (currentMediaItemIndex in windows.indices) {
            listState.animateScrollToItem(currentMediaItemIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .animateEnterExit(
                    enter = slideInVertically(
                        animationSpec = spring(
                            dampingRatio = PillMotion.SheetSpring.dampingRatio,
                            stiffness = PillMotion.SheetSpring.stiffness
                        )
                    ) { it },
                    exit = slideOutVertically(
                        animationSpec = spring(
                            dampingRatio = PillMotion.SheetSpring.dampingRatio,
                            stiffness = PillMotion.SheetSpring.stiffness
                        )
                    ) { it }
                )
                .fillMaxWidth()
                .fillMaxHeight(if (isLandscape) 0.85f else 0.68f)
                .glassSurface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    elevation = GlassElevation.Elevated,
                    solidColor = colorPalette.elevatedBackground2,
                    topEdgeOnly = true,
                    useBackdropBlur = true
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontalBottomPadding)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                BasicText(
                    text = "Queue (${windows.size})",
                    style = typography.m.bold
                )

                IconButton(
                    icon = R.drawable.chevron_down,
                    color = colorPalette.text,
                    onClick = onDismiss,
                    contentDescription = "Close queue",
                    modifier = Modifier
                        .padding(4.dp)
                        .size(20.dp)
                )
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                itemsIndexed(
                    items = windows,
                    key = { index, window -> "${index}_${window.mediaItem.mediaId}" }
                ) { index, window ->
                    val isCurrent = index == currentMediaItemIndex
                    val mediaItem = window.mediaItem

                    SongItem(
                        thumbnailUrl = mediaItem.mediaMetadata.artworkUri.thumbnail(thumbnailSizePx)?.toString(),
                        title = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                        authors = mediaItem.mediaMetadata.artist?.toString().orEmpty(),
                        duration = mediaItem.mediaMetadata.extras?.getString("durationText"),
                        thumbnailSizeDp = thumbnailSizeDp,
                        onThumbnailContent = if (isCurrent) {
                            {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            color = Color.Black.copy(alpha = 0.35f),
                                            shape = thumbnailShape
                                        )
                                ) {
                                    if (shouldBePlaying) {
                                        MusicBars(
                                            color = colorPalette.onOverlay,
                                            modifier = Modifier.height(22.dp)
                                        )
                                    } else {
                                        Image(
                                            painter = painterResource(R.drawable.play),
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(colorPalette.onOverlay),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) {
                                    colorPalette.accent.copy(alpha = 0.16f)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .clickable { onSelectItem(index) }
                    )
                }
            }
        }
    }
}
