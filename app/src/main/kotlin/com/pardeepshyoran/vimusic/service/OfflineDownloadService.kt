@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.app.Notification
import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import androidx.media3.exoplayer.scheduler.Scheduler
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.R
import com.pardeepshyoran.vimusic.enums.AudioCodec
import com.pardeepshyoran.vimusic.enums.AudioQuality
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.query
import com.pardeepshyoran.vimusic.utils.toast

class OfflineDownloadService : DownloadService(
    NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.downloads_notification_channel_name,
    R.string.downloads_notification_channel_description,
) {
    private lateinit var notificationHelper: DownloadNotificationHelper

    override fun onCreate() {
        notificationHelper = DownloadNotificationHelper(this, CHANNEL_ID)
        super.onCreate()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout reached for fgsType=$fgsType (startId=$startId); pausing downloads")
        pauseDownloads(this)
        stopSelf(startId)
    }

    override fun getDownloadManager(): DownloadManager =
        OfflineDownloadStore.sharedDownloadManager(this)

    override fun getScheduler(): Scheduler = PlatformScheduler(this, SCHEDULER_JOB_ID)

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification = notificationHelper.buildProgressNotification(
        this,
        R.drawable.download,
        null,
        null,
        downloads,
        notMetRequirements
    )

    companion object {
        private const val TAG = "OfflineDownloadService"
        private const val NOTIFICATION_ID = 2001
        private const val SCHEDULER_JOB_ID = 1001
        const val CHANNEL_ID = "downloads_channel_id"

        fun downloadSong(
            context: Context,
            mediaItem: MediaItem,
            quality: AudioQuality? = null,
            codec: AudioCodec? = null,
        ) {
            downloadSongs(context, listOf(mediaItem), quality, codec)
        }

        fun downloadSongs(
            context: Context,
            mediaItems: List<MediaItem>,
            quality: AudioQuality? = null,
            codec: AudioCodec? = null,
        ) {
            if (mediaItems.isEmpty()) return
            val appContext = context.applicationContext
            query {
                mediaItems.forEach { Database.insert(it) }
            }

            var queuedCount = 0
            mediaItems.forEach { item ->
                val normalizedId = extractYouTubeVideoId(item.mediaId) ?: return@forEach
                val downloadUri = OfflineDownloadStore.buildDownloadUri(
                    mediaId = normalizedId,
                    quality = quality,
                    codec = codec,
                )
                val request = DownloadRequest.Builder(normalizedId, downloadUri)
                    .setCustomCacheKey(normalizedId)
                    .setData(item.mediaMetadata.title?.toString()?.toByteArray(Charsets.UTF_8))
                    .build()
                runCatching {
                    sendAddDownload(
                        appContext,
                        OfflineDownloadService::class.java,
                        request,
                        /* foreground = */ false
                    )
                    queuedCount++
                }.onFailure { error ->
                    if (BuildConfig.DEBUG) {
                        Log.w(TAG, "Failed to enqueue download for $normalizedId", error)
                    } else {
                        Log.w(TAG, "Failed to enqueue download: ${error::class.java.simpleName}")
                    }
                }
            }

            if (queuedCount > 0) {
                val waitingForWifi = OfflineDownloadStore.isWaitingForUnmeteredWifi(appContext)
                val message = when {
                    waitingForWifi ->
                        "Queued — waiting for Wi-Fi (enable mobile data in Settings → Cache)"
                    queuedCount == 1 -> "Download queued"
                    else -> "Queued $queuedCount downloads"
                }
                context.toast(message)
            }
        }

        fun removeDownload(context: Context, mediaId: String) {
            val normalizedId = extractYouTubeVideoId(mediaId) ?: mediaId
            runCatching {
                sendRemoveDownload(
                    context.applicationContext,
                    OfflineDownloadService::class.java,
                    normalizedId,
                    /* foreground = */ false
                )
            }.onFailure { error ->
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "Failed to remove download for $normalizedId", error)
                } else {
                    Log.w(TAG, "Failed to remove download: ${error::class.java.simpleName}")
                }
            }
        }

        fun removeAllDownloads(context: Context) {
            runCatching {
                sendRemoveAllDownloads(
                    context.applicationContext,
                    OfflineDownloadService::class.java,
                    /* foreground = */ false
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to remove all downloads", error)
            }
        }

        fun pauseDownloads(context: Context) {
            runCatching {
                sendPauseDownloads(
                    context.applicationContext,
                    OfflineDownloadService::class.java,
                    /* foreground = */ false
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to pause downloads", error)
            }
        }

        fun resumeDownloads(context: Context) {
            runCatching {
                sendResumeDownloads(
                    context.applicationContext,
                    OfflineDownloadService::class.java,
                    /* foreground = */ false
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to resume downloads", error)
            }
        }
    }
}
