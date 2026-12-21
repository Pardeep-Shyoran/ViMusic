package com.pardeepshyoran.vimusic

import android.app.Application
import android.os.Build
import android.os.StrictMode
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.pardeepshyoran.vimusic.enums.CoilDiskCacheMaxSize
import com.pardeepshyoran.vimusic.extractor.NewPipeDownloader
import com.pardeepshyoran.vimusic.extractor.NewPipePoTokenProvider
import com.pardeepshyoran.vimusic.utils.coilDiskCacheMaxSizeKey
import com.pardeepshyoran.vimusic.utils.getEnum
import com.pardeepshyoran.vimusic.utils.preferences
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

class MainApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val builder = StrictMode.VmPolicy.Builder()
                .detectUnsafeIntentLaunch()
            if (BuildConfig.DEBUG) {
                builder.penaltyDeath()
            } else {
                builder.penaltyLog()
            }
            StrictMode.setVmPolicy(builder.build())
        }

        DatabaseInitializer(this)
        NewPipe.init(NewPipeDownloader.init(this))
        NewPipePoTokenProvider.init(this)
        YoutubeStreamExtractor.setPoTokenProvider(NewPipePoTokenProvider)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .crossfade(true)
            .components {
                add(OkHttpNetworkFetcherFactory())
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil"))
                    .maxSizeBytes(
                        preferences.getEnum(
                            coilDiskCacheMaxSizeKey,
                            CoilDiskCacheMaxSize.`128MB`
                        ).bytes
                    )
                    .build()
            }
            .build()
    }
}
