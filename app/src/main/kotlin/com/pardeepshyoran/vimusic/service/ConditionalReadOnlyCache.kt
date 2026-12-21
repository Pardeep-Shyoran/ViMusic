@file:OptIn(UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.Cache.CacheException
import androidx.media3.datasource.cache.CacheSpan
import java.io.File

class ReadOnlyCacheException : CacheException("Cache is read-only")

class ConditionalReadOnlyCache(
    private val cache: Cache,
    private val readOnly: () -> Boolean
) : Cache by cache {
    private fun ensureWritable() {
        if (readOnly()) throw ReadOnlyCacheException()
    }

    override fun startFile(key: String, position: Long, length: Long): File {
        ensureWritable()
        return cache.startFile(key, position, length)
    }

    override fun commitFile(file: File, length: Long) {
        ensureWritable()
        cache.commitFile(file, length)
    }

    override fun releaseHoleSpan(holeSpan: CacheSpan) {
        // Releasing an already acquired hole is cleanup, not a cache write.
        // Throwing here leaves SimpleCache's per-key lock held forever after
        // CacheDataSink.startFile() is rejected in read-only mode.
        cache.releaseHoleSpan(holeSpan)
    }
}

fun Cache.readOnlyWhen(readOnly: () -> Boolean): Cache = ConditionalReadOnlyCache(
    cache = this,
    readOnly = readOnly
)
