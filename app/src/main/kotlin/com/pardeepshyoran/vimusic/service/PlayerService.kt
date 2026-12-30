package com.pardeepshyoran.vimusic.service

import android.os.Binder as AndroidBinder
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.database.SQLException
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Process
import android.provider.Settings
import android.text.format.DateUtils
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.startForegroundService
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.text.isDigitsOnly
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.models.bodies.PlayerBody
import com.pardeepshyoran.innertube.models.bodies.SearchBody
import com.pardeepshyoran.innertube.requests.nextPage
import com.pardeepshyoran.innertube.requests.player
import com.pardeepshyoran.innertube.requests.searchPage
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.DatabaseInitializer
import com.pardeepshyoran.vimusic.MainActivity
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.databaseLock
import com.pardeepshyoran.vimusic.audio.InAppEqualizerManager
import com.pardeepshyoran.vimusic.enums.ExoPlayerDiskCacheMaxSize
import com.pardeepshyoran.vimusic.extractor.AudioStreamPreference
import com.pardeepshyoran.vimusic.extractor.NewPipeAudioResult
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.models.Event
import com.pardeepshyoran.vimusic.models.QueuedMediaItem
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.ui.screens.player.LockscreenPlayerActivity
import com.pardeepshyoran.vimusic.utils.ACTION_SCREEN_LOCK_SUPPRESS_PIP
import com.pardeepshyoran.vimusic.utils.ACTION_TOGGLE_LIKE
import com.pardeepshyoran.vimusic.utils.ACTION_TOGGLE_LOOP
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_PITCH
import com.pardeepshyoran.vimusic.utils.DEFAULT_PLAYBACK_SPEED
import com.pardeepshyoran.vimusic.utils.InvincibleService
import com.pardeepshyoran.vimusic.utils.NetworkStatus
import com.pardeepshyoran.vimusic.utils.PipLockscreenCoordinator
import com.pardeepshyoran.vimusic.utils.TimerJob
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.pardeepshyoran.vimusic.utils.YouTubeRadio
import com.pardeepshyoran.vimusic.utils.activityPendingIntent
import com.pardeepshyoran.vimusic.utils.asMediaItem
import com.pardeepshyoran.vimusic.utils.autoQueueRadioKey
import com.pardeepshyoran.vimusic.utils.broadCastPendingIntent
import com.pardeepshyoran.vimusic.utils.clampPlaybackPitch
import com.pardeepshyoran.vimusic.utils.clampPlaybackSpeed
import com.pardeepshyoran.vimusic.utils.clampVolumeBoostMb
import com.pardeepshyoran.vimusic.utils.computeCombinedTargetGainMb
import com.pardeepshyoran.vimusic.utils.effectiveSessionPlaybackSpeed
import com.pardeepshyoran.vimusic.utils.exoPlayerDiskCacheMaxSizeKey
import com.pardeepshyoran.vimusic.utils.filterUniqueSongItems
import com.pardeepshyoran.vimusic.utils.forcePlay
import com.pardeepshyoran.vimusic.utils.forcePlayFromBeginning
import com.pardeepshyoran.vimusic.utils.forceSeekToNext
import com.pardeepshyoran.vimusic.utils.forceSeekToPrevious
import com.pardeepshyoran.vimusic.utils.fullScreenLockscreenPlayerKey
import com.pardeepshyoran.vimusic.utils.getEnum
import com.pardeepshyoran.vimusic.utils.intent
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid13
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid6
import com.pardeepshyoran.vimusic.utils.isAtLeastAndroid8
import com.pardeepshyoran.vimusic.utils.isInvincibilityEnabledKey
import com.pardeepshyoran.vimusic.utils.isShowingThumbnailInLockscreenKey
import com.pardeepshyoran.vimusic.utils.mediaItems
import com.pardeepshyoran.vimusic.utils.mobileAudioQualityKey
import com.pardeepshyoran.vimusic.utils.persistentQueueKey
import com.pardeepshyoran.vimusic.utils.playbackPitchKey
import com.pardeepshyoran.vimusic.utils.playbackSpeedKey
import com.pardeepshyoran.vimusic.utils.preferences
import com.pardeepshyoran.vimusic.utils.preferredAudioCodecKey
import com.pardeepshyoran.vimusic.utils.queueLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.resumePlaybackWhenDeviceConnectedKey
import com.pardeepshyoran.vimusic.utils.sanitizeMediaDuration
import com.pardeepshyoran.vimusic.utils.selectAutoRadioSeedId
import com.pardeepshyoran.vimusic.utils.shouldBePlaying
import com.pardeepshyoran.vimusic.utils.shouldEnableLoudnessEnhancer
import com.pardeepshyoran.vimusic.utils.shouldTriggerAutoRadio
import com.pardeepshyoran.vimusic.utils.skipSilenceKey
import com.pardeepshyoran.vimusic.utils.thumbnail
import com.pardeepshyoran.vimusic.utils.timer
import com.pardeepshyoran.vimusic.utils.trackLoopEnabledKey
import com.pardeepshyoran.vimusic.utils.volumeBoostKey
import com.pardeepshyoran.vimusic.utils.volumeNormalizationKey
import com.pardeepshyoran.vimusic.utils.wifiAudioQualityKey
import com.pardeepshyoran.vimusic.widget.ViMusicWidgetProvider
import com.pardeepshyoran.vimusic.widget.WidgetState
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
class PlayerService : InvincibleService(), Player.Listener, PlaybackStatsListener.Callback,
    SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var mediaSession: MediaSession
    private lateinit var cache: SimpleCache
    private lateinit var downloadCache: SimpleCache
    private lateinit var player: ExoPlayer

    private var notificationManager: NotificationManager? = null

    private var timerJob: TimerJob? = null
    private val _sleepAfterCurrentTrack = MutableStateFlow(false)
    private var activeBoundClients = 0

    private var radio: YouTubeRadio? = null
    private var radioJob: Job? = null
    private var isAutoRadio = false

    private val _radioSuggestions = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _isLoadingSuggestions = MutableStateFlow(false)
    private var suggestionsJob: Job? = null
    private var lastSuggestionsVideoId: String? = null
    private var suggestionsRequestId: Long = 0L

    private lateinit var bitmapProvider: BitmapProvider

    private val coroutineScope = CoroutineScope(Dispatchers.IO) + Job()

    private var volumeNormalizationJob: Job? = null
    private var likedStateJob: Job? = null
    private var currentMediaLiked = false

    private var isPersistentQueueEnabled = true
    @Volatile
    private var hasCompletedInitialQueueRestore = false
    private var pendingWidgetCommand: String? = null
    private var timelineSaveJob: Job? = null
    private var pauseSaveJob: Job? = null
    private var isShowingThumbnailInLockscreen = true
    override var isInvincibilityEnabled = false

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var loudnessEnhancerSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private lateinit var equalizerManager: InAppEqualizerManager

    private val binder = Binder()

    private var isNotificationStarted = false
    private var hasPostedNotification = false
    private var isPlayerReleased = false
    private var screenOffReceiver: BroadcastReceiver? = null
    private var lockscreenLaunchMissedOnScreenOff = false
    private var lastWidgetArtworkUri: Uri? = null

    private val mediaItemsById = ConcurrentHashMap<String, MediaItem>()
    private val refreshedMetadataIds = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, Boolean>?
                ): Boolean = size > 500
            }
        )
    )
    private val playbackRetryController = PlaybackRetryController()
    private lateinit var mediaSourceFactory: NewPipeAudioMediaSourceFactory
    private var retryJob: Job? = null
    private var preloadJob: Job? = null

    override val notificationId: Int
        get() = NotificationId

    private lateinit var notificationActionReceiver: NotificationActionReceiver

    override fun onBind(intent: Intent?): AndroidBinder {
        super.onBind(intent)
        activeBoundClients++
        return binder
    }

    override fun onRebind(intent: Intent?) {
        super.onRebind(intent)
        activeBoundClients++
    }

    override fun onUnbind(intent: Intent?): Boolean {
        activeBoundClients = (activeBoundClients - 1).coerceAtLeast(0)
        super.onUnbind(intent)
        return true
    }

    override fun onCreate() {
        super.onCreate()
        suppressQueueSaveForRestore = false

        bitmapProvider = BitmapProvider(
            context = this,
            bitmapSize = (256 * resources.displayMetrics.density).roundToInt().coerceIn(512, 1024),
            colorProvider = { isSystemInDarkMode ->
                if (isSystemInDarkMode) Color.BLACK else Color.WHITE
            }
        )

        createNotificationChannel()

        preferences.registerOnSharedPreferenceChangeListener(this)

        val preferences = preferences
        isPersistentQueueEnabled = preferences.getBoolean(persistentQueueKey, true)
        isInvincibilityEnabled = preferences.getBoolean(isInvincibilityEnabledKey, false)
        isShowingThumbnailInLockscreen =
            preferences.getBoolean(isShowingThumbnailInLockscreenKey, false)

        cache = sharedCache(this)
        OfflineDownloadStore.attachStreamingCache(cache)
        downloadCache = OfflineDownloadStore.sharedDownloadCache(this)
        OfflineDownloadStore.sharedDownloadManager(this)
        NewPipeExtractorClient.ensureInitialized(this)
        mediaSourceFactory = NewPipeAudioMediaSourceFactory(
            context = this,
            cache = cache,
            downloadCache = downloadCache,
            upstreamHttpFactory = PlatformTransportFactory.createPlaybackHttpDataSourceFactory(this),
            isReadOnlyCache = { false },
            audioStreamPreferenceProvider = {
                AudioStreamPreference(
                    quality = NetworkStatus.activeStreamingQuality(this.preferences, this),
                    codec = NetworkStatus.preferredCodec(this.preferences)
                )
            },
            onStreamResolved = ::handleResolvedStream
        )

        player = ExoPlayer.Builder(this, createRendersFactory(), mediaSourceFactory)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setUsePlatformDiagnostics(false)
            .build()

        player.repeatMode = when {
            preferences.getBoolean(trackLoopEnabledKey, false) -> Player.REPEAT_MODE_ONE
            preferences.getBoolean(queueLoopEnabledKey, true) -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }

        player.skipSilenceEnabled = preferences.getBoolean(skipSilenceKey, false)
        player.addListener(this)
        player.addAnalyticsListener(PlaybackStatsListener(false, this))

        maybeRestorePlayerQueue()
        equalizerManager = InAppEqualizerManager(this)
        equalizerManager.attach(player.audioSessionId)
        applyPlaybackParameters()
        maybeUpdateAudioEnhancement()

        mediaSession = MediaSession(baseContext, "PlayerService")
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        mediaSession.setCallback(SessionCallback(player))
        updatePlaybackState()
        mediaSession.isActive = true

        notificationActionReceiver = NotificationActionReceiver(player)

        val filter = IntentFilter().apply {
            addAction(Action.play.value)
            addAction(Action.pause.value)
            addAction(Action.next.value)
            addAction(Action.previous.value)
            addAction(Action.toggleLike.value)
            addAction(Action.toggleLoop.value)
        }

        ContextCompat.registerReceiver(
            this,
            notificationActionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        updateScreenOffReceiver()
        maybeResumePlaybackWhenDeviceConnected()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == Action.play.value ||
            action == Action.pause.value ||
            action == Action.next.value ||
            action == Action.previous.value
        ) {
            handleWidgetPlaybackCommand(action)
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun handleWidgetPlaybackCommand(action: String) {
        if (!::player.isInitialized || isPlayerReleased) {
            ensureTemporaryForegroundThenStop()
            return
        }

        // Wait for async queue restore on cold start before assuming the queue is empty.
        if (!hasCompletedInitialQueueRestore) {
            pendingWidgetCommand = action
            if (!isNotificationStarted) {
                val placeholder = notification() ?: buildPlaceholderPlaybackNotification()
                val started = runCatching {
                    startForeground(NotificationId, placeholder)
                }.onFailure {
                    Log.w(TAG, "Unable to promote foreground service while restoring queue", it)
                }.isSuccess
                if (started) {
                    isNotificationStarted = true
                }
            }
            return
        }

        val currentNotification = notification()
        if (currentNotification == null) {
            ensureTemporaryForegroundThenStop()
            updateHomeWidget(forcePaused = true)
            return
        }

        when (action) {
            Action.play.value -> {
                promoteForegroundIfNeeded(currentNotification)
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                } else if (player.playbackState == Player.STATE_ENDED) {
                    player.seekToDefaultPosition()
                }
                player.play()
                updateHomeWidget()
            }

            Action.pause.value -> {
                player.pause()
                val pausedNotification = notification() ?: currentNotification
                if (!isNotificationStarted) {
                    val started = runCatching {
                        startForeground(NotificationId, pausedNotification)
                    }.onFailure {
                        Log.w(TAG, "Unable to promote foreground service for pause command", it)
                    }.isSuccess
                    if (started) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                        hasPostedNotification = true
                    }
                } else {
                    isNotificationStarted = false
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    hasPostedNotification = true
                    notificationManager?.notify(NotificationId, pausedNotification)
                }
                makeInvincible(true)
                sendCloseEqualizerIntent()
                updateHomeWidget(forcePaused = true)
            }

            Action.next.value -> {
                ensureForegroundForSkip(currentNotification)
                if (player.mediaItemCount > 0) {
                    player.forceSeekToNext()
                }
                updateHomeWidget()
            }

            Action.previous.value -> {
                ensureForegroundForSkip(currentNotification)
                if (player.mediaItemCount > 0) {
                    player.forceSeekToPrevious()
                }
                updateHomeWidget()
            }
        }
    }

    private fun promoteForegroundIfNeeded(notification: Notification) {
        if (isNotificationStarted) return
        val started = runCatching {
            startForeground(NotificationId, notification)
        }.onFailure {
            Log.w(TAG, "Unable to promote foreground service", it)
        }.isSuccess
        if (started) {
            isNotificationStarted = true
            hasPostedNotification = true
            makeInvincible(false)
            sendOpenEqualizerIntent()
        }
    }

    private fun ensureForegroundForSkip(notification: Notification) {
        if (isNotificationStarted) return
        if (player.shouldBePlaying) {
            promoteForegroundIfNeeded(notification)
            return
        }
        val started = runCatching {
            startForeground(NotificationId, notification)
        }.onFailure {
            Log.w(TAG, "Unable to promote foreground service for skip command", it)
        }.isSuccess
        if (started) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            hasPostedNotification = true
        }
    }

    private fun buildPlaceholderPlaybackNotification(): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannelId)
            .setContentTitle("ViMusic")
            .setSmallIcon(R.drawable.app_icon)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .build()

    private fun ensureTemporaryForegroundThenStop() {
        if (isNotificationStarted) {
            isNotificationStarted = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            notificationManager?.cancel(NotificationId)
            return
        }
        val placeholder = buildPlaceholderPlaybackNotification()
        val started = runCatching {
            startForeground(NotificationId, placeholder)
        }.onFailure {
            Log.w(TAG, "Unable to start temporary foreground notification", it)
        }.isSuccess
        if (started) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            notificationManager?.cancel(NotificationId)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!isPlayerReleased) {
            maybeSavePlayerQueue(forceSync = true)
        }
        if (!player.shouldBePlaying) {
            broadCastPendingIntent<NotificationDismissReceiver>().send()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        retryJob?.cancel()
        retryJob = null
        preloadJob?.cancel()
        preloadJob = null
        timelineSaveJob?.cancel()
        timelineSaveJob = null
        pauseSaveJob?.cancel()
        pauseSaveJob = null
        radioJob?.cancel()
        radioJob = null
        suggestionsJob?.cancel()
        suggestionsJob = null
        volumeNormalizationJob?.cancel()
        volumeNormalizationJob = null
        likedStateJob?.cancel()
        likedStateJob = null

        preferences.unregisterOnSharedPreferenceChangeListener(this)
        unregisterScreenOffReceiver()
        unregisterAudioDeviceCallback()

        if (!isPlayerReleased) {
            updateHomeWidget(forcePaused = true)
            if (!suppressQueueSaveForRestore) {
                maybeSavePlayerQueue(forceSync = true)
            }
            releasePlayerAndSession()
        }

        coroutineScope.cancel()

        if (::notificationActionReceiver.isInitialized) {
            runCatching { unregisterReceiver(notificationActionReceiver) }
                .onFailure { Log.w(TAG, "Failed to unregister notification action receiver", it) }
        }

        super.onDestroy()
    }

    private fun releasePlayerAndSession() {
        if (isPlayerReleased) return
        isPlayerReleased = true
        player.removeListener(this)
        player.stop()
        player.release()
        mediaSession.isActive = false
        mediaSession.release()
        releaseLoudnessEnhancer()
        if (::equalizerManager.isInitialized) {
            equalizerManager.release()
        }
    }

    override fun shouldBeInvincible(): Boolean {
        return !player.shouldBePlaying
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (bitmapProvider.setDefaultBitmap() && player.currentMediaItem != null) {
            notification()?.let { notificationManager?.notify(NotificationId, it) }
        }
        super.onConfigurationChanged(newConfig)
    }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats
    ) {
        if (eventTime.windowIndex !in 0 until eventTime.timeline.windowCount) return
        val mediaItem =
            eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem

        val totalPlayTimeMs = playbackStats.totalPlayTimeMs

        if (totalPlayTimeMs > 5000) {
            query {
                Database.incrementTotalPlayTimeMs(mediaItem.mediaId, totalPlayTimeMs)
            }
        }

        if (totalPlayTimeMs > 30000) {
            query {
                try {
                    Database.insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = System.currentTimeMillis(),
                            playTime = totalPlayTimeMs
                        )
                    )
                } catch (_: SQLException) {
                }
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        retryJob?.cancel()
        retryJob = null
        mediaItem?.let {
            mediaItemsById[it.mediaId] = it
            extractYouTubeVideoId(it.mediaId)?.let { normalizedId ->
                mediaItemsById[normalizedId] = it
            }
        }
        if (_sleepAfterCurrentTrack.value && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            _sleepAfterCurrentTrack.value = false
            completeSleepTimer()
            return
        }
        observeLikedState(mediaItem?.mediaId)
        maybeRecoverPlaybackError()
        maybeUpdateAudioEnhancement()
        maybeProcessRadio()
        scheduleNextTrackPreload()

        if (mediaItem == null) {
            bitmapProvider.clear()
            updateMediaSessionMetadata()
        } else {
            val artworkUri = mediaItem.mediaMetadata.artworkUri
            if (artworkUri == bitmapProvider.lastUri) {
                bitmapProvider.listener?.invoke(bitmapProvider.lastBitmap)
            }
            refreshCover(artworkUri)
            updateMediaSessionMetadata()
        }

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
            updateMediaSessionQueue(player.currentTimeline)
        }
        if (hasCompletedInitialQueueRestore) {
            maybeSavePlayerQueue()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady) {
            cancelLockscreenPlayerNotification()
            if (hasCompletedInitialQueueRestore) {
                schedulePauseQueueSave()
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying && !player.shouldBePlaying && hasCompletedInitialQueueRestore) {
            schedulePauseQueueSave()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
            player.currentMediaItem?.mediaId?.let { id ->
                playbackRetryController.reset(extractYouTubeVideoId(id) ?: id)
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val rawId = player.currentMediaItem?.mediaId ?: return
        val mediaId = extractYouTubeVideoId(rawId) ?: rawId
        val plan = playbackRetryController.nextPlanOrNull(mediaId, error) ?: return
        mediaSourceFactory.invalidatePreloadedStream(mediaId)
        retryJob?.cancel()
        retryJob = coroutineScope.launch(Dispatchers.Main) {
            delay(plan.delayMs)
            val currentId = player.currentMediaItem?.mediaId?.let { extractYouTubeVideoId(it) ?: it }
            if (currentId == mediaId && player.playerError != null) {
                player.prepare()
            }
        }
    }

    private fun scheduleNextTrackPreload() {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val nextItem = player.getMediaItemAt(nextIndex)
        val nextId = extractYouTubeVideoId(nextItem.mediaId) ?: return
        if (OfflineDownloadStore.isDownloaded(nextId) || isStreamFullyCached(cache, nextId)) return
        preloadJob?.cancel()
        preloadJob = coroutineScope.launch(Dispatchers.IO) {
            mediaSourceFactory.preloadAudioStream(nextId)
        }
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        maybeUpdateAudioEnhancement()
        if (::equalizerManager.isInitialized) {
            equalizerManager.attach(audioSessionId)
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (timeline.windowCount == 0) {
            suggestionsJob?.cancel()
            suggestionsJob = null
            suggestionsRequestId++
            _radioSuggestions.value = emptyList()
            _isLoadingSuggestions.value = false
            lastSuggestionsVideoId = null
            if (isAutoRadio) {
                radio = null
                isAutoRadio = false
                radioJob?.cancel()
                radioJob = null
            }
        }
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            updateMediaItemsCache(timeline)
            updateMediaSessionQueue(timeline)
            if (hasCompletedInitialQueueRestore) {
                scheduleDebouncedQueueSave()
            }
        }
    }

    private fun updateMediaItemsCache(timeline: Timeline) {
        val currentIds = HashSet<String>(timeline.windowCount * 2)
        for (index in 0 until timeline.windowCount) {
            val mediaItem = timeline.getWindow(index, Timeline.Window()).mediaItem
            mediaItemsById[mediaItem.mediaId] = mediaItem
            currentIds.add(mediaItem.mediaId)
            extractYouTubeVideoId(mediaItem.mediaId)?.let { normalizedId ->
                mediaItemsById[normalizedId] = mediaItem
                currentIds.add(normalizedId)
            }
        }
        for (key in mediaItemsById.keys) {
            if (key !in currentIds) {
                mediaItemsById.remove(key)
            }
        }
    }

    private fun updateMediaSessionQueue(timeline: Timeline) {
        val builder = MediaDescription.Builder()

        val currentMediaItemIndex = player.currentMediaItemIndex
        val lastIndex = timeline.windowCount - 1
        var startIndex = currentMediaItemIndex - 7
        var endIndex = currentMediaItemIndex + 7

        if (startIndex < 0) {
            endIndex -= startIndex
        }

        if (endIndex > lastIndex) {
            startIndex -= (endIndex - lastIndex)
            endIndex = lastIndex
        }

        startIndex = startIndex.coerceAtLeast(0)

        mediaSession.setQueue(
            List(endIndex - startIndex + 1) { index ->
                val mediaItem = timeline.getWindow(index + startIndex, Timeline.Window()).mediaItem
                MediaSession.QueueItem(
                    builder
                        .setMediaId(mediaItem.mediaId)
                        .setTitle(mediaItem.mediaMetadata.title)
                        .setSubtitle(mediaItem.mediaMetadata.artist)
                        .setIconUri(mediaItem.mediaMetadata.artworkUri)
                        .build(),
                    (index + startIndex).toLong()
                )
            }
        )
    }

    private fun maybeRecoverPlaybackError() {
        if (player.playerError != null) {
            player.prepare()
        }
    }

    private fun maybeProcessRadio() {
        val autoQueueEnabled = preferences.getBoolean(autoQueueRadioKey, false)
        if (radio == null && shouldTriggerAutoRadio(
                autoQueueEnabled = autoQueueEnabled,
                hasActiveRadio = false,
                isRadioJobActive = radioJob?.isActive == true || binder.isLoadingRadio,
                mediaItemCount = player.mediaItemCount,
                currentMediaItemIndex = player.currentMediaItemIndex
            )
        ) {
            val queuedIds = player.currentTimeline.mediaItems.map { it.mediaId }
            val seedId = selectAutoRadioSeedId(queuedIds, player.currentMediaItemIndex) ?: return
            radio = YouTubeRadio(
                videoId = seedId,
                initialSeenIds = queuedIds.toSet()
            )
            isAutoRadio = true
        }

        val currentRadio = radio ?: return
        if (radioJob?.isActive == true || binder.isLoadingRadio) return
        if (player.mediaItemCount > 0 && player.mediaItemCount - player.currentMediaItemIndex <= 3) {
            if (isAutoRadio) {
                currentRadio.seedSeenIds(player.currentTimeline.mediaItems.map { it.mediaId })
            }
            radioJob = coroutineScope.launch(Dispatchers.Main) {
                val items = currentRadio.process()
                if (radio === currentRadio && items.isNotEmpty()) {
                    player.addMediaItems(items)
                }
            }
        }
    }

    private fun schedulePauseQueueSave() {
        pauseSaveJob?.cancel()
        pauseSaveJob = coroutineScope.launch(Dispatchers.Main) {
            delay(200L)
            if (!isPlayerReleased && hasCompletedInitialQueueRestore) {
                maybeSavePlayerQueue()
            }
        }
    }

    private fun scheduleDebouncedQueueSave() {
        timelineSaveJob?.cancel()
        timelineSaveJob = coroutineScope.launch(Dispatchers.Main) {
            delay(500L)
            if (!isPlayerReleased && hasCompletedInitialQueueRestore) {
                maybeSavePlayerQueue()
            }
        }
    }

    private fun maybeSavePlayerQueue(forceSync: Boolean = false) {
        if (suppressQueueSaveForRestore ||
            !isPersistentQueueEnabled ||
            !::player.isInitialized ||
            isPlayerReleased
        ) return

        val mediaItems = player.currentTimeline.mediaItems
        if (mediaItems.isEmpty()) {
            // Never wipe a previously persisted queue before the initial restore finishes.
            if (!hasCompletedInitialQueueRestore) return
            persistQueueSnapshot(items = emptyList(), forceSync = forceSync)
            return
        }

        val mediaItemIndex = player.currentMediaItemIndex
        val safeIndex = if (mediaItemIndex in mediaItems.indices) mediaItemIndex else 0
        val mediaItemPosition = player.currentPosition.coerceAtLeast(0L)

        val windowStart = if (mediaItems.size <= MaxPersistedQueueItems) {
            0
        } else {
            (safeIndex - MaxPersistedQueueRadius)
                .coerceIn(0, mediaItems.size - MaxPersistedQueueItems)
        }
        val windowEnd = (windowStart + MaxPersistedQueueItems).coerceAtMost(mediaItems.size)
        val relativeIndex = safeIndex - windowStart

        val queuedMediaItems = mediaItems
            .subList(windowStart, windowEnd)
            .mapIndexed { offset, mediaItem ->
                QueuedMediaItem(
                    mediaItem = mediaItem,
                    position = if (offset == relativeIndex) mediaItemPosition else null
                )
            }

        persistQueueSnapshot(items = queuedMediaItems, forceSync = forceSync)
    }

    private fun persistQueueSnapshot(items: List<QueuedMediaItem>, forceSync: Boolean) {
        if (forceSync) {
            val latch = CountDownLatch(1)
            runCatching {
                DatabaseInitializer.Instance.queryExecutor.execute {
                    try {
                        if (suppressQueueSaveForRestore) return@execute
                        if (!databaseLock.tryLock()) {
                            Log.w(TAG, "Skipping sync queue save because databaseLock is busy")
                            return@execute
                        }
                        try {
                            Database.replaceQueue(items)
                        } finally {
                            databaseLock.unlock()
                        }
                    } catch (error: Throwable) {
                        Log.w(TAG, "Failed while persisting queue synchronously", error)
                    } finally {
                        latch.countDown()
                    }
                }
                val completed = latch.await(SyncSaveTimeoutMs, TimeUnit.MILLISECONDS)
                if (!completed) {
                    Log.w(TAG, "Timed out after ${SyncSaveTimeoutMs}ms while persisting queue synchronously")
                }
            }.onFailure { error ->
                Log.w(TAG, "Failed to await synchronous queue persistence", error)
            }
        } else {
            query {
                if (!suppressQueueSaveForRestore) {
                    Database.replaceQueue(items)
                }
            }
        }
    }

    private fun finishInitialQueueRestoreAndDispatchPendingWidget() {
        hasCompletedInitialQueueRestore = true
        val pendingAction = pendingWidgetCommand
        pendingWidgetCommand = null
        if (pendingAction != null && !isPlayerReleased) {
            if (isNotificationStarted) {
                notification()?.let { notification ->
                    hasPostedNotification = true
                    notificationManager?.notify(NotificationId, notification)
                }
            }
            handleWidgetPlaybackCommand(pendingAction)
        }
    }

    private fun maybeRestorePlayerQueue() {
        if (!isPersistentQueueEnabled) {
            finishInitialQueueRestoreAndDispatchPendingWidget()
            return
        }

        query {
            val validEntries = try {
                Database.queue().mapNotNull { entry ->
                    entry.mediaItem?.let { item -> item to entry.position }
                }
            } catch (error: Throwable) {
                Log.w(TAG, "Failed to read persisted queue", error)
                coroutineScope.launch(Dispatchers.Main) {
                    if (!isPlayerReleased) {
                        finishInitialQueueRestoreAndDispatchPendingWidget()
                    }
                }
                return@query
            }

            if (validEntries.isEmpty()) {
                coroutineScope.launch(Dispatchers.Main) {
                    if (!isPlayerReleased) {
                        finishInitialQueueRestoreAndDispatchPendingWidget()
                    }
                }
                return@query
            }

            val index = validEntries.indexOfFirst { it.second != null }.coerceAtLeast(0)
            val restorePosition = validEntries[index].second ?: C.TIME_UNSET
            val restoredItems = validEntries.map { (item, _) ->
                val normalizedId = extractYouTubeVideoId(item.mediaId) ?: item.mediaId
                val updatedExtras = Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply {
                    putBoolean("isFromPersistentQueue", true)
                }
                item.buildUpon()
                    .setUri(normalizedId)
                    .setCustomCacheKey(normalizedId)
                    .setMediaMetadata(
                        item.mediaMetadata.buildUpon()
                            .setExtras(updatedExtras)
                            .build()
                    )
                    .build()
            }

            coroutineScope.launch(Dispatchers.Main) {
                if (isPlayerReleased) return@launch
                try {
                    if (player.mediaItemCount == 0) {
                        restoredItems.forEach {
                            mediaItemsById[it.mediaId] = it
                            extractYouTubeVideoId(it.mediaId)?.let { normalizedId ->
                                mediaItemsById[normalizedId] = it
                            }
                        }
                        player.playWhenReady = false
                        player.setMediaItems(
                            restoredItems,
                            index,
                            restorePosition
                        )
                        player.prepare()
                        updateHomeWidget(forcePaused = true)
                    }
                } finally {
                    finishInitialQueueRestoreAndDispatchPendingWidget()
                }
            }
        }
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        return runCatching {
            startForegroundService(this@PlayerService, intent<PlayerService>())
            startForeground(NotificationId, notification)
        }.onSuccess {
            isNotificationStarted = true
            hasPostedNotification = true
        }.onFailure { error ->
            isNotificationStarted = false
            Log.w(TAG, "Unable to start foreground service; falling back to notification", error)
            notificationManager?.notify(NotificationId, notification)
            hasPostedNotification = true
        }.isSuccess
    }

    private fun applyPlaybackParameters() {
        val speed = clampPlaybackSpeed(preferences.getFloat(playbackSpeedKey, DEFAULT_PLAYBACK_SPEED))
        val pitch = clampPlaybackPitch(preferences.getFloat(playbackPitchKey, DEFAULT_PLAYBACK_PITCH))
        player.playbackParameters = PlaybackParameters(speed, pitch)
    }

    private fun releaseLoudnessEnhancer() {
        try {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        } catch (_: Throwable) {
        }
        loudnessEnhancer = null
        loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun applyLoudnessGain(gainMb: Int) {
        try {
            loudnessEnhancer?.setTargetGain(gainMb)
            loudnessEnhancer?.enabled = true
        } catch (_: Throwable) {
        }
    }

    private fun maybeUpdateAudioEnhancement() {
        val normEnabled = preferences.getBoolean(volumeNormalizationKey, false)
        val boostMb = clampVolumeBoostMb(preferences.getInt(volumeBoostKey, 0))

        volumeNormalizationJob?.cancel()
        volumeNormalizationJob = null

        if (!shouldEnableLoudnessEnhancer(normEnabled, boostMb)) {
            releaseLoudnessEnhancer()
            player.volume = 1f
            return
        }

        val sessionId = player.audioSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) {
            releaseLoudnessEnhancer()
            return
        }
        if (::equalizerManager.isInitialized) {
            equalizerManager.attach(sessionId)
        }

        if (loudnessEnhancer == null || loudnessEnhancerSessionId != sessionId) {
            releaseLoudnessEnhancer()
            loudnessEnhancer = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
            loudnessEnhancerSessionId = if (loudnessEnhancer != null) sessionId else C.AUDIO_SESSION_ID_UNSET
        }

        applyLoudnessGain(computeCombinedTargetGainMb(normEnabled, null, boostMb))

        if (normEnabled) {
            player.currentMediaItem?.mediaId?.let { songId ->
                volumeNormalizationJob = coroutineScope.launch(Dispatchers.Main) {
                    Database.loudnessDb(songId).cancellable().collectLatest { loudnessDb ->
                        applyLoudnessGain(computeCombinedTargetGainMb(true, loudnessDb, boostMb))
                    }
                }
            }
        }
    }

    private fun observeLikedState(mediaId: String?) {
        likedStateJob?.cancel()
        likedStateJob = null

        val wasLiked = currentMediaLiked
        currentMediaLiked = false

        if (mediaId == null) {
            if (wasLiked) {
                updatePlaybackState()
                refreshNotification()
            }
            return
        }

        if (wasLiked) {
            updatePlaybackState()
            refreshNotification()
        }

        likedStateJob = coroutineScope.launch(Dispatchers.Main) {
            Database.likedAt(mediaId).cancellable().collectLatest { likedAt ->
                val isLiked = likedAt != null
                if (currentMediaLiked != isLiked) {
                    currentMediaLiked = isLiked
                    updatePlaybackState()
                    refreshNotification()
                }
            }
        }
    }

    private fun toggleCurrentTrackLike() {
        val mediaItem = player.currentMediaItem ?: return
        val targetLikedAt = if (currentMediaLiked) null else System.currentTimeMillis()
        query {
            if (Database.like(mediaItem.mediaId, targetLikedAt) == 0 &&
                mediaItem.mediaMetadata.title != null
            ) {
                Database.insert(mediaItem, Song::toggleLike)
            }
        }
    }

    private fun toggleTrackLoop() {
        val nextValue = !preferences.getBoolean(trackLoopEnabledKey, false)
        preferences.edit {
            putBoolean(trackLoopEnabledKey, nextValue)
        }
    }

    private fun updatePlaybackState() {
        if (!::mediaSession.isInitialized) return

        val isTrackLoopEnabled = player.repeatMode == Player.REPEAT_MODE_ONE
        val likeAction = PlaybackState.CustomAction.Builder(
            ACTION_TOGGLE_LIKE,
            if (currentMediaLiked) "Unlike" else "Like",
            if (currentMediaLiked) R.drawable.heart else R.drawable.heart_outline
        ).build()

        val loopAction = PlaybackState.CustomAction.Builder(
            ACTION_TOGGLE_LOOP,
            if (isTrackLoopEnabled) "Looping track" else "Loop track",
            if (isTrackLoopEnabled) R.drawable.repeat_one_on else R.drawable.infinite
        ).build()

        val playbackState = PlaybackState.Builder()
            .setActions(SESSION_ACTIONS)
            .setState(
                player.androidPlaybackState,
                player.currentPosition,
                effectiveSessionPlaybackSpeed(player.isPlaying, player.playbackParameters.speed)
            )
            .setBufferedPosition(player.bufferedPosition)
            .addCustomAction(likeAction)
            .addCustomAction(loopAction)
            .build()

        mediaSession.setPlaybackState(playbackState)
    }

    private fun updateMediaSessionMetadata() {
        if (!::mediaSession.isInitialized) return

        val mediaItem = player.currentMediaItem
        if (mediaItem == null) {
            mediaSession.setMetadata(null)
            return
        }

        val mediaMetadata = player.mediaMetadata
        val itemMetadata = mediaItem.mediaMetadata
        val title = (mediaMetadata.title ?: itemMetadata.title)?.toString().orEmpty()
        val artist = (mediaMetadata.artist ?: itemMetadata.artist)?.toString()
        val album = (mediaMetadata.albumTitle ?: itemMetadata.albumTitle)?.toString()
        val durationMs = sanitizeMediaDuration(player.duration)

        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaItem.mediaId)
            .putText(
                MediaMetadata.METADATA_KEY_TITLE,
                if (isAtLeastAndroid13 && player.currentMediaItemIndex == 0 && title.isNotEmpty()) {
                    "$title "
                } else {
                    title
                }
            )
            .putText(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putText(MediaMetadata.METADATA_KEY_ALBUM, album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)

        if (isAtLeastAndroid13 || isShowingThumbnailInLockscreen) {
            val bitmap = bitmapProvider.bitmap
            val artworkUri = (mediaMetadata.artworkUri ?: itemMetadata.artworkUri)
                ?.thumbnail(bitmapProvider.size)
                ?.toString()

            builder
                .putBitmap(MediaMetadata.METADATA_KEY_ART, bitmap)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap)
                .putString(MediaMetadata.METADATA_KEY_ART_URI, artworkUri)
        }

        mediaSession.setMetadata(builder.build())
    }

    private fun refreshCover(artworkUri: Uri?) {
        bitmapProvider.load(artworkUri) {
            maybeShowSongCoverInLockScreen()
            refreshNotification()
            if (!isPlayerReleased) {
                updateHomeWidget(forceArtworkUpdate = true)
            }
        }
    }

    private fun refreshNotification() {
        if (!hasPostedNotification || player.currentMediaItem == null) return
        notification()?.let { notificationManager?.notify(NotificationId, it) }
    }

    private fun updateScreenOffReceiver() {
        val enabled = preferences.getBoolean(fullScreenLockscreenPlayerKey, true)
        if (enabled) {
            if (screenOffReceiver == null) {
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        when (intent.action) {
                            Intent.ACTION_SCREEN_OFF -> {
                                PipLockscreenCoordinator.notifyLockStateChanged()
                                sendBroadcast(
                                    Intent(ACTION_SCREEN_LOCK_SUPPRESS_PIP).setPackage(context.packageName)
                                )
                                if (player.shouldBePlaying && player.currentMediaItem != null) {
                                    launchLockscreenPlayer(context, fromScreenOn = false)
                                } else {
                                    lockscreenLaunchMissedOnScreenOff = false
                                    cancelLockscreenPlayerNotification()
                                    PipLockscreenCoordinator.clearLockscreenLaunchPending()
                                }
                            }

                            Intent.ACTION_SCREEN_ON -> {
                                val keyguardManager = getSystemService<KeyguardManager>()
                                val isLocked = keyguardManager?.isKeyguardLocked == true
                                if (lockscreenLaunchMissedOnScreenOff &&
                                    isLocked &&
                                    player.shouldBePlaying &&
                                    player.currentMediaItem != null
                                ) {
                                    launchLockscreenPlayer(context, fromScreenOn = true)
                                } else if (!isLocked || !player.shouldBePlaying || player.currentMediaItem == null) {
                                    lockscreenLaunchMissedOnScreenOff = false
                                    cancelLockscreenPlayerNotification()
                                    if (!isLocked) {
                                        PipLockscreenCoordinator.clearLockscreenLaunchPending()
                                    }
                                }
                            }
                        }
                    }
                }
                ContextCompat.registerReceiver(
                    this,
                    receiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_SCREEN_ON)
                    },
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                screenOffReceiver = receiver
            }
        } else {
            unregisterScreenOffReceiver()
        }
    }

    private fun launchLockscreenPlayer(context: Context, fromScreenOn: Boolean) {
        val lockscreenIntent = Intent(context, LockscreenPlayerActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            )
            putExtra(LockscreenPlayerActivity.EXTRA_FROM_SCREEN_ON, fromScreenOn)
        }

        // Path A (reliable): Direct startActivity on API < 29 or with overlay permission.
        val reliable = canStartLockscreenReliably()
        if (reliable) {
            PipLockscreenCoordinator.markLockscreenLaunchPending()
            try {
                context.startActivity(lockscreenIntent)
                lockscreenLaunchMissedOnScreenOff = false
                cancelLockscreenPlayerNotification()
                return
            } catch (error: Throwable) {
                Log.w(TAG, "Direct lockscreen player launch failed; trying full-screen intent", error)
            }
        }

        // Path A (best-effort): Attempt startActivity while foreground, but DO NOT return early
        // or cancel the FSI notification—Android 10-16 BAL can silently drop the launch on screen-off.
        val fgAttempt = !reliable && canStartLockscreenForegroundAttempt()
        var directAttemptDispatched = false
        if (fgAttempt) {
            PipLockscreenCoordinator.markLockscreenLaunchPending()
            try {
                context.startActivity(lockscreenIntent)
                directAttemptDispatched = true
            } catch (error: Throwable) {
                Log.w(TAG, "Best-effort foreground lockscreen launch failed; trying full-screen intent", error)
            }
        }

        // Path B: High-importance full-screen intent notification (channel itself has no sound/lights/vibration).
        val manager = notificationManager
        val fsi = canUseFullScreenIntent()
        val notifEnabled = manager?.areNotificationsEnabled() == true
        val channelHigh = manager != null && isLockscreenChannelHighImportance(manager)
        if (fsi && manager != null && notifEnabled && channelHigh) {
            if (!fromScreenOn) {
                manager.cancel(LockscreenPlayerNotificationId)
            }

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (isAtLeastAndroid6) PendingIntent.FLAG_IMMUTABLE else 0
            val pendingIntent = PendingIntent.getActivity(
                this,
                LockscreenPlayerNotificationId,
                lockscreenIntent,
                flags
            )
            val title = (player.mediaMetadata.title ?: player.currentMediaItem?.mediaMetadata?.title)
                ?.toString()
                ?.takeIf { it.isNotBlank() }
                ?: "Now playing"
            val artist = (player.mediaMetadata.artist ?: player.currentMediaItem?.mediaMetadata?.artist)
                ?.toString()

            val fullScreenNotification = NotificationCompat.Builder(
                applicationContext,
                LockscreenPlayerNotificationChannelId
            )
                .setSmallIcon(R.drawable.app_icon)
                .setContentTitle(title)
                .setContentText(artist)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(false)
                .setAutoCancel(true)
                .setOngoing(false)
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true)
                .build()

            val posted = runCatching {
                PipLockscreenCoordinator.markLockscreenLaunchPending()
                manager.notify(LockscreenPlayerNotificationId, fullScreenNotification)
            }.onFailure { error ->
                Log.w(TAG, "Unable to post full-screen intent lockscreen notification", error)
            }.isSuccess

            if (posted) {
                lockscreenLaunchMissedOnScreenOff = false
                return
            }
        }

        if (!directAttemptDispatched) {
            PipLockscreenCoordinator.clearLockscreenLaunchPending()
        }
        lockscreenLaunchMissedOnScreenOff = !fromScreenOn
        Log.w(
            TAG,
            "Unable to launch lockscreen player reliably (reliable=$reliable, fgAttempt=$fgAttempt, fsi=$fsi, notifEnabled=$notifEnabled, channelHigh=$channelHigh, fromScreenOn=$fromScreenOn)"
        )
    }

    private fun cancelLockscreenPlayerNotification() {
        notificationManager?.cancel(LockscreenPlayerNotificationId)
    }

    private fun unregisterScreenOffReceiver() {
        lockscreenLaunchMissedOnScreenOff = false
        cancelLockscreenPlayerNotification()
        if (screenOffReceiver != null) {
            PipLockscreenCoordinator.clearLockscreenLaunchPending()
        }
        screenOffReceiver?.let { receiver ->
            try {
                unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
            screenOffReceiver = null
        }
    }

    private fun canStartLockscreenReliably(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return Settings.canDrawOverlays(this)
    }

    private fun canStartLockscreenForegroundAttempt(): Boolean {
        val activityManager = getSystemService<ActivityManager>() ?: return false
        val appProcess = activityManager.runningAppProcesses
            ?.firstOrNull { it.pid == Process.myPid() }
            ?: return false
        return appProcess.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun isLockscreenChannelHighImportance(manager: NotificationManager): Boolean {
        if (!isAtLeastAndroid8) return true
        return manager.getNotificationChannel(LockscreenPlayerNotificationChannelId)
            ?.let { it.importance >= NotificationManager.IMPORTANCE_HIGH }
            ?: true
    }

    private fun canUseFullScreenIntent(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return notificationManager?.canUseFullScreenIntent() == true
    }

    private fun maybeShowSongCoverInLockScreen() {
        updateMediaSessionMetadata()
    }

    @SuppressLint("NewApi")
    private fun maybeResumePlaybackWhenDeviceConnected() {
        if (!isAtLeastAndroid6) return

        unregisterAudioDeviceCallback()

        if (preferences.getBoolean(resumePlaybackWhenDeviceConnectedKey, false)) {
            if (audioManager == null) {
                audioManager = getSystemService(AUDIO_SERVICE) as AudioManager?
            }

            val callback = object : AudioDeviceCallback() {
                private fun canPlayMusic(audioDeviceInfo: AudioDeviceInfo): Boolean {
                    if (!audioDeviceInfo.isSink) return false

                    return audioDeviceInfo.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }

                override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                    if (!isPlayerReleased && !player.isPlaying && addedDevices.any(::canPlayMusic)) {
                        player.play()
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = Unit
            }

            audioDeviceCallback = callback
            audioManager?.registerAudioDeviceCallback(callback, handler)
        }
    }

    @SuppressLint("NewApi")
    private fun unregisterAudioDeviceCallback() {
        if (!isAtLeastAndroid6) return
        audioDeviceCallback?.let { callback ->
            audioManager?.unregisterAudioDeviceCallback(callback)
            audioDeviceCallback = null
        }
    }

    private fun sendOpenEqualizerIntent() {
        if (::equalizerManager.isInitialized && equalizerManager.state.value.enabled) return
        val sessionId = player.audioSessionId
        if (sessionId <= 0) return
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
        )
    }

    private fun sendCloseEqualizerIntent() {
        val sessionId = player.audioSessionId
        if (sessionId <= 0) return
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            }
        )
    }

    private val Player.androidPlaybackState: Int
        get() = when (playbackState) {
            Player.STATE_BUFFERING -> if (playWhenReady) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PAUSED
            Player.STATE_READY -> if (playWhenReady) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            Player.STATE_ENDED -> PlaybackState.STATE_STOPPED
            Player.STATE_IDLE -> PlaybackState.STATE_NONE
            else -> PlaybackState.STATE_NONE
        }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_METADATA_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_TIMELINE_CHANGED
            )
        ) {
            updateMediaSessionMetadata()
        }

        updatePlaybackState()

        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_MEDIA_METADATA_CHANGED
            )
        ) {
            val notification = notification()

            if (notification == null) {
                isNotificationStarted = false
                hasPostedNotification = false
                makeInvincible(false)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                sendCloseEqualizerIntent()
                notificationManager?.cancel(NotificationId)
                updateHomeWidget()
                return
            }

            if (player.shouldBePlaying && !isNotificationStarted) {
                startForegroundSafely(notification)
                makeInvincible(false)
                sendOpenEqualizerIntent()
            } else {
                if (!player.shouldBePlaying) {
                    isNotificationStarted = false
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    makeInvincible(true)
                    sendCloseEqualizerIntent()
                }
                hasPostedNotification = true
                notificationManager?.notify(NotificationId, notification)
            }
            updateHomeWidget()
        }
    }

    private fun updateHomeWidget(
        forcePaused: Boolean = false,
        forceArtworkUpdate: Boolean = false
    ) {
        if (!::player.isInitialized || isPlayerReleased) return
        val item = player.currentMediaItem
        if (item == null) {
            val shouldUpdateArtwork = lastWidgetArtworkUri != null || forceArtworkUpdate
            lastWidgetArtworkUri = null
            ViMusicWidgetProvider.updateAllWidgets(
                context = this,
                state = WidgetState.empty(),
                artworkBitmap = null,
                updateArtwork = shouldUpdateArtwork
            )
            return
        }

        val rawState = WidgetState.fromTrack(
            mediaId = item.mediaId,
            title = (player.mediaMetadata.title ?: item.mediaMetadata.title)?.toString(),
            artist = (player.mediaMetadata.artist ?: item.mediaMetadata.artist)?.toString(),
            isPlaying = player.shouldBePlaying
        )
        val state = if (forcePaused) rawState.asPaused() else rawState
        val artworkUri = player.mediaMetadata.artworkUri ?: item.mediaMetadata.artworkUri
        val shouldUpdateArtwork = forceArtworkUpdate || artworkUri != lastWidgetArtworkUri
        lastWidgetArtworkUri = artworkUri
        ViMusicWidgetProvider.updateAllWidgets(
            context = this,
            state = state,
            artworkBitmap = bitmapProvider.lastBitmap,
            updateArtwork = shouldUpdateArtwork
        )
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (key == null) return
        when (key) {
            persistentQueueKey -> {
                isPersistentQueueEnabled =
                    sharedPreferences.getBoolean(key, isPersistentQueueEnabled)
                if (isPersistentQueueEnabled && hasCompletedInitialQueueRestore && !isPlayerReleased) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (!isPlayerReleased) {
                            maybeSavePlayerQueue()
                        }
                    }
                }
            }

            volumeNormalizationKey, volumeBoostKey -> maybeUpdateAudioEnhancement()

            InAppEqualizerManager.KEY_ENABLED -> {
                val eqEnabled = sharedPreferences.getBoolean(key, false)
                coroutineScope.launch(Dispatchers.Main) {
                    if (eqEnabled) {
                        sendCloseEqualizerIntent()
                    } else if (player.isPlaying) {
                        sendOpenEqualizerIntent()
                    }
                }
            }

            playbackSpeedKey, playbackPitchKey -> applyPlaybackParameters()

            autoQueueRadioKey -> {
                val enabled = sharedPreferences.getBoolean(key, false)
                coroutineScope.launch(Dispatchers.Main) {
                    if (enabled) {
                        maybeProcessRadio()
                    } else if (isAutoRadio) {
                        radio = null
                        isAutoRadio = false
                        radioJob?.cancel()
                        radioJob = null
                    }
                }
            }

            resumePlaybackWhenDeviceConnectedKey -> maybeResumePlaybackWhenDeviceConnected()

            isInvincibilityEnabledKey -> isInvincibilityEnabled =
                sharedPreferences.getBoolean(key, isInvincibilityEnabled)

            skipSilenceKey -> player.skipSilenceEnabled = sharedPreferences.getBoolean(key, false)
            isShowingThumbnailInLockscreenKey -> {
                isShowingThumbnailInLockscreen = sharedPreferences.getBoolean(key, true)
                maybeShowSongCoverInLockScreen()
            }

            fullScreenLockscreenPlayerKey -> updateScreenOffReceiver()

            trackLoopEnabledKey, queueLoopEnabledKey -> {
                player.repeatMode = when {
                    preferences.getBoolean(trackLoopEnabledKey, false) -> Player.REPEAT_MODE_ONE
                    preferences.getBoolean(queueLoopEnabledKey, true) -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            }

            wifiAudioQualityKey, mobileAudioQualityKey, preferredAudioCodecKey -> {
                if (::mediaSourceFactory.isInitialized) {
                    mediaSourceFactory.clearPreloadedStreams()
                }
                coroutineScope.launch(Dispatchers.Main) {
                    if (!isPlayerReleased) {
                        scheduleNextTrackPreload()
                    }
                }
            }
        }
    }

    override fun notification(): Notification? {
        if (player.currentMediaItem == null) return null

        val playIntent = Action.play.pendingIntent(this)
        val pauseIntent = Action.pause.pendingIntent(this)
        val nextIntent = Action.next.pendingIntent(this)
        val prevIntent = Action.previous.pendingIntent(this)
        val toggleLikeIntent = Action.toggleLike.pendingIntent(this)
        val toggleLoopIntent = Action.toggleLoop.pendingIntent(this)

        val mediaMetadata = player.mediaMetadata
        val isTrackLoopEnabled = player.repeatMode == Player.REPEAT_MODE_ONE

        val builder = if (isAtLeastAndroid8) {
            Notification.Builder(applicationContext, NotificationChannelId)
        } else {
            Notification.Builder(applicationContext)
        }
            .setContentTitle(mediaMetadata.title)
            .setContentText(mediaMetadata.artist)
            .setSubText(player.playerError?.message)
            .setLargeIcon(bitmapProvider.bitmap)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSmallIcon(player.playerError?.let { R.drawable.alert_circle }
                ?: R.drawable.app_icon)
            .setOngoing(false)
            .setContentIntent(activityPendingIntent<MainActivity>(
                flags = PendingIntent.FLAG_UPDATE_CURRENT
            ) {
                putExtra("expandPlayerBottomSheet", true)
            })
            .setDeleteIntent(broadCastPendingIntent<NotificationDismissReceiver>())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setStyle(
                Notification.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
                    .setMediaSession(mediaSession.sessionToken)
            )
            .addAction(R.drawable.play_skip_back, "Skip back", prevIntent)
            .addAction(
                if (player.shouldBePlaying) R.drawable.pause else R.drawable.play,
                if (player.shouldBePlaying) "Pause" else "Play",
                if (player.shouldBePlaying) pauseIntent else playIntent
            )
            .addAction(R.drawable.play_skip_forward, "Skip forward", nextIntent)
            .addAction(
                if (currentMediaLiked) R.drawable.heart else R.drawable.heart_outline,
                if (currentMediaLiked) "Unlike" else "Like",
                toggleLikeIntent
            )
            .addAction(
                if (isTrackLoopEnabled) R.drawable.repeat_one_on else R.drawable.infinite,
                if (isTrackLoopEnabled) "Looping track" else "Loop track",
                toggleLoopIntent
            )

        return builder.build()
    }

    private fun createNotificationChannel() {
        notificationManager = getSystemService()

        if (!isAtLeastAndroid8) return

        notificationManager?.run {
            if (getNotificationChannel(NotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        NotificationChannelId,
                        "Now playing",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }

            if (getNotificationChannel(SleepTimerNotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        SleepTimerNotificationChannelId,
                        "Sleep timer",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }

            if (getNotificationChannel(LockscreenPlayerNotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        LockscreenPlayerNotificationChannelId,
                        "Lockscreen player",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                )
            }
        }
    }

    private fun handleResolvedStream(mediaId: String, result: NewPipeAudioResult) {
        val audioStream = result.audioStream
        val videoStream = result.videoStream
        val itag = audioStream?.itag ?: videoStream?.itag
        val mimeType = audioStream?.format?.mimeType
            ?: videoStream?.format?.mimeType
            ?: if (videoStream != null) "video/mp4" else "audio/webm"
        val bitrate = (audioStream?.averageBitrate?.takeIf { it > 0 }
            ?: audioStream?.bitrate?.takeIf { it > 0 }
            ?: videoStream?.bitrate?.takeIf { it > 0 })?.toLong()
        val contentLength = audioStream?.itagItem?.contentLength?.takeIf { it > 0 }
        val approxDurationMs = audioStream?.itagItem?.approxDurationMs?.takeIf { it > 0 }
            ?: (result.streamInfo.duration * 1000L).takeIf { it > 0 }
        val mediaItem = mediaItemsById[mediaId]

        query {
            try {
                Database.upsertFormatMetadata(
                    songId = mediaId,
                    itag = itag,
                    mimeType = mimeType,
                    bitrate = bitrate,
                    contentLength = contentLength,
                    loudnessDb = null,
                    mediaItem = mediaItem,
                    lastModified = null
                )
                val hasDuration = mediaItem?.mediaMetadata?.extras?.getString("durationText") != null
                if (!hasDuration && approxDurationMs != null) {
                    val durationText = DateUtils.formatElapsedTime(approxDurationMs / 1000L).removePrefix("0")
                    Database.updateDurationText(mediaId, durationText)
                }
            } catch (_: SQLException) {
            }
        }

        if (refreshedMetadataIds.add(mediaId)) {
            coroutineScope.launch(Dispatchers.IO) {
                val response = runCatching {
                    Innertube.player(PlayerBody(videoId = mediaId))?.getOrNull()
                }.getOrNull() ?: return@launch

                val canonicalResponseId = response.videoDetails?.videoId
                    ?.let { extractYouTubeVideoId(it) ?: it }
                if (canonicalResponseId != null && canonicalResponseId != mediaId) return@launch

                val loudnessDb = response.playerConfig?.audioConfig?.normalizedLoudnessDb
                val matchingFormat = itag?.let { targetItag ->
                    response.streamingData?.adaptiveFormats?.findLast { it.itag == targetItag }
                } ?: response.streamingData?.highestQualityFormat

                if (loudnessDb != null || matchingFormat != null) {
                    query {
                        try {
                            Database.upsertFormatMetadata(
                                songId = mediaId,
                                itag = null,
                                mimeType = null,
                                bitrate = null,
                                contentLength = matchingFormat?.contentLength,
                                loudnessDb = loudnessDb,
                                mediaItem = mediaItem,
                                lastModified = matchingFormat?.lastModified
                            )
                        } catch (_: SQLException) {
                        }
                    }
                }
            }
        }
    }

    private fun createRendersFactory(): RenderersFactory {
        val audioSink = DefaultAudioSink.Builder(this)
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(false)
            .setAudioProcessorChain(
                DefaultAudioProcessorChain(
                    emptyArray(),
                    SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                    SonicAudioProcessor()
                )
            )
            .build()

        return RenderersFactory { handler: Handler?, _, audioListener: AudioRendererEventListener?, _, _ ->
            arrayOf(
                MediaCodecAudioRenderer(
                    this,
                    MediaCodecSelector.DEFAULT,
                    handler,
                    audioListener,
                    audioSink
                )
            )
        }
    }

    inner class Binder : AndroidBinder() {
        val player: ExoPlayer
            get() = this@PlayerService.player

        val cache: Cache
            get() = this@PlayerService.cache

        val mediaSession
            get() = this@PlayerService.mediaSession

        val equalizerManager: InAppEqualizerManager?
            get() = if (this@PlayerService::equalizerManager.isInitialized) this@PlayerService.equalizerManager else null

        val sleepTimerMillisLeft: StateFlow<Long?>?
            get() = timerJob?.millisLeft

        val sleepAfterCurrentTrack: StateFlow<Boolean>
            get() = _sleepAfterCurrentTrack.asStateFlow()

        private var radioJob: Job? = null

        var isLoadingRadio by mutableStateOf(false)
            private set

        val radioSuggestions: StateFlow<List<MediaItem>>
            get() = _radioSuggestions.asStateFlow()

        val isLoadingSuggestions: StateFlow<Boolean>
            get() = _isLoadingSuggestions.asStateFlow()

        fun fetchRadioSuggestions(videoId: String, forceRefresh: Boolean = false) {
            if (videoId.isBlank()) {
                suggestionsJob?.cancel()
                suggestionsJob = null
                suggestionsRequestId++
                _radioSuggestions.value = emptyList()
                _isLoadingSuggestions.value = false
                lastSuggestionsVideoId = null
                return
            }

            if (!forceRefresh && lastSuggestionsVideoId == videoId &&
                (_radioSuggestions.value.isNotEmpty() || suggestionsJob?.isActive == true)
            ) {
                return
            }

            val isNewVideo = lastSuggestionsVideoId != videoId
            lastSuggestionsVideoId = videoId
            val requestId = ++suggestionsRequestId
            suggestionsJob?.cancel()
            if (isNewVideo) {
                _radioSuggestions.value = emptyList()
            }
            _isLoadingSuggestions.value = true

            suggestionsJob = coroutineScope.launch(Dispatchers.Main) {
                try {
                    val items = withContext(Dispatchers.IO) {
                        Innertube.nextPage(NextBody(videoId = videoId))
                            ?.getOrNull()
                            ?.itemsPage
                            ?.items
                    }
                    if (requestId != suggestionsRequestId) return@launch
                    val queuedIds = player.currentTimeline.mediaItems.mapTo(HashSet()) { it.mediaId }
                    val filtered = filterUniqueSongItems(
                        items = items,
                        currentId = videoId,
                        queuedIds = queuedIds
                    ).map(Innertube.SongItem::asMediaItem)
                    _radioSuggestions.value = filtered
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Ignore network failures cleanly
                } finally {
                    if (requestId == suggestionsRequestId) {
                        _isLoadingSuggestions.value = false
                    }
                }
            }
        }

        fun removeSuggestion(mediaId: String) {
            _radioSuggestions.value = _radioSuggestions.value.filterNot { it.mediaId == mediaId }
        }

        fun clearSuggestions() {
            suggestionsJob?.cancel()
            suggestionsJob = null
            suggestionsRequestId++
            _isLoadingSuggestions.value = false
            _radioSuggestions.value = emptyList()
        }

        fun setBitmapListener(listener: ((Bitmap?) -> Unit)?) {
            bitmapProvider.listener = listener
        }

        fun startSleepTimer(delayMillis: Long) {
            _sleepAfterCurrentTrack.value = false
            timerJob?.cancel()

            timerJob = coroutineScope.timer(delayMillis) {
                handler.post {
                    timerJob = null
                    completeSleepTimer()
                }
            }
        }

        fun startSleepAfterCurrentTrack() {
            timerJob?.cancel()
            timerJob = null
            _sleepAfterCurrentTrack.value = true
        }

        fun cancelSleepTimer() {
            timerJob?.cancel()
            timerJob = null
            _sleepAfterCurrentTrack.value = false
        }

        fun setupRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = true)

        fun playRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = false)

        private fun startRadio(endpoint: NavigationEndpoint.Endpoint.Watch?, justAdd: Boolean) {
            this@PlayerService.radioJob?.cancel()
            this@PlayerService.radioJob = null
            radioJob?.cancel()
            radio = null
            isAutoRadio = false
            YouTubeRadio(
                endpoint?.videoId,
                endpoint?.playlistId,
                endpoint?.playlistSetVideoId,
                endpoint?.params
            ).let {
                isLoadingRadio = true
                radioJob = coroutineScope.launch(Dispatchers.Main) {
                    try {
                        if (justAdd) {
                            val currentId = player.currentMediaItem?.mediaId?.takeIf { id -> id.isNotBlank() }
                            val queuedIds = buildSet {
                                currentId?.let(::add)
                                player.currentTimeline.mediaItems.forEach { item ->
                                    if (item.mediaId.isNotBlank()) add(item.mediaId)
                                }
                            }
                            it.seedSeenIds(queuedIds)
                            val items = it.process()
                            val filtered = if (currentId != null && items.firstOrNull()?.mediaId == currentId) {
                                items.drop(1)
                            } else {
                                items
                            }
                            if (filtered.isNotEmpty()) {
                                player.addMediaItems(filtered)
                            }
                        } else {
                            player.forcePlayFromBeginning(it.process())
                        }
                        radio = it
                    } finally {
                        if (radioJob === coroutineContext[Job]) {
                            isLoadingRadio = false
                        }
                    }
                }
            }
        }

        fun stopRadio() {
            isLoadingRadio = false
            isAutoRadio = false
            this@PlayerService.radioJob?.cancel()
            this@PlayerService.radioJob = null
            radioJob?.cancel()
            radioJob = null
            radio = null
        }
    }

    private fun completeSleepTimer() {
        val sleepNotification = NotificationCompat
            .Builder(this@PlayerService, SleepTimerNotificationChannelId)
            .setContentTitle("Sleep timer ended")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setSmallIcon(R.drawable.app_icon)
            .build()

        notificationManager?.notify(SleepTimerNotificationId, sleepNotification)

        if (!isPlayerReleased) {
            maybeSavePlayerQueue()
            player.pause()
            isNotificationStarted = false
            makeInvincible(false)
            ServiceCompat.stopForeground(this@PlayerService, ServiceCompat.STOP_FOREGROUND_DETACH)
            sendCloseEqualizerIntent()
            refreshNotification()
        }

        if (activeBoundClients == 0 && !player.shouldBePlaying) {
            stopSelf()
        }
    }

    private inner class SessionCallback(private val player: Player) : MediaSession.Callback() {
        override fun onPlay() = player.play()
        override fun onPause() = player.pause()
        override fun onSkipToPrevious() = runCatching(player::forceSeekToPrevious).let { }
        override fun onSkipToNext() = runCatching(player::forceSeekToNext).let { }
        override fun onSeekTo(pos: Long) = player.seekTo(pos)
        override fun onStop() = player.pause()
        override fun onRewind() = player.seekToDefaultPosition()
        override fun onSkipToQueueItem(id: Long) = runCatching { player.seekToDefaultPosition(id.toInt()) }.let { }
        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            val trimmed = query?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                player.play()
                return
            }
            coroutineScope.launch {
                val results = Innertube.searchPage(
                    body = SearchBody(
                        query = trimmed,
                        params = Innertube.SearchFilter.Song.value
                    ),
                    fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                )?.getOrNull()?.items.orEmpty().map(Innertube.SongItem::asMediaItem)
                if (results.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        player.forcePlayFromBeginning(results)
                    }
                }
            }
        }
        override fun onCustomAction(action: String, extras: Bundle?) {
            when (action) {
                ACTION_TOGGLE_LIKE -> toggleCurrentTrackLike()
                ACTION_TOGGLE_LOOP -> toggleTrackLoop()
            }
        }
    }

    private inner class NotificationActionReceiver(private val player: Player) : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Action.pause.value -> player.pause()
                Action.play.value -> player.play()
                Action.next.value -> player.forceSeekToNext()
                Action.previous.value -> player.forceSeekToPrevious()
                Action.toggleLike.value -> toggleCurrentTrackLike()
                Action.toggleLoop.value -> toggleTrackLoop()
            }
        }
    }

    class NotificationDismissReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            context.stopService(context.intent<PlayerService>())
        }
    }

    @JvmInline
    private value class Action(val value: String) {
        fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            100,
            Intent(value).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT.or(if (isAtLeastAndroid6) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        companion object {
            val pause = Action("com.pardeepshyoran.vimusic.pause")
            val play = Action("com.pardeepshyoran.vimusic.play")
            val next = Action("com.pardeepshyoran.vimusic.next")
            val previous = Action("com.pardeepshyoran.vimusic.previous")
            val toggleLike = Action("com.pardeepshyoran.vimusic.toggle_like")
            val toggleLoop = Action("com.pardeepshyoran.vimusic.toggle_loop")
        }
    }

    companion object {
        private const val TAG = "PlayerService"
        private const val NotificationId = 1001
        private const val NotificationChannelId = "default_channel_id"

        private const val SleepTimerNotificationId = 1002
        private const val SleepTimerNotificationChannelId = "sleep_timer_channel_id"

        internal const val LockscreenPlayerNotificationId = 1003
        internal const val LockscreenPlayerNotificationChannelId = "lockscreen_player_channel_id"

        private const val MaxPersistedQueueItems = 500
        private const val MaxPersistedQueueRadius = MaxPersistedQueueItems / 2
        private const val SyncSaveTimeoutMs = 400L

        @Volatile
        private var suppressQueueSaveForRestore: Boolean = false

        internal fun suppressQueueSaveForRestore(suppress: Boolean = true) {
            suppressQueueSaveForRestore = suppress
        }

        private val cacheLock = Any()

        @Volatile
        private var sharedCacheInstance: SimpleCache? = null

        @Volatile
        private var sharedDbProviderInstance: StandaloneDatabaseProvider? = null

        fun sharedDatabaseProvider(context: Context): StandaloneDatabaseProvider {
            sharedDbProviderInstance?.let { return it }
            return synchronized(cacheLock) {
                sharedDbProviderInstance?.let { return@synchronized it }
                StandaloneDatabaseProvider(context.applicationContext)
                    .also { sharedDbProviderInstance = it }
            }
        }

        fun sharedCache(context: Context): SimpleCache {
            sharedCacheInstance?.let { return it }
            return synchronized(cacheLock) {
                sharedCacheInstance?.let { return@synchronized it }
                val appContext = context.applicationContext
                val cacheEvictor = when (
                    val size = appContext.preferences.getEnum(
                        exoPlayerDiskCacheMaxSizeKey,
                        ExoPlayerDiskCacheMaxSize.`2GB`
                    )
                ) {
                    ExoPlayerDiskCacheMaxSize.Unlimited -> NoOpCacheEvictor()
                    else -> LeastRecentlyUsedCacheEvictor(size.bytes)
                }

                val directory = appContext.cacheDir.resolve("exoplayer").also { directory ->
                    if (directory.exists()) return@also

                    directory.mkdirs()

                    appContext.cacheDir.listFiles()?.forEach { file ->
                        if (file.isDirectory && file.name.length == 1 && file.name.isDigitsOnly() ||
                            file.extension == "uid"
                        ) {
                            if (!file.renameTo(directory.resolve(file.name))) {
                                file.deleteRecursively()
                            }
                        }
                    }

                    appContext.filesDir.resolve("coil").deleteRecursively()
                }

                SimpleCache(directory, cacheEvictor, sharedDatabaseProvider(appContext))
                    .also { sharedCacheInstance = it }
            }
        }

        private const val SESSION_ACTIONS =
            PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or
                PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_REWIND
    }
}
