@file:OptIn(UnstableApi::class)

package it.vfsfitvnm.vimusic.service

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import it.vfsfitvnm.vimusic.BuildConfig
import it.vfsfitvnm.vimusic.utils.http3EnabledKey
import it.vfsfitvnm.vimusic.utils.preferences
import org.schabi.newpipe.extractor.downloader.Downloader

object PlatformTransportFactory : TransportFactory {
    override fun createNewPipeSystemDownloader(context: Context?, fallback: Downloader): Downloader {
        val appContext = context?.applicationContext ?: return fallback
        if (!BuildConfig.HTTP3_ENABLED || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return fallback
        Http3OriginPolicy.initialize(appContext)
        return KatHttp3Downloader(
            fallback = fallback,
            applicationContext = appContext,
            isHttp3Enabled = {
                BuildConfig.HTTP3_ENABLED &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    appContext.preferences.getBoolean(http3EnabledKey, true)
            }
        )
    }

    override fun createPlaybackHttpDataSourceFactory(context: Context): HttpDataSource.Factory {
        val appContext = context.applicationContext
        if (!BuildConfig.HTTP3_ENABLED || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return KatHttp3PlaybackClient.fallbackFactory
        }
        Http3OriginPolicy.initialize(appContext)
        return KatHttp3MediaDataSource.Factory(
            context = appContext,
            isHttp3Enabled = {
                BuildConfig.HTTP3_ENABLED &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    appContext.preferences.getBoolean(http3EnabledKey, true)
            }
        )
    }
}
