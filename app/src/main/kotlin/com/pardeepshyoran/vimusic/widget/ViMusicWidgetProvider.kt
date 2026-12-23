package com.pardeepshyoran.vimusic.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.pardeepshyoran.vimusic.MainActivity
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.service.PlayerService
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Home screen now-playing widget displaying current track title, artist, artwork, and playback controls.
 *
 * All PendingIntents are explicit, package-scoped, and immutable. Playback actions route through
 * [ViMusicWidgetProvider] using [WidgetState.ACTION_WIDGET_PLAYBACK], validate the requested command
 * with [WidgetState.isAllowedPlaybackCommand], and start [PlayerService] as a foreground service so
 * controls still respond when the service is stopped. Refresh broadcasts always reload persisted
 * state from app-private SharedPreferences rather than trusting extras.
 */
class ViMusicWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetState.ACTION_WIDGET_UPDATE -> {
                if (!hasValidWidgetToken(context, intent)) {
                    Log.w(TAG, "Ignoring unauthorized widget update broadcast")
                    return
                }
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                widgetExecutor.execute {
                    try {
                        refreshAllWidgetsSync(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            WidgetState.ACTION_WIDGET_PLAYBACK -> {
                if (!hasValidWidgetToken(context, intent)) {
                    Log.w(TAG, "Ignoring unauthorized widget playback broadcast")
                    return
                }
                val command = intent.getStringExtra(WidgetState.EXTRA_WIDGET_COMMAND) ?: return
                if (!WidgetState.isAllowedPlaybackCommand(command)) {
                    Log.w(TAG, "Ignoring disallowed widget playback command: $command")
                    return
                }
                val serviceIntent = Intent(context, PlayerService::class.java).setAction(command)
                runCatching {
                    ContextCompat.startForegroundService(context, serviceIntent)
                }.onFailure { error ->
                    Log.w(TAG, "Failed to dispatch widget playback command: $command", error)
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        widgetExecutor.execute {
            try {
                val state = loadPersistedState(appContext)
                val views = buildRemoteViews(appContext, state)
                for (appWidgetId in idsCopy) {
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ViMusicWidgetProvider"

        private const val REQUEST_CODE_OPEN_APP = 2001
        private const val REQUEST_CODE_PREVIOUS = 2002
        private const val REQUEST_CODE_PLAY_PAUSE = 2003
        private const val REQUEST_CODE_NEXT = 2004

        private const val ICON_ALPHA_ENABLED = 255
        private const val ICON_ALPHA_DISABLED = 110

        private const val PENDING_INTENT_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private const val EXTRA_WIDGET_TOKEN = "com.pardeepshyoran.vimusic.widget.EXTRA_TOKEN"
        private const val PREF_WIDGET_TOKEN = "widget_token"

        private val artworkFileLock = Any()
        private val widgetExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "vimusic-widget-io").apply { isDaemon = true }
        }

        /**
         * Persists [state] to private SharedPreferences, optionally updates the cached artwork PNG,
         * and pushes the updated view to all pinned widget instances off the caller thread.
         */
        fun updateAllWidgets(
            context: Context,
            state: WidgetState,
            artworkBitmap: Bitmap? = null,
            updateArtwork: Boolean = false
        ) {
            val appContext = context.applicationContext
            val normalized = state.normalized()
            normalized.saveTo(appContext.getSharedPreferences(WidgetState.PREFS_NAME, Context.MODE_PRIVATE))
            widgetExecutor.execute {
                if (updateArtwork) {
                    updateCachedArtwork(appContext, artworkBitmap)
                }
                refreshAllWidgetsSync(appContext, normalized)
            }
        }

        /**
         * Re-renders all pinned widget instances using [state] (defaults to persisted snapshot)
         * on a background thread.
         */
        fun refreshAllWidgets(
            context: Context,
            state: WidgetState? = null
        ) {
            val appContext = context.applicationContext
            widgetExecutor.execute {
                refreshAllWidgetsSync(appContext, state)
            }
        }

        private fun refreshAllWidgetsSync(
            appContext: Context,
            state: WidgetState? = null
        ) {
            val appWidgetManager = AppWidgetManager.getInstance(appContext) ?: return
            val componentName = ComponentName(appContext, ViMusicWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) return

            val resolvedState = (state ?: loadPersistedState(appContext)).normalized()
            val views = buildRemoteViews(appContext, resolvedState)
            for (appWidgetId in appWidgetIds) {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }

        /**
         * Builds the [RemoteViews] hierarchy for [state] with explicit immutable [PendingIntent]s.
         */
        fun buildRemoteViews(context: Context, state: WidgetState): RemoteViews {
            val normalized = state.normalized()
            return RemoteViews(context.packageName, R.layout.widget_now_playing).apply {
                setTextViewText(R.id.widget_title, normalized.displayTitle)
                setTextViewText(R.id.widget_artist, normalized.displayArtist)

                val artwork = if (normalized.hasTrack) loadCachedArtwork(context) else null
                if (artwork != null) {
                    setImageViewBitmap(R.id.widget_icon, artwork)
                } else {
                    setImageViewResource(R.id.widget_icon, R.drawable.auto_app_icon)
                }

                val playPauseIcon = if (normalized.isPlaying) {
                    R.drawable.pause
                } else {
                    R.drawable.play
                }
                setImageViewResource(R.id.widget_play_pause, playPauseIcon)
                setContentDescription(R.id.widget_play_pause, normalized.playPauseContentDescription)

                val skipAlpha = if (normalized.hasTrack) ICON_ALPHA_ENABLED else ICON_ALPHA_DISABLED
                setInt(R.id.widget_prev, "setImageAlpha", skipAlpha)
                setInt(R.id.widget_next, "setImageAlpha", skipAlpha)

                val openAppIntent = buildOpenAppPendingIntent(context)
                setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_icon, openAppIntent)
                setOnClickPendingIntent(R.id.widget_text_container, openAppIntent)

                setOnClickPendingIntent(
                    R.id.widget_prev,
                    buildPlaybackPendingIntent(context, REQUEST_CODE_PREVIOUS, WidgetState.ACTION_PREVIOUS)
                )
                setOnClickPendingIntent(
                    R.id.widget_play_pause,
                    buildPlaybackPendingIntent(context, REQUEST_CODE_PLAY_PAUSE, normalized.playPauseAction)
                )
                setOnClickPendingIntent(
                    R.id.widget_next,
                    buildPlaybackPendingIntent(context, REQUEST_CODE_NEXT, WidgetState.ACTION_NEXT)
                )
            }
        }

        private fun artworkFile(appContext: Context): File =
            appContext.filesDir.resolve(WidgetState.ARTWORK_FILE_NAME)

        private fun updateCachedArtwork(appContext: Context, artworkBitmap: Bitmap?) {
            synchronized(artworkFileLock) {
                val targetFile = artworkFile(appContext)
                if (artworkBitmap == null) {
                    runCatching {
                        if (targetFile.exists()) {
                            targetFile.delete()
                        }
                    }.onFailure { error ->
                        Log.w(TAG, "Failed to delete cached widget artwork", error)
                    }
                    return
                }

                if (artworkBitmap.isRecycled || artworkBitmap.width <= 0 || artworkBitmap.height <= 0) {
                    Log.w(TAG, "Ignoring invalid or recycled widget artwork bitmap")
                    return
                }

                val tempFile = appContext.filesDir.resolve("${WidgetState.ARTWORK_FILE_NAME}.tmp")
                val scaled = runCatching {
                    scaleArtworkIfNeeded(artworkBitmap, WidgetState.MAX_ARTWORK_PX)
                }.onFailure { error ->
                    Log.w(TAG, "Failed to scale widget artwork", error)
                }.getOrNull() ?: return

                try {
                    FileOutputStream(tempFile).use { output ->
                        if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                            tempFile.delete()
                            Log.w(TAG, "Failed to compress widget artwork to PNG")
                            return
                        }
                        output.fd.sync()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        targetFile.delete()
                        if (!tempFile.renameTo(targetFile)) {
                            tempFile.delete()
                            Log.w(TAG, "Failed to atomically replace widget artwork file")
                        }
                    }
                } catch (error: Throwable) {
                    tempFile.delete()
                    Log.w(TAG, "Failed to persist widget artwork", error)
                } finally {
                    if (scaled !== artworkBitmap) {
                        scaled.recycle()
                    }
                }
            }
        }

        private fun scaleArtworkIfNeeded(source: Bitmap, maxPx: Int): Bitmap {
            val width = source.width
            val height = source.height
            val maxDim = maxOf(width, height)
            if (maxDim <= maxPx) return source

            val scale = maxPx.toFloat() / maxDim.toFloat()
            val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
            val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        }

        private fun loadCachedArtwork(context: Context): Bitmap? =
            synchronized(artworkFileLock) {
                val file = artworkFile(context.applicationContext)
                if (!file.exists() || !file.isFile) return null
                runCatching {
                    BitmapFactory.decodeFile(file.absolutePath)
                }.onFailure { error ->
                    Log.w(TAG, "Failed to decode cached widget artwork", error)
                }.getOrNull()
            }

        private fun loadPersistedState(context: Context): WidgetState {
            val prefs = context.applicationContext.getSharedPreferences(
                WidgetState.PREFS_NAME,
                Context.MODE_PRIVATE
            )
            return WidgetState.loadFrom(prefs)
        }

        private fun buildOpenAppPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                setPackage(context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(WidgetState.EXTRA_EXPAND_PLAYER, true)
            }
            return PendingIntent.getActivity(
                context,
                REQUEST_CODE_OPEN_APP,
                intent,
                PENDING_INTENT_FLAGS
            )
        }

        private fun getOrCreateWidgetToken(context: Context): String {
            val prefs = context.applicationContext.getSharedPreferences(
                WidgetState.PREFS_NAME,
                Context.MODE_PRIVATE
            )
            prefs.getString(PREF_WIDGET_TOKEN, null)?.takeIf { it.isNotBlank() }?.let { return it }
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(PREF_WIDGET_TOKEN, created).apply()
            return created
        }

        private fun hasValidWidgetToken(context: Context, intent: Intent): Boolean {
            val expected = context.applicationContext
                .getSharedPreferences(WidgetState.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREF_WIDGET_TOKEN, null)
                ?.takeIf { it.isNotBlank() }
                ?: return false
            val provided = intent.getStringExtra(EXTRA_WIDGET_TOKEN) ?: return false
            return provided == expected
        }

        private fun buildPlaybackPendingIntent(
            context: Context,
            requestCode: Int,
            action: String
        ): PendingIntent {
            val intent = Intent(context, ViMusicWidgetProvider::class.java)
                .setPackage(context.packageName)
                .setAction(WidgetState.ACTION_WIDGET_PLAYBACK)
                .putExtra(WidgetState.EXTRA_WIDGET_COMMAND, action)
                .putExtra(EXTRA_WIDGET_TOKEN, getOrCreateWidgetToken(context))
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PENDING_INTENT_FLAGS
            )
        }
    }
}
