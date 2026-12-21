package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionStateHelperTest {
    @Test
    fun `effectiveSessionPlaybackSpeed returns zero when not playing`() {
        assertEquals(0f, effectiveSessionPlaybackSpeed(isPlaying = false, playbackSpeed = 1.0f), 0f)
        assertEquals(0f, effectiveSessionPlaybackSpeed(isPlaying = false, playbackSpeed = 0.5f), 0f)
        assertEquals(0f, effectiveSessionPlaybackSpeed(isPlaying = false, playbackSpeed = 1.75f), 0f)
        assertEquals(0f, effectiveSessionPlaybackSpeed(isPlaying = false, playbackSpeed = Float.NaN), 0f)
    }

    @Test
    fun `effectiveSessionPlaybackSpeed preserves positive finite speeds when playing`() {
        assertEquals(0.5f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = 0.5f), 0.0001f)
        assertEquals(1.0f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = 1.0f), 0.0001f)
        assertEquals(1.75f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = 1.75f), 0.0001f)
    }

    @Test
    fun `effectiveSessionPlaybackSpeed clamps non-positive and falls back on non-finite speeds when playing`() {
        assertEquals(0.01f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = 0f), 0.0001f)
        assertEquals(0.01f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = -1.5f), 0.0001f)
        assertEquals(1.0f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = Float.NaN), 0.0001f)
        assertEquals(1.0f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1.0f, effectiveSessionPlaybackSpeed(isPlaying = true, playbackSpeed = Float.NEGATIVE_INFINITY), 0.0001f)
    }

    @Test
    fun `sanitizeMediaDuration zeroes unset, negative, and zero durations`() {
        val cTimeUnset = Long.MIN_VALUE + 1L
        assertEquals(0L, sanitizeMediaDuration(cTimeUnset))
        assertEquals(0L, sanitizeMediaDuration(Long.MIN_VALUE))
        assertEquals(0L, sanitizeMediaDuration(-1L))
        assertEquals(0L, sanitizeMediaDuration(-5000L))
        assertEquals(0L, sanitizeMediaDuration(0L))
    }

    @Test
    fun `sanitizeMediaDuration preserves valid positive durations`() {
        assertEquals(1L, sanitizeMediaDuration(1L))
        assertEquals(185_000L, sanitizeMediaDuration(185_000L))
        assertEquals(3_600_000L, sanitizeMediaDuration(3_600_000L))
    }

    @Test
    fun `custom action constants are distinct and non-blank`() {
        assertTrue(ACTION_TOGGLE_LIKE.isNotBlank())
        assertTrue(ACTION_TOGGLE_LOOP.isNotBlank())
        assertNotEquals(ACTION_TOGGLE_LIKE, ACTION_TOGGLE_LOOP)
    }
}
