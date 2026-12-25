@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class DetectedAudioFormat(
    val mimeType: String,
    val extension: String,
)

sealed interface ExportResult {
    data class Exported(val fileName: String, val location: String) : ExportResult
    data object AlreadyExported : ExportResult
    data object PermissionRequired : ExportResult
    data class Failed(val reason: String) : ExportResult
}

data class BatchExportResult(
    val exportedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val permissionRequired: Boolean,
)

object DeviceAudioExporter {
    private const val TAG = "DeviceAudioExporter"
    private const val REGISTRY_PREFS = "device_audio_exports"
    private const val MUSIC_SUBDIR = "ViMusic"
    private const val MAX_STEM_LENGTH = 120
    private const val COPY_BUFFER_SIZE = 64 * 1024

    private val ILLEGAL_FILENAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val MULTI_WHITESPACE = Regex("""\s+""")

    fun needsLegacyStoragePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    fun hasLegacyStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED

    /**
     * Detects container MIME type and extension from leading magic bytes.
     * Pure helper for unit testing.
     */
    internal fun detectAudioFormat(header: ByteArray): DetectedAudioFormat {
        // MP4 / M4A: bytes 4..7 == "ftyp"
        if (header.size >= 8 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            return DetectedAudioFormat(mimeType = "audio/mp4", extension = "m4a")
        }

        // WebM / Matroska (EBML header): 0x1A 0x45 0xDF 0xA3
        if (header.size >= 4 &&
            header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        ) {
            return DetectedAudioFormat(mimeType = "audio/webm", extension = "webm")
        }

        // Ogg: "OggS"
        if (header.size >= 4 &&
            header[0] == 'O'.code.toByte() &&
            header[1] == 'g'.code.toByte() &&
            header[2] == 'g'.code.toByte() &&
            header[3] == 'S'.code.toByte()
        ) {
            return DetectedAudioFormat(mimeType = "audio/ogg", extension = "ogg")
        }

        // MP3: "ID3" or MPEG frame sync 0xFF 0xFB/0xF3/0xF2
        if ((header.size >= 3 &&
                header[0] == 'I'.code.toByte() &&
                header[1] == 'D'.code.toByte() &&
                header[2] == '3'.code.toByte()) ||
            (header.size >= 2 &&
                header[0] == 0xFF.toByte() &&
                (header[1] == 0xFB.toByte() || header[1] == 0xF3.toByte() || header[1] == 0xF2.toByte()))
        ) {
            return DetectedAudioFormat(mimeType = "audio/mpeg", extension = "mp3")
        }

        return DetectedAudioFormat(mimeType = "audio/mp4", extension = "m4a")
    }

    /**
     * Builds a sanitized, filesystem-safe filename (`Artist - Title.ext` or `Title.ext`).
     * Pure helper for unit testing.
     */
    internal fun buildExportFileName(
        title: String?,
        artist: String?,
        fallbackId: String,
        extension: String,
    ): String {
        val cleanTitle = sanitizeSegment(title)
        val cleanArtist = sanitizeSegment(artist)
        val rawStem = when {
            cleanArtist.isNotEmpty() && cleanTitle.isNotEmpty() -> "$cleanArtist - $cleanTitle"
            cleanTitle.isNotEmpty() -> cleanTitle
            cleanArtist.isNotEmpty() -> "$cleanArtist - $fallbackId"
            else -> "ViMusic - $fallbackId"
        }
        val boundedStem = rawStem
            .take(MAX_STEM_LENGTH)
            .trim(' ', '.')
            .ifEmpty { "ViMusic - $fallbackId" }
        val cleanExt = extension.trim().trimStart('.').lowercase().ifEmpty { "m4a" }
        return "$boundedStem.$cleanExt"
    }

    private fun sanitizeSegment(raw: String?): String =
        raw.orEmpty()
            .replace(ILLEGAL_FILENAME_CHARS, " ")
            .replace(MULTI_WHITESPACE, " ")
            .trim(' ', '.')

    fun exportFromCache(
        context: Context,
        downloadCache: Cache,
        rawMediaId: String,
        fallbackTitle: String? = null,
    ): ExportResult {
        val appContext = context.applicationContext
        val mediaId = extractYouTubeVideoId(rawMediaId) ?: rawMediaId

        if (!hasLegacyStoragePermission(appContext)) {
            return ExportResult.PermissionRequired
        }

        // Deduplicate if already exported and still accessible on device
        val registry = appContext.getSharedPreferences(REGISTRY_PREFS, Context.MODE_PRIVATE)
        val existingRef = registry.getString(mediaId, null)
        if (existingRef != null && isExistingExportValid(appContext, existingRef)) {
            return ExportResult.AlreadyExported
        }

        val totalLength = downloadCache.getContentMetadata(mediaId)
            .get(ContentMetadata.KEY_CONTENT_LENGTH, C.LENGTH_UNSET.toLong())
        val cachedSpans = downloadCache.getCachedSpans(mediaId)
        if (cachedSpans.isEmpty()) {
            return ExportResult.Failed("Audio not found in offline cache")
        }

        val header = readHeaderBytes(downloadCache, mediaId)
        val format = detectAudioFormat(header)

        val song = runCatching { Database.songOnce(mediaId) }.getOrNull()
        val title = song?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val artist = song?.artistsText?.takeIf { it.isNotBlank() }
        val fileName = buildExportFileName(
            title = title,
            artist = artist,
            fallbackId = mediaId,
            extension = format.extension,
        )

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportViaMediaStore(
                    context = appContext,
                    downloadCache = downloadCache,
                    mediaId = mediaId,
                    totalLength = totalLength,
                    fileName = fileName,
                    mimeType = format.mimeType,
                    title = title,
                    artist = artist,
                    onExported = { ref -> registry.edit { putString(mediaId, ref) } },
                )
            } else {
                exportViaLegacyStorage(
                    context = appContext,
                    downloadCache = downloadCache,
                    mediaId = mediaId,
                    totalLength = totalLength,
                    fileName = fileName,
                    mimeType = format.mimeType,
                    onExported = { ref -> registry.edit { putString(mediaId, ref) } },
                )
            }
        } catch (error: Throwable) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "Failed to export $mediaId", error)
            } else {
                Log.w(TAG, "Failed to export audio: ${error::class.java.simpleName}")
            }
            ExportResult.Failed(error.message ?: error::class.java.simpleName)
        }
    }

    fun exportAllCompleted(
        context: Context,
        downloadCache: Cache,
        mediaIds: List<String>,
    ): BatchExportResult {
        if (!hasLegacyStoragePermission(context)) {
            return BatchExportResult(
                exportedCount = 0,
                skippedCount = 0,
                failedCount = 0,
                permissionRequired = true,
            )
        }

        var exported = 0
        var skipped = 0
        var failed = 0
        for (mediaId in mediaIds) {
            when (exportFromCache(context, downloadCache, mediaId)) {
                is ExportResult.Exported -> exported++
                ExportResult.AlreadyExported -> skipped++
                ExportResult.PermissionRequired -> return BatchExportResult(
                    exportedCount = exported,
                    skippedCount = skipped,
                    failedCount = failed,
                    permissionRequired = true,
                )
                is ExportResult.Failed -> failed++
            }
        }
        return BatchExportResult(
            exportedCount = exported,
            skippedCount = skipped,
            failedCount = failed,
            permissionRequired = false,
        )
    }

    private fun exportViaMediaStore(
        context: Context,
        downloadCache: Cache,
        mediaId: String,
        totalLength: Long,
        fileName: String,
        mimeType: String,
        title: String?,
        artist: String?,
        onExported: (String) -> Unit,
    ): ExportResult {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_MUSIC}/$MUSIC_SUBDIR"

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            if (!title.isNullOrBlank()) put(MediaStore.Audio.Media.TITLE, title)
            if (!artist.isNullOrBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: return ExportResult.Failed("Couldn't create MediaStore entry")

        return try {
            val output = resolver.openOutputStream(itemUri)
                ?: error("Couldn't open MediaStore output stream")
            output.use { out ->
                copyCacheToStream(downloadCache, mediaId, totalLength, out)
            }
            val finalizeValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, finalizeValues, null, null)
            onExported(itemUri.toString())
            ExportResult.Exported(fileName = fileName, location = relativePath)
        } catch (error: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private fun exportViaLegacyStorage(
        context: Context,
        downloadCache: Cache,
        mediaId: String,
        totalLength: Long,
        fileName: String,
        mimeType: String,
        onExported: (String) -> Unit,
    ): ExportResult {
        val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val targetDir = File(musicDir, MUSIC_SUBDIR).apply { mkdirs() }
        val targetFile = File(targetDir, fileName)
        val tempFile = File(targetDir, "$fileName.tmp")

        try {
            FileOutputStream(tempFile).use { out ->
                copyCacheToStream(downloadCache, mediaId, totalLength, out)
                out.fd.sync()
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null,
            )
            onExported(targetFile.absolutePath)
            return ExportResult.Exported(
                fileName = fileName,
                location = "Music/$MUSIC_SUBDIR",
            )
        } catch (error: Throwable) {
            runCatching { tempFile.delete() }
            throw error
        }
    }

    private fun readHeaderBytes(downloadCache: Cache, mediaId: String): ByteArray {
        val source = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
            .createDataSource()
        val buf = ByteArray(16)
        return try {
            val spec = DataSpec.Builder()
                .setUri("vimusic://download/$mediaId".toUri())
                .setKey(mediaId)
                .setPosition(0L)
                .setLength(buf.size.toLong())
                .build()
            source.open(spec)
            var readTotal = 0
            while (readTotal < buf.size) {
                val n = source.read(buf, readTotal, buf.size - readTotal)
                if (n == C.RESULT_END_OF_INPUT) break
                if (n > 0) readTotal += n
            }
            buf.copyOf(readTotal)
        } catch (_: Throwable) {
            ByteArray(0)
        } finally {
            runCatching { source.close() }
        }
    }

    private fun copyCacheToStream(
        downloadCache: Cache,
        mediaId: String,
        knownTotalLength: Long,
        output: OutputStream,
    ) {
        val source = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY)
            .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
            .createDataSource()
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        try {
            val spec = DataSpec.Builder()
                .setUri("vimusic://download/$mediaId".toUri())
                .setKey(mediaId)
                .setPosition(0L)
                .setLength(if (knownTotalLength > 0L) knownTotalLength else C.LENGTH_UNSET.toLong())
                .build()
            source.open(spec)
            while (true) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == C.RESULT_END_OF_INPUT) break
                if (read > 0) output.write(buffer, 0, read)
            }
            output.flush()
        } finally {
            runCatching { source.close() }
        }
    }

    private fun isExistingExportValid(context: Context, ref: String): Boolean {
        return runCatching {
            if (ref.startsWith("content://")) {
                val uri: Uri = ref.toUri()
                context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                    fd.statSize > 0L
                } == true
            } else {
                val file = File(ref)
                file.exists() && file.length() > 0L
            }
        }.getOrDefault(false)
    }
}
