package com.pardeepshyoran.vimusic.utils

const val ACTION_TOGGLE_LIKE = "com.pardeepshyoran.vimusic.toggle_like"
const val ACTION_TOGGLE_LOOP = "com.pardeepshyoran.vimusic.toggle_loop"

/**
 * Matches Media3 `C.TIME_UNSET` (`Long.MIN_VALUE + 1L`) without requiring Android/Media3
 * dependencies so this helper stays pure-JVM testable.
 */
private const val MEDIA_TIME_UNSET = Long.MIN_VALUE + 1L

/**
 * Returns the playback speed to report to `MediaSession`'s `PlaybackState`.
 *
 * When paused, buffering, or stopped (`isPlaying == false`), returns `0f` so Android 13+
 * SystemUI pauses and flattens its animated squiggly seekbar at the current position instead of
 * advancing it. When playing, returns a positive finite speed (`>= 0.01f`).
 */
fun effectiveSessionPlaybackSpeed(isPlaying: Boolean, playbackSpeed: Float): Float {
    if (!isPlaying) return 0f
    if (!playbackSpeed.isFinite()) return 1.0f
    return playbackSpeed.coerceAtLeast(0.01f)
}

/**
 * Returns [durationMs] when it represents a valid positive track duration, or `0L` when unset
 * (`C.TIME_UNSET` / `Long.MIN_VALUE`) or non-positive, preventing stale durations from persisting
 * across track transitions.
 */
fun sanitizeMediaDuration(durationMs: Long): Long =
    if (durationMs > 0L && durationMs != Long.MIN_VALUE && durationMs != MEDIA_TIME_UNSET) {
        durationMs
    } else {
        0L
    }
