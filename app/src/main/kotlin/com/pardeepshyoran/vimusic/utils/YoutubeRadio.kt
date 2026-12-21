package com.pardeepshyoran.vimusic.utils

import androidx.media3.common.MediaItem
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.ContinuationBody
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.requests.nextPage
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
    private val seenContinuations = HashSet<String>()
    private val mutex = Mutex()

    fun seedSeenIds(ids: Collection<String>) {
        synchronized(seenMediaIds) {
            ids.forEach { id ->
                if (id.isNotBlank()) seenMediaIds.add(id)
            }
        }
    }

    suspend fun process(): List<MediaItem> =
        processSongs().map(Innertube.SongItem::asMediaItem)

    internal suspend fun processSongs(
        fetchNext: suspend (NextBody) -> Result<Innertube.NextPage>? = { body ->
            withContext(Dispatchers.IO) { Innertube.nextPage(body) }
        },
        fetchContinuation: suspend (ContinuationBody) -> Result<Innertube.ItemsPage<Innertube.SongItem>?>? = { body ->
            withContext(Dispatchers.IO) { Innertube.nextPage(body) }
        },
    ): List<Innertube.SongItem> = mutex.withLock {
        val continuation = nextContinuation
        if (hasInitialized && continuation == null) {
            return@withLock emptyList()
        }
        if (continuation != null && continuation in seenContinuations) {
            nextContinuation = null
            return@withLock emptyList()
        }

        val result = if (continuation == null) {
            fetchNext(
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
            fetchContinuation(ContinuationBody(continuation = continuation))
        }

        val songsPage = result?.getOrNull() ?: return@withLock emptyList()
        hasInitialized = true
        if (continuation != null) {
            seenContinuations.add(continuation)
        }
        val uniqueSongs = synchronized(seenMediaIds) {
            filterUniqueSongItems(songsPage.items, seenIds = seenMediaIds)
        }
        nextContinuation = songsPage.continuation?.takeUnless { it.isBlank() || it in seenContinuations }
        uniqueSongs
    }
}
