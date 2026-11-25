package com.fieldflow.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingStateTest {

    @Test
    fun testIsActiveProperty() {
        assertFalse(RecordingState.IDLE.isActive)
        assertTrue(RecordingState.RECORDING.isActive)
        assertTrue(RecordingState.PAUSED.isActive)
        assertFalse(RecordingState.FINALIZING.isActive)
        assertFalse(RecordingState.ERROR.isActive)
    }

    @Test
    fun testDefaultSnapshot() {
        val snapshot = RecordingSnapshot()
        assertEquals(RecordingState.IDLE, snapshot.state)
        assertEquals("A", snapshot.activeFolderId)
        assertEquals(0L, snapshot.elapsedDurationMs)
        assertEquals(0f, snapshot.amplitudeNormalized, 0.001f)
        assertFalse(snapshot.isLocked)
    }
}
