package com.pardeepshyoran.vimusic.ui.screens.player

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.room.withTransaction
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.bodies.NextBody
import com.pardeepshyoran.innertube.requests.lyrics
import com.pardeepshyoran.kugou.KuGou
import com.pardeepshyoran.lrclib.LrcLib
import com.pardeepshyoran.vimusic.Database
import com.pardeepshyoran.vimusic.LocalPlayerServiceBinder
import com.pardeepshyoran.vimusic.enums.LyricsProviderOrder
import com.pardeepshyoran.vimusic.internal
import com.pardeepshyoran.vimusic.models.Lyrics
import com.pardeepshyoran.vimusic.models.Song
import com.pardeepshyoran.vimusic.queueDispatcher
import com.pardeepshyoran.vimusic.utils.isShowingSynchronizedLyricsKey
import com.pardeepshyoran.vimusic.utils.lyricsProviderOrderKey
import com.pardeepshyoran.vimusic.utils.rememberPreference
import com.pardeepshyoran.vimusic.utils.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class LyricsState(
    val mediaId: String,
    private val lyricsState: State<Lyrics?>,
    isShowingSynchronizedLyricsState: MutableState<Boolean>,
    private val isErrorState: MutableState<Boolean>,
    private val unavailableFixedState: MutableState<Boolean>,
    private val unavailableSyncedState: MutableState<Boolean>,
    private val syncedSourceLabelState: MutableState<String?>,
    private val coroutineScope: CoroutineScope,
    private val mediaMetadataProvider: () -> MediaMetadata,
    private val ensureSongInserted: () -> Unit,
    private val onRefetch: () -> Unit = {}
) {
    val lyrics: Lyrics? by lyricsState
    var isShowingSynchronizedLyrics: Boolean by isShowingSynchronizedLyricsState
    val offsetMs: Long get() = lyrics?.offsetMs ?: 0L
    val syncedSourceLabel: String? by syncedSourceLabelState
    val text: String?
        get() = if (isShowingSynchronizedLyrics) {
            lyrics?.synced ?: if (unavailableSyncedState.value) "" else null
        } else {
            lyrics?.fixed ?: if (unavailableFixedState.value) "" else null
        }
    val isError: Boolean by isErrorState
    val isLoading: Boolean get() = text == null && !isError

    fun updateOffsetMs(newOffsetMs: Long) {
        val clamped = newOffsetMs.coerceIn(MIN_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        val mediaMetadata = mediaMetadataProvider()
        coroutineScope.launch(queueDispatcher) {
            Database.internal.withTransaction {
                ensureSongExists(mediaId, mediaMetadata, ensureSongInserted)
                val updated = Database.updateLyricsOffset(mediaId, clamped)
                if (updated == 0) {
                    val latest = Database.lyricsOnce(mediaId)
                    Database.upsert(
                        Lyrics(
                            songId = mediaId,
                            fixed = latest?.fixed,
                            synced = latest?.synced,
                            offsetMs = clamped
                        )
                    )
                }
            }
        }
    }

    fun editLyrics(newText: String) {
        isErrorState.value = false
        if (isShowingSynchronizedLyrics) {
            unavailableSyncedState.value = false
        } else {
            unavailableFixedState.value = false
        }
        val mediaMetadata = mediaMetadataProvider()
        val syncing = isShowingSynchronizedLyrics
        coroutineScope.launch(queueDispatcher) {
            Database.internal.withTransaction {
                ensureSongExists(mediaId, mediaMetadata, ensureSongInserted)
                val latest = Database.lyricsOnce(mediaId)
                Database.upsert(
                    Lyrics(
                        songId = mediaId,
                        fixed = if (syncing) latest?.fixed else newText,
                        synced = if (syncing) newText else latest?.synced,
                        offsetMs = latest?.offsetMs ?: 0L
                    )
                )
            }
        }
    }

    fun refetchLyrics() {
        isErrorState.value = false
        val syncing = isShowingSynchronizedLyrics
        if (syncing) {
            unavailableSyncedState.value = false
            syncedSourceLabelState.value = null
        } else {
            unavailableFixedState.value = false
        }
        val current = lyrics
        val activeFieldIsNull = if (syncing) {
            current?.synced == null
        } else {
            current?.fixed == null
        }

        if (activeFieldIsNull) {
            onRefetch()
        } else {
            val mediaMetadata = mediaMetadataProvider()
            coroutineScope.launch(queueDispatcher) {
                Database.internal.withTransaction {
                    ensureSongExists(mediaId, mediaMetadata, ensureSongInserted)
                    val latest = Database.lyricsOnce(mediaId)
                    val newFixed = if (syncing) latest?.fixed else null
                    val newSynced = if (syncing) null else latest?.synced
                    val keepOffset = latest?.offsetMs ?: 0L
                    if (newFixed == null && newSynced == null && keepOffset == 0L) {
                        Database.deleteLyrics(mediaId)
                    } else {
                        Database.upsert(
                            Lyrics(
                                songId = mediaId,
                                fixed = newFixed,
                                synced = newSynced,
                                offsetMs = keepOffset
                            )
                        )
                    }
                }
                withContext(Dispatchers.Main) {
                    onRefetch()
                }
            }
        }
    }

    fun searchOnline(context: Context) {
        val mediaMetadata = mediaMetadataProvider()
        val queryText = listOfNotNull(
            mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() },
            mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() },
            "lyrics"
        ).joinToString(" ")

        try {
            context.startActivity(
                Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(SearchManager.QUERY, queryText)
                }
            )
        } catch (e: ActivityNotFoundException) {
            context.toast("Couldn't find an application to browse the Internet")
        }
    }

    suspend fun copyLyrics(clipboard: Clipboard, context: Context) {
        val plain = plainLyricsText()
        if (plain == null) {
            context.toast("No lyrics to copy")
            return
        }
        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("lyrics", plain)))
        context.toast("Lyrics copied")
    }

    fun shareLyrics(context: Context) {
        val plain = plainLyricsText()
        if (plain == null) {
            context.toast("No lyrics to share")
            return
        }
        val mediaMetadata = mediaMetadataProvider()
        val title = mediaMetadata.title?.toString().orEmpty()
        val artist = mediaMetadata.artist?.toString().orEmpty()
        val header = listOf(title, artist)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
        val shareText = if (header.isNotEmpty()) "$header\n\n$plain" else plain

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        try {
            context.startActivity(Intent.createChooser(sendIntent, null))
        } catch (_: ActivityNotFoundException) {
            context.toast("Couldn't find an application to share lyrics")
        }
    }

    private fun plainLyricsText(): String? {
        val currentText = text?.takeIf { it.isNotBlank() } ?: return null
        return if (isShowingSynchronizedLyrics) {
            KuGou.Lyrics(currentText).sentences
                .mapNotNull { it.second.takeIf(String::isNotBlank) }
                .joinToString("\n")
                .takeIf { it.isNotBlank() }
                ?: currentText
        } else {
            currentText
        }
    }
}

@Composable
fun rememberLyricsState(
    mediaId: String,
    isActive: Boolean,
    mediaMetadataProvider: () -> MediaMetadata,
    durationProvider: () -> Long,
    ensureSongInserted: () -> Unit
): LyricsState {
    val isShowingSynchronizedLyricsState = rememberPreference(isShowingSynchronizedLyricsKey, false)
    val lyricsProviderOrder by rememberPreference(lyricsProviderOrderKey, LyricsProviderOrder.LrcLibFirst)
    val lyricsState = remember(mediaId) { mutableStateOf<Lyrics?>(null) }
    val isErrorState = remember(mediaId) { mutableStateOf(false) }
    val unavailableFixedState = remember(mediaId) { mutableStateOf(false) }
    val unavailableSyncedState = remember(mediaId) { mutableStateOf(false) }
    val syncedSourceLabelState = remember(mediaId) { mutableStateOf<String?>(null) }
    var refetchTrigger by remember(mediaId) { mutableStateOf(0) }
    val coroutineScope = rememberCoroutineScope()

    val currentMediaMetadataProvider by rememberUpdatedState(mediaMetadataProvider)
    val currentDurationProvider by rememberUpdatedState(durationProvider)
    val currentEnsureSongInserted by rememberUpdatedState(ensureSongInserted)
    val currentPlayer by rememberUpdatedState(LocalPlayerServiceBinder.current?.player)

    val state = remember(mediaId, isShowingSynchronizedLyricsState) {
        LyricsState(
            mediaId = mediaId,
            lyricsState = lyricsState,
            isShowingSynchronizedLyricsState = isShowingSynchronizedLyricsState,
            isErrorState = isErrorState,
            unavailableFixedState = unavailableFixedState,
            unavailableSyncedState = unavailableSyncedState,
            syncedSourceLabelState = syncedSourceLabelState,
            coroutineScope = coroutineScope,
            mediaMetadataProvider = { currentMediaMetadataProvider() },
            ensureSongInserted = { currentEnsureSongInserted() },
            onRefetch = { refetchTrigger++ }
        )
    }

    val isShowingSynchronizedLyrics = isShowingSynchronizedLyricsState.value

    LaunchedEffect(mediaId) {
        Database.lyrics(mediaId).distinctUntilChanged().collect { dbLyrics ->
            lyricsState.value = dbLyrics
        }
    }

    LaunchedEffect(mediaId, isActive, isShowingSynchronizedLyrics, lyricsProviderOrder, refetchTrigger) {
        isErrorState.value = false
        if (!isActive) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            val currentDbLyrics = Database.lyricsOnce(mediaId)
            withContext(Dispatchers.Main) {
                lyricsState.value = currentDbLyrics
            }

            if (isShowingSynchronizedLyrics && currentDbLyrics?.synced == null) {
                withContext(Dispatchers.Main) {
                    unavailableSyncedState.value = false
                }
                val mediaMetadata = withContext(Dispatchers.Main) {
                    currentMediaMetadataProvider()
                }
                var duration = withContext(Dispatchers.Main) {
                    currentDurationProvider()
                }

                var attempts = 0
                while (duration == C.TIME_UNSET && attempts < MAX_DURATION_WAIT_ATTEMPTS) {
                    val shouldStopWaiting = withContext(Dispatchers.Main) {
                        val activePlayer = currentPlayer
                        activePlayer != null &&
                            (activePlayer.playerError != null || activePlayer.playbackState == Player.STATE_IDLE)
                    }
                    if (shouldStopWaiting) break

                    delay(DURATION_POLL_INTERVAL_MS)
                    attempts++
                    duration = withContext(Dispatchers.Main) {
                        currentDurationProvider()
                    }
                }

                val durationSeconds = if (duration != C.TIME_UNSET && duration > 0L) duration / 1000 else 0L
                val artist = mediaMetadata.artist?.toString().orEmpty()
                val title = mediaMetadata.title?.toString().orEmpty()
                val album = mediaMetadata.albumTitle?.toString()

                val fetched = fetchSyncedLyricsWithFallback(
                    providerOrder = lyricsProviderOrder,
                    artist = artist,
                    title = title,
                    album = album,
                    durationSeconds = durationSeconds,
                )

                val syncedText = fetched.syncedText
                if (syncedText != null) {
                    withContext(Dispatchers.Main) {
                        syncedSourceLabelState.value = fetched.sourceLabel
                    }
                    withContext(queueDispatcher) {
                        Database.internal.withTransaction {
                            ensureSongExists(mediaId, mediaMetadata, currentEnsureSongInserted)
                            val latest = Database.lyricsOnce(mediaId)
                            Database.upsert(
                                Lyrics(
                                    songId = mediaId,
                                    fixed = latest?.fixed ?: fetched.fallbackPlainText,
                                    synced = syncedText,
                                    offsetMs = latest?.offsetMs ?: 0L
                                )
                            )
                        }
                    }
                } else {
                    if (fetched.fallbackPlainText != null) {
                        withContext(queueDispatcher) {
                            Database.internal.withTransaction {
                                ensureSongExists(mediaId, mediaMetadata, currentEnsureSongInserted)
                                val latest = Database.lyricsOnce(mediaId)
                                if (latest?.fixed == null) {
                                    Database.upsert(
                                        Lyrics(
                                            songId = mediaId,
                                            fixed = fetched.fallbackPlainText,
                                            synced = latest?.synced,
                                            offsetMs = latest?.offsetMs ?: 0L
                                        )
                                    )
                                }
                            }
                        }
                    }
                    withContext(Dispatchers.Main) {
                        if (fetched.hadError) {
                            isErrorState.value = true
                        } else {
                            unavailableSyncedState.value = true
                        }
                    }
                }
            } else if (!isShowingSynchronizedLyrics && currentDbLyrics?.fixed == null) {
                withContext(Dispatchers.Main) {
                    unavailableFixedState.value = false
                }
                val mediaMetadata = withContext(Dispatchers.Main) {
                    currentMediaMetadataProvider()
                }
                val result = Innertube.lyrics(NextBody(videoId = mediaId))

                if (result == null) {
                    withContext(Dispatchers.Main) {
                        isErrorState.value = true
                    }
                } else {
                    result.onSuccess { fixedLyrics ->
                        val fixedText = fixedLyrics?.takeIf { it.isNotBlank() }
                        if (fixedText != null) {
                            withContext(queueDispatcher) {
                                Database.internal.withTransaction {
                                    ensureSongExists(mediaId, mediaMetadata, currentEnsureSongInserted)
                                    val latest = Database.lyricsOnce(mediaId)
                                    Database.upsert(
                                        Lyrics(
                                            songId = mediaId,
                                            fixed = fixedText,
                                            synced = latest?.synced,
                                            offsetMs = latest?.offsetMs ?: 0L
                                        )
                                    )
                                }
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                unavailableFixedState.value = true
                            }
                        }
                    }.onFailure {
                        withContext(Dispatchers.Main) {
                            isErrorState.value = true
                        }
                    }
                }
            } else {
                withContext(Dispatchers.Main) {
                    isErrorState.value = false
                }
            }
        }
    }

    return state
}

private data class SyncedFetchOutcome(
    val syncedText: String?,
    val sourceLabel: String?,
    val fallbackPlainText: String?,
    val hadError: Boolean,
)

private suspend fun fetchSyncedLyricsWithFallback(
    providerOrder: LyricsProviderOrder,
    artist: String,
    title: String,
    album: String?,
    durationSeconds: Long,
): SyncedFetchOutcome {
    var hadError = false
    var fallbackPlain: String? = null

    suspend fun tryLrcLib(): Pair<String, String>? {
        val result = try {
            LrcLib.lyrics(
                artist = artist,
                title = title,
                durationSeconds = durationSeconds,
                album = album,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            hadError = true
            return null
        }
        val outcome = result?.getOrElse {
            hadError = true
            null
        } ?: return null

        if (fallbackPlain == null) {
            fallbackPlain = outcome.plain?.takeIf { it.isNotBlank() }
        }
        val synced = outcome.synced?.takeIf { it.isNotBlank() } ?: return null
        return synced to "LRCLIB"
    }

    suspend fun tryKuGou(): Pair<String, String>? {
        val result = try {
            KuGou.lyrics(
                artist = artist,
                title = title,
                duration = durationSeconds,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            hadError = true
            return null
        }
        val synced = result?.getOrElse {
            hadError = true
            null
        }?.value?.takeIf { it.isNotBlank() } ?: return null
        return synced to "KuGou"
    }

    val hit = when (providerOrder) {
        LyricsProviderOrder.LrcLibFirst -> tryLrcLib() ?: tryKuGou()
        LyricsProviderOrder.KuGouFirst -> tryKuGou() ?: tryLrcLib()
    }

    return SyncedFetchOutcome(
        syncedText = hit?.first,
        sourceLabel = hit?.second,
        fallbackPlainText = fallbackPlain,
        hadError = hit == null && hadError,
    )
}

const val MIN_LYRICS_OFFSET_MS = -30_000L
const val MAX_LYRICS_OFFSET_MS = 30_000L
private const val MAX_DURATION_WAIT_ATTEMPTS = 50
private const val DURATION_POLL_INTERVAL_MS = 100L

private fun ensureSongExists(
    mediaId: String,
    mediaMetadata: MediaMetadata,
    ensureSongInserted: () -> Unit
) {
    ensureSongInserted()
    Database.insert(
        Song(
            id = mediaId,
            title = mediaMetadata.title?.toString().orEmpty(),
            artistsText = mediaMetadata.artist?.toString(),
            durationText = mediaMetadata.extras?.getString("durationText"),
            thumbnailUrl = mediaMetadata.artworkUri?.toString()
        )
    )
}
