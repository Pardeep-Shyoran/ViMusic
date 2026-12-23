package com.pardeepshyoran.vimusic.widget

import android.content.SharedPreferences
import android.os.Bundle

/**
 * Immutable snapshot of playback metadata rendered by the home screen now-playing widget.
 */
data class WidgetState(
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val hasTrack: Boolean = false,
    val mediaId: String? = null,
    val updatedAtMs: Long = 0L
) {
    val displayTitle: String
        get() = sanitizeText(title).ifEmpty { DEFAULT_TITLE }

    val displayArtist: String
        get() = sanitizeText(artist).ifEmpty {
            if (hasTrack) UNKNOWN_ARTIST else DEFAULT_SUBTITLE
        }

    val playPauseAction: String
        get() = if (isPlaying) ACTION_PAUSE else ACTION_PLAY

    val playPauseContentDescription: String
        get() = if (isPlaying) "Pause" else "Play"

    /**
     * Returns a sanitized copy with trimmed/bounded text fields and consistent track flags.
     */
    fun normalized(): WidgetState {
        val cleanTitle = sanitizeText(title)
        val cleanArtist = sanitizeText(artist)
        val cleanMediaId = mediaId?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_MEDIA_ID_LENGTH)
        val effectiveHasTrack = hasTrack || cleanMediaId != null || cleanTitle.isNotEmpty()
        return copy(
            title = cleanTitle,
            artist = cleanArtist,
            isPlaying = if (effectiveHasTrack) isPlaying else false,
            hasTrack = effectiveHasTrack,
            mediaId = cleanMediaId,
            updatedAtMs = updatedAtMs.coerceAtLeast(0L)
        )
    }

    /**
     * Returns a normalized copy with [isPlaying] forced to false while preserving track metadata.
     */
    fun asPaused(): WidgetState = copy(isPlaying = false).normalized()

    /**
     * Pure JVM-safe snapshot map using canonical [WidgetState] keys.
     */
    fun toSnapshotMap(): Map<String, Any?> {
        val normalized = normalized()
        return buildMap {
            put(KEY_TITLE, normalized.title)
            put(KEY_ARTIST, normalized.artist)
            put(KEY_IS_PLAYING, normalized.isPlaying)
            put(KEY_HAS_TRACK, normalized.hasTrack)
            if (normalized.mediaId != null) {
                put(KEY_MEDIA_ID, normalized.mediaId)
            }
            put(KEY_UPDATED_AT_MS, normalized.updatedAtMs)
        }
    }

    /**
     * Serializes this state into a [Bundle] using canonical widget keys.
     */
    fun toBundle(): Bundle {
        val normalized = normalized()
        return Bundle().apply {
            putString(KEY_TITLE, normalized.title)
            putString(KEY_ARTIST, normalized.artist)
            putBoolean(KEY_IS_PLAYING, normalized.isPlaying)
            putBoolean(KEY_HAS_TRACK, normalized.hasTrack)
            if (normalized.mediaId != null) {
                putString(KEY_MEDIA_ID, normalized.mediaId)
            }
            putLong(KEY_UPDATED_AT_MS, normalized.updatedAtMs)
        }
    }

    /**
     * Persists this state into dedicated app-private [SharedPreferences].
     */
    fun saveTo(preferences: SharedPreferences) {
        val normalized = normalized()
        val editor = preferences.edit()
        editor.putString(KEY_TITLE, normalized.title)
        editor.putString(KEY_ARTIST, normalized.artist)
        editor.putBoolean(KEY_IS_PLAYING, normalized.isPlaying)
        editor.putBoolean(KEY_HAS_TRACK, normalized.hasTrack)
        if (normalized.mediaId != null) {
            editor.putString(KEY_MEDIA_ID, normalized.mediaId)
        } else {
            editor.remove(KEY_MEDIA_ID)
        }
        editor.putLong(KEY_UPDATED_AT_MS, normalized.updatedAtMs)
        editor.apply()
    }

    companion object {
        const val PREFS_NAME = "vimusic_widget_state"

        // Matches PlayerService.Action command strings; validated by isAllowedPlaybackCommand
        // before ViMusicWidgetProvider forwards them to PlayerService.
        const val ACTION_PLAY = "com.pardeepshyoran.vimusic.play"
        const val ACTION_PAUSE = "com.pardeepshyoran.vimusic.pause"
        const val ACTION_NEXT = "com.pardeepshyoran.vimusic.next"
        const val ACTION_PREVIOUS = "com.pardeepshyoran.vimusic.previous"

        // Explicit broadcast action routed through ViMusicWidgetProvider so controls work even
        // when PlayerService is stopped.
        const val ACTION_WIDGET_PLAYBACK = "com.pardeepshyoran.vimusic.widget.ACTION_PLAYBACK"
        const val EXTRA_WIDGET_COMMAND = "widget_command"

        // Internal refresh action; provider always reloads from private SharedPreferences.
        const val ACTION_WIDGET_UPDATE = "com.pardeepshyoran.vimusic.widget.ACTION_UPDATE"

        // Matches MainActivity's launch extra for expanding the player sheet.
        const val EXTRA_EXPAND_PLAYER = "expandPlayerBottomSheet"

        const val ARTWORK_FILE_NAME = "widget_artwork.png"
        const val MAX_ARTWORK_PX = 256

        const val KEY_TITLE = "widget_title"
        const val KEY_ARTIST = "widget_artist"
        const val KEY_IS_PLAYING = "widget_is_playing"
        const val KEY_HAS_TRACK = "widget_has_track"
        const val KEY_MEDIA_ID = "widget_media_id"
        const val KEY_UPDATED_AT_MS = "widget_updated_at_ms"

        const val DEFAULT_TITLE = "ViMusic"
        const val DEFAULT_SUBTITLE = "Tap to open"
        const val UNKNOWN_ARTIST = "Unknown artist"

        const val MAX_TEXT_LENGTH = 256
        const val MAX_MEDIA_ID_LENGTH = 128

        private val ALLOWED_PLAYBACK_COMMANDS = setOf(
            ACTION_PLAY,
            ACTION_PAUSE,
            ACTION_NEXT,
            ACTION_PREVIOUS
        )

        fun isAllowedPlaybackCommand(command: String?): Boolean =
            command != null && command in ALLOWED_PLAYBACK_COMMANDS

        fun empty(): WidgetState = WidgetState()

        fun fromTrack(
            mediaId: String?,
            title: String?,
            artist: String?,
            isPlaying: Boolean,
            updatedAtMs: Long = System.currentTimeMillis()
        ): WidgetState {
            val cleanMediaId = mediaId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanTitle = title.orEmpty()
            val cleanArtist = artist.orEmpty()
            val hasTrack = cleanMediaId != null || cleanTitle.isNotBlank() || cleanArtist.isNotBlank()
            return WidgetState(
                title = cleanTitle,
                artist = cleanArtist,
                isPlaying = isPlaying && hasTrack,
                hasTrack = hasTrack,
                mediaId = cleanMediaId,
                updatedAtMs = updatedAtMs
            ).normalized()
        }

        fun fromSnapshotMap(map: Map<String, Any?>): WidgetState {
            val title = (map[KEY_TITLE] as? String).orEmpty()
            val artist = (map[KEY_ARTIST] as? String).orEmpty()
            val isPlaying = (map[KEY_IS_PLAYING] as? Boolean) ?: false
            val hasTrack = (map[KEY_HAS_TRACK] as? Boolean) ?: false
            val mediaId = map[KEY_MEDIA_ID] as? String
            val updatedAtMs = when (val raw = map[KEY_UPDATED_AT_MS]) {
                is Long -> raw
                is Int -> raw.toLong()
                else -> 0L
            }
            return WidgetState(
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                hasTrack = hasTrack,
                mediaId = mediaId,
                updatedAtMs = updatedAtMs
            ).normalized()
        }

        fun fromBundle(bundle: Bundle?): WidgetState {
            if (bundle == null) return empty()
            return WidgetState(
                title = bundle.getString(KEY_TITLE).orEmpty(),
                artist = bundle.getString(KEY_ARTIST).orEmpty(),
                isPlaying = bundle.getBoolean(KEY_IS_PLAYING, false),
                hasTrack = bundle.getBoolean(KEY_HAS_TRACK, false),
                mediaId = bundle.getString(KEY_MEDIA_ID),
                updatedAtMs = bundle.getLong(KEY_UPDATED_AT_MS, 0L)
            ).normalized()
        }

        fun loadFrom(preferences: SharedPreferences): WidgetState =
            WidgetState(
                title = preferences.getString(KEY_TITLE, "").orEmpty(),
                artist = preferences.getString(KEY_ARTIST, "").orEmpty(),
                isPlaying = preferences.getBoolean(KEY_IS_PLAYING, false),
                hasTrack = preferences.getBoolean(KEY_HAS_TRACK, false),
                mediaId = preferences.getString(KEY_MEDIA_ID, null),
                updatedAtMs = preferences.getLong(KEY_UPDATED_AT_MS, 0L)
            ).normalized()

        private fun sanitizeText(raw: String): String =
            raw.trim().take(MAX_TEXT_LENGTH)
    }
}
