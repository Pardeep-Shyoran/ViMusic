package it.vfsfitvnm.vimusic.utils

import androidx.media3.common.MediaItem
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.bodies.ContinuationBody
import it.vfsfitvnm.innertube.models.bodies.NextBody
import it.vfsfitvnm.innertube.requests.nextPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class YouTubeRadio(
    private val videoId: String? = null,
    private var playlistId: String? = null,
    private var playlistSetVideoId: String? = null,
    private var parameters: String? = null,
    private val initialSeenIds: Set<String> = emptySet()
) {
    private var nextContinuation: String? = null
    private var hasInitialized = false
    private val seenMediaIds = HashSet<String>(initialSeenIds)
    private val mutex = Mutex()

    fun seedSeenIds(ids: Collection<String>) {
        synchronized(seenMediaIds) {
            ids.forEach { id ->
                if (id.isNotBlank()) seenMediaIds.add(id)
            }
        }
    }

    suspend fun process(): List<MediaItem> = mutex.withLock {
        val continuation = nextContinuation
        if (hasInitialized && continuation == null) {
            return@withLock emptyList()
        }

        var mediaItems: List<MediaItem>? = null

        val result = withContext(Dispatchers.IO) {
            if (continuation == null) {
                Innertube.nextPage(
                    NextBody(
                        videoId = videoId,
                        playlistId = playlistId,
                        params = parameters,
                        playlistSetVideoId = playlistSetVideoId
                    )
                )?.map { nextResult ->
                    playlistId = nextResult.playlistId
                    parameters = nextResult.params
                    playlistSetVideoId = nextResult.playlistSetVideoId

                    nextResult.itemsPage
                }
            } else {
                Innertube.nextPage(ContinuationBody(continuation = continuation))
            }
        }

        result?.getOrNull()?.let { songsPage ->
            hasInitialized = true
            val uniqueSongs = synchronized(seenMediaIds) {
                filterUniqueSongItems(songsPage.items, seenIds = seenMediaIds)
            }
            mediaItems = uniqueSongs.map(Innertube.SongItem::asMediaItem)
            nextContinuation = songsPage.continuation?.takeUnless { continuation == it }
        }

        mediaItems ?: emptyList()
    }
}
