package it.vfsfitvnm.vimusic.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.core.graphics.applyCanvas
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import it.vfsfitvnm.vimusic.utils.thumbnail

context(Context)
class BitmapProvider(
    bitmapSize: Int,
    private val colorProvider: (isSystemInDarkMode: Boolean) -> Int
) {
    val size: Int = bitmapSize.coerceIn(512, 1024)

    var lastUri: Uri? = null
        private set

    var lastBitmap: Bitmap? = null
    private var lastIsSystemInDarkMode = false
    private var completedUri: Uri? = null

    private var lastEnqueued: Disposable? = null

    private lateinit var defaultBitmap: Bitmap

    val bitmap: Bitmap
        get() = lastBitmap ?: defaultBitmap

    var listener: ((Bitmap?) -> Unit)? = null
        set(value) {
            field = value
            value?.invoke(lastBitmap)
        }

    init {
        setDefaultBitmap()
    }

    fun setDefaultBitmap(): Boolean {
        val isSystemInDarkMode = resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        if (::defaultBitmap.isInitialized && isSystemInDarkMode == lastIsSystemInDarkMode) return false

        lastIsSystemInDarkMode = isSystemInDarkMode

        defaultBitmap =
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).applyCanvas {
                drawColor(colorProvider(isSystemInDarkMode))
            }

        return lastBitmap == null
    }

    fun clear() {
        lastEnqueued?.dispose()
        lastEnqueued = null
        lastUri = null
        lastBitmap = null
        completedUri = null
        listener?.invoke(null)
    }

    fun load(uri: Uri?, onDone: (Bitmap) -> Unit) {
        if (uri == null) {
            if (lastUri != null || lastBitmap != null) {
                clear()
            }
            return
        }

        val hasActiveRequest = lastEnqueued?.isDisposed == false
        if (lastUri == uri && (completedUri == uri || hasActiveRequest)) return

        lastEnqueued?.dispose()
        lastUri = uri
        lastBitmap = null
        completedUri = null

        lastEnqueued = applicationContext.imageLoader.enqueue(
            ImageRequest.Builder(applicationContext)
                .data(uri.thumbnail(size))
                .size(size)
                .allowHardware(false)
                .listener(
                    onError = { _, _ ->
                        if (lastUri != uri) return@listener
                        lastBitmap = null
                        completedUri = uri
                        onDone(bitmap)
                        listener?.invoke(lastBitmap)
                    },
                    onSuccess = { _, result ->
                        if (lastUri != uri) return@listener
                        lastBitmap = (result.drawable as? BitmapDrawable)?.bitmap
                        completedUri = uri
                        onDone(bitmap)
                        listener?.invoke(lastBitmap)
                    }
                )
                .build()
        )
    }
}
