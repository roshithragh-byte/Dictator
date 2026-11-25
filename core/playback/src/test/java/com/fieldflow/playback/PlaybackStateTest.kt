package com.fieldflow.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStateTest {

    @Test
    fun testRepeatRangeValidation() {
        val none = RepeatRange()
        assertFalse(none.isEnabled)

        val partial = RepeatRange(pointAMs = 1000L, pointBMs = null)
        assertFalse(partial.isEnabled)

        val invalid = RepeatRange(pointAMs = 5000L, pointBMs = 2000L)
        assertFalse(invalid.isEnabled)

        val valid = RepeatRange(pointAMs = 1000L, pointBMs = 4000L)
        assertTrue(valid.isEnabled)
    }

    @Test
    fun testDefaultPlaybackSnapshot() {
        val snapshot = PlaybackSnapshot()
        assertEquals(PlaybackState.IDLE, snapshot.state)
        assertEquals(0L, snapshot.currentPositionMs)
        assertEquals(1.0f, snapshot.playbackSpeed, 0.001f)
    }
}
