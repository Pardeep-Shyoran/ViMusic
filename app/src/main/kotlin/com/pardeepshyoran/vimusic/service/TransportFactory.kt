package com.pardeepshyoran.vimusic.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import org.schabi.newpipe.extractor.downloader.Downloader

interface TransportFactory {
    fun createNewPipeSystemDownloader(context: Context?, fallback: Downloader): Downloader

    @OptIn(UnstableApi::class)
    fun createPlaybackHttpDataSourceFactory(context: Context): HttpDataSource.Factory

    @OptIn(UnstableApi::class)
    fun createDownloadHttpDataSourceFactory(context: Context): HttpDataSource.Factory =
        createPlaybackHttpDataSourceFactory(context)
}
