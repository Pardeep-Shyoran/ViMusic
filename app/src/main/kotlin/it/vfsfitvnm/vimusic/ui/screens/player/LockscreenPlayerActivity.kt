package it.vfsfitvnm.vimusic.ui.screens.player

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.ripple.LocalRippleTheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.RippleTheme
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.valentinilk.shimmer.LocalShimmerTheme
import com.valentinilk.shimmer.defaultShimmerTheme
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.LocalPlayerServiceBinder
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.enums.ColorPaletteName
import it.vfsfitvnm.vimusic.enums.SeekBarStyle
import it.vfsfitvnm.vimusic.enums.ThumbnailRoundness
import it.vfsfitvnm.vimusic.enums.WavySeekBarQuality
import it.vfsfitvnm.vimusic.models.Song
import it.vfsfitvnm.vimusic.query
import it.vfsfitvnm.vimusic.service.PlayerService
import it.vfsfitvnm.vimusic.ui.components.BottomSheetMenu
import it.vfsfitvnm.vimusic.ui.components.FadingRow
import it.vfsfitvnm.vimusic.ui.components.LocalMenuState
import it.vfsfitvnm.vimusic.ui.components.MenuState
import it.vfsfitvnm.vimusic.ui.components.SeekBar
import it.vfsfitvnm.vimusic.ui.components.themed.IconButton
import it.vfsfitvnm.vimusic.ui.modifiers.onSwipe
import it.vfsfitvnm.vimusic.ui.styling.Appearance
import it.vfsfitvnm.vimusic.ui.styling.DefaultDarkColorPalette
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.ui.styling.PureBlackColorPalette
import it.vfsfitvnm.vimusic.ui.styling.dynamicColorPaletteOf
import it.vfsfitvnm.vimusic.ui.styling.favoritesIcon
import it.vfsfitvnm.vimusic.ui.styling.typographyOf
import it.vfsfitvnm.vimusic.utils.DisposableListener
import it.vfsfitvnm.vimusic.utils.applyFontPaddingKey
import it.vfsfitvnm.vimusic.utils.bold
import it.vfsfitvnm.vimusic.utils.center
import it.vfsfitvnm.vimusic.utils.color
import it.vfsfitvnm.vimusic.utils.colorPaletteNameKey
import it.vfsfitvnm.vimusic.utils.forceSeekToNext
import it.vfsfitvnm.vimusic.utils.forceSeekToPrevious
import it.vfsfitvnm.vimusic.utils.getEnum
import it.vfsfitvnm.vimusic.utils.intent
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid12
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid6
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid8
import it.vfsfitvnm.vimusic.utils.isLandscape
import it.vfsfitvnm.vimusic.utils.positionAndDurationState
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.rememberPreference
import it.vfsfitvnm.vimusic.utils.secondary
import it.vfsfitvnm.vimusic.utils.seekBarStyleKey
import it.vfsfitvnm.vimusic.utils.semiBold
import it.vfsfitvnm.vimusic.utils.shouldBePlaying
import it.vfsfitvnm.vimusic.utils.thumbnail
import it.vfsfitvnm.vimusic.utils.thumbnailRoundnessKey
import it.vfsfitvnm.vimusic.utils.trackLoopEnabledKey
import it.vfsfitvnm.vimusic.utils.useSystemFontKey
import it.vfsfitvnm.vimusic.utils.wavySeekBarQualityKey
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

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isServiceBound = bindService(
            intent<PlayerService>(),
            serviceConnection,
            Context.BIND_AUTO_CREATE
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

            if (player != null) {
                player.DisposableListener {
                    object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            currentMediaItem = mediaItem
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
                        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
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

            val rippleTheme = remember(appearance.colorPalette.text) {
                object : RippleTheme {
                    @Composable
                    override fun defaultColor(): Color = RippleTheme.defaultRippleColor(
                        contentColor = appearance.colorPalette.text,
                        lightTheme = false
                    )

                    @Composable
                    override fun rippleAlpha(): RippleAlpha = RippleTheme.defaultRippleAlpha(
                        contentColor = appearance.colorPalette.text,
                        lightTheme = false
                    )
                }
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
                LocalIndication provides rememberRipple(bounded = true),
                LocalRippleTheme provides rippleTheme,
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
        if (isServiceBound) {
            unbindService(serviceConnection)
            isServiceBound = false
        }
        binder = null
        super.onStop()
    }

    override fun onDestroy() {
        if (isUserPresentReceiverRegistered) {
            runCatching { unregisterReceiver(userPresentReceiver) }
            isUserPresentReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun setDarkSystemBarAppearance() {
        with(WindowCompat.getInsetsController(window, window.decorView.rootView)) {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (!isAtLeastAndroid6) {
            window.statusBarColor = Color.Transparent.toArgb()
        }

        if (!isAtLeastAndroid8) {
            window.navigationBarColor = Color.Transparent.toArgb()
        }
    }

    private fun lockscreenBasePalette(name: ColorPaletteName) = when (name) {
        ColorPaletteName.PureBlack -> PureBlackColorPalette
        ColorPaletteName.Default, ColorPaletteName.Dynamic -> DefaultDarkColorPalette
    }
}

@Composable
private fun LockscreenPlayerContent(
    player: Player?,
    mediaItem: MediaItem?,
    shouldBePlaying: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography, thumbnailShape) = LocalAppearance.current
    val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSwipe(
                animateOffset = true,
                orientation = Orientation.Vertical,
                onSwipeOut = { animationJob ->
                    animationJob.join()
                    onDismiss()
                }
            )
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(systemBarsPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                BasicText(
                    text = "NOW PLAYING",
                    style = typography.xxs.semiBold.color(colorPalette.textSecondary)
                )

                IconButton(
                    icon = R.drawable.close,
                    color = colorPalette.text,
                    onClick = onDismiss,
                    modifier = Modifier.size(24.dp)
                )
            }

            if (player == null || mediaItem == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    BasicText(
                        text = if (player == null) "Connecting..." else "Nothing playing",
                        style = typography.s.semiBold.color(colorPalette.textSecondary)
                    )
                }
                return@Column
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

            val shouldBePlayingTransition = updateTransition(
                targetState = shouldBePlaying,
                label = "lockscreenShouldBePlaying"
            )
            val playButtonRadius by shouldBePlayingTransition.animateDp(
                transitionSpec = { tween(durationMillis = 100, easing = LinearEasing) },
                label = "lockscreenPlayButtonRadius",
                targetValueByState = { if (it) 16.dp else 32.dp }
            )

            val artworkBlock: @Composable (Modifier) -> Unit = { blockModifier ->
                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = blockModifier
                ) {
                    val artworkSize = minOf(maxWidth, maxHeight, 320.dp)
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
                                .clickable { isShowingLyrics = !isShowingLyrics }
                                .let {
                                    if (isAtLeastAndroid12 && isShowingLyrics) {
                                        it.blur(radius = 8.dp)
                                    } else {
                                        it
                                    }
                                }
                        )

                        Lyrics(
                            mediaId = mediaItem.mediaId,
                            isDisplayed = isShowingLyrics,
                            onDismiss = { isShowingLyrics = false },
                            size = artworkSize,
                            mediaMetadataProvider = mediaItem::mediaMetadata,
                            durationProvider = player::getDuration,
                            ensureSongInserted = { Database.insert(mediaItem) }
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
                        alwaysShowDuration = true,
                        showDurationRow = true,
                        style = seekBarStyle,
                        wavyQuality = wavySeekBarQuality.quality,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            icon = if (likedAt == null) R.drawable.heart_outline else R.drawable.heart,
                            color = if (likedAt == null) colorPalette.textSecondary else colorPalette.favoritesIcon,
                            onClick = toggleLike,
                            modifier = Modifier
                                .weight(1f)
                                .size(24.dp)
                        )

                        IconButton(
                            icon = R.drawable.play_skip_back,
                            color = colorPalette.text,
                            onClick = player::forceSeekToPrevious,
                            modifier = Modifier
                                .weight(1f)
                                .size(28.dp)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(playButtonRadius))
                                .clickable(onClick = onTogglePlayPause)
                                .background(colorPalette.accent)
                                .size(64.dp)
                        ) {
                            AnimatedPlayPauseButton(
                                playing = shouldBePlaying,
                                color = colorPalette.onAccent,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            icon = R.drawable.play_skip_forward,
                            color = colorPalette.text,
                            onClick = player::forceSeekToNext,
                            modifier = Modifier
                                .weight(1f)
                                .size(28.dp)
                        )

                        IconButton(
                            icon = R.drawable.infinite,
                            color = if (trackLoopEnabled) colorPalette.accent else colorPalette.textDisabled,
                            onClick = { trackLoopEnabled = !trackLoopEnabled },
                            modifier = Modifier
                                .weight(1f)
                                .size(24.dp)
                        )
                    }
                }
            }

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
                    Spacer(modifier = Modifier.height(16.dp))

                    artworkBlock(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .sizeIn(maxHeight = 360.dp)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    controlsBlock(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    )
                }
            }

            BasicText(
                text = "Swipe to dismiss",
                style = typography.xxs.center.color(colorPalette.textDisabled),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }
    }
}
