@file:OptIn(UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.downloader.Downloader
import java.util.concurrent.TimeUnit

object PlatformTransportFactory : TransportFactory {
    private val playbackClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(16, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.HOURS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(YoutubeRedirectValidationInterceptor())
            .build()
    }

    override fun createNewPipeSystemDownloader(context: Context?, fallback: Downloader): Downloader =
        fallback

    override fun createPlaybackHttpDataSourceFactory(context: Context): HttpDataSource.Factory =
        OkHttpDataSource.Factory(playbackClient)
}
