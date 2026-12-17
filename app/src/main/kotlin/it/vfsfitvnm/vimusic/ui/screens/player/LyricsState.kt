package it.vfsfitvnm.vimusic.ui.screens.player

import android.app.SearchManager
import android.content.ActivityNotFoundException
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.bodies.NextBody
import it.vfsfitvnm.innertube.requests.lyrics
import it.vfsfitvnm.kugou.KuGou
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.models.Lyrics
import it.vfsfitvnm.vimusic.query
import it.vfsfitvnm.vimusic.utils.isShowingSynchronizedLyricsKey
import it.vfsfitvnm.vimusic.utils.rememberPreference
import it.vfsfitvnm.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Stable
class LyricsState(
    val mediaId: String,
    private val lyricsState: State<Lyrics?>,
    isShowingSynchronizedLyricsState: MutableState<Boolean>,
    private val isErrorState: MutableState<Boolean>,
    private val mediaMetadataProvider: () -> MediaMetadata,
    private val ensureSongInserted: () -> Unit,
    private val onRefetch: () -> Unit = {}
) {
    val lyrics: Lyrics? by lyricsState
    var isShowingSynchronizedLyrics: Boolean by isShowingSynchronizedLyricsState
    val text: String? get() = if (isShowingSynchronizedLyrics) lyrics?.synced else lyrics?.fixed
    val isError: Boolean by isErrorState
    val isLoading: Boolean get() = text == null && !isError

    fun editLyrics(newText: String) {
        isErrorState.value = false
        val current = lyrics
        query {
            ensureSongInserted()
            Database.upsert(
                Lyrics(
                    songId = mediaId,
                    fixed = if (isShowingSynchronizedLyrics) current?.fixed else newText,
                    synced = if (isShowingSynchronizedLyrics) newText else current?.synced
                )
            )
        }
    }

    fun refetchLyrics() {
        isErrorState.value = false
        val current = lyrics
        val activeFieldIsNull = if (isShowingSynchronizedLyrics) {
            current?.synced == null
        } else {
            current?.fixed == null
        }

        if (activeFieldIsNull) {
            onRefetch()
        } else {
            query {
                ensureSongInserted()
                Database.upsert(
                    Lyrics(
                        songId = mediaId,
                        fixed = if (isShowingSynchronizedLyrics) current?.fixed else null,
                        synced = if (isShowingSynchronizedLyrics) null else current?.synced
                    )
                )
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

    fun copyLyrics(clipboardManager: ClipboardManager, context: Context) {
        val plain = plainLyricsText()
        if (plain == null) {
            context.toast("No lyrics to copy")
            return
        }
        clipboardManager.setText(AnnotatedString(plain))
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
        context.startActivity(Intent.createChooser(sendIntent, null))
    }

    private fun plainLyricsText(): String? {
        val currentText = text?.takeIf { it.isNotBlank() } ?: return null
        return if (isShowingSynchronizedLyrics) {
            KuGou.Lyrics(currentText).sentences
                .mapNotNull { it.second.takeIf(String::isNotBlank) }
                .joinToString("\n")
                .takeIf { it.isNotBlank() }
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
    val lyricsState = remember(mediaId) { mutableStateOf<Lyrics?>(null) }
    val isErrorState = remember(mediaId) { mutableStateOf(false) }
    var refetchTrigger by remember(mediaId) { mutableStateOf(0) }

    val currentMediaMetadataProvider by rememberUpdatedState(mediaMetadataProvider)
    val currentDurationProvider by rememberUpdatedState(durationProvider)
    val currentEnsureSongInserted by rememberUpdatedState(ensureSongInserted)

    val state = remember(mediaId, isShowingSynchronizedLyricsState) {
        LyricsState(
            mediaId = mediaId,
            lyricsState = lyricsState,
            isShowingSynchronizedLyricsState = isShowingSynchronizedLyricsState,
            isErrorState = isErrorState,
            mediaMetadataProvider = { currentMediaMetadataProvider() },
            ensureSongInserted = { currentEnsureSongInserted() },
            onRefetch = { refetchTrigger++ }
        )
    }

    val isShowingSynchronizedLyrics = isShowingSynchronizedLyricsState.value

    LaunchedEffect(mediaId, isActive, isShowingSynchronizedLyrics, refetchTrigger) {
        isErrorState.value = false
        if (!isActive) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            Database.lyrics(mediaId).collect { dbLyrics ->
                lyricsState.value = dbLyrics

                if (isShowingSynchronizedLyrics && dbLyrics?.synced == null) {
                    val mediaMetadata = withContext(Dispatchers.Main) {
                        currentMediaMetadataProvider()
                    }
                    var duration = withContext(Dispatchers.Main) {
                        currentDurationProvider()
                    }

                    while (duration == C.TIME_UNSET) {
                        delay(100)
                        duration = withContext(Dispatchers.Main) {
                            currentDurationProvider()
                        }
                    }

                    val result = KuGou.lyrics(
                        artist = mediaMetadata.artist?.toString() ?: "",
                        title = mediaMetadata.title?.toString() ?: "",
                        duration = duration / 1000
                    )

                    if (result == null) {
                        isErrorState.value = true
                    } else {
                        result.onSuccess { syncedLyrics ->
                            query {
                                currentEnsureSongInserted()
                                Database.upsert(
                                    Lyrics(
                                        songId = mediaId,
                                        fixed = dbLyrics?.fixed,
                                        synced = syncedLyrics?.value ?: ""
                                    )
                                )
                            }
                        }.onFailure {
                            isErrorState.value = true
                        }
                    }
                } else if (!isShowingSynchronizedLyrics && dbLyrics?.fixed == null) {
                    val result = Innertube.lyrics(NextBody(videoId = mediaId))

                    if (result == null) {
                        isErrorState.value = true
                    } else {
                        result.onSuccess { fixedLyrics ->
                            query {
                                currentEnsureSongInserted()
                                Database.upsert(
                                    Lyrics(
                                        songId = mediaId,
                                        fixed = fixedLyrics ?: "",
                                        synced = dbLyrics?.synced
                                    )
                                )
                            }
                        }.onFailure {
                            isErrorState.value = true
                        }
                    }
                } else {
                    isErrorState.value = false
                }
            }
        }
    }

    return state
}
