package com.fieldflow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingStatusTest {

    @Test
    fun testValidTransitions() {
        assertTrue(RecordingStatus.CREATED.canTransitionTo(RecordingStatus.RECORDING))
        assertTrue(RecordingStatus.RECORDING.canTransitionTo(RecordingStatus.SLIDE_LOCKED))
        assertTrue(RecordingStatus.RECORDING.canTransitionTo(RecordingStatus.FINALIZING))
        assertTrue(RecordingStatus.SLIDE_LOCKED.canTransitionTo(RecordingStatus.FINALIZING))
        assertTrue(RecordingStatus.FINALIZING.canTransitionTo(RecordingStatus.QUEUED))
        assertTrue(RecordingStatus.QUEUED.canTransitionTo(RecordingStatus.TRANSCRIBING))
        assertTrue(RecordingStatus.TRANSCRIBING.canTransitionTo(RecordingStatus.TRANSCRIBED))
    }

    @Test
    fun testInterruptAndFailureTransitions() {
        assertTrue(RecordingStatus.RECORDING.canTransitionTo(RecordingStatus.INTERRUPTED))
        assertTrue(RecordingStatus.SLIDE_LOCKED.canTransitionTo(RecordingStatus.INTERRUPTED))
        assertTrue(RecordingStatus.TRANSCRIBING.canTransitionTo(RecordingStatus.FAILED))
        assertTrue(RecordingStatus.FAILED.canTransitionTo(RecordingStatus.QUEUED)) // Retry
        assertTrue(RecordingStatus.INTERRUPTED.canTransitionTo(RecordingStatus.QUEUED)) // Recovery
    }

    @Test
    fun testInvalidTransitions() {
        // Cannot jump directly from CREATED to TRANSCRIBED
        assertFalse(RecordingStatus.CREATED.canTransitionTo(RecordingStatus.TRANSCRIBED))
        // Cannot transition out of TRANSCRIBED (terminal)
        assertFalse(RecordingStatus.TRANSCRIBED.canTransitionTo(RecordingStatus.RECORDING))
        assertFalse(RecordingStatus.TRANSCRIBED.canTransitionTo(RecordingStatus.QUEUED))
        // Cannot transition from QUEUED back to RECORDING
        assertFalse(RecordingStatus.QUEUED.canTransitionTo(RecordingStatus.RECORDING))
    }

    @Test
    fun testFromStringParsing() {
        assertEquals(RecordingStatus.RECORDING, RecordingStatus.fromString("RECORDING"))
        assertEquals(RecordingStatus.RECORDING, RecordingStatus.fromString("recording"))
        assertEquals(RecordingStatus.FAILED, RecordingStatus.fromString("ERROR"))
        assertEquals(RecordingStatus.FAILED, RecordingStatus.fromString("FAILED"))
        assertEquals(RecordingStatus.CREATED, RecordingStatus.fromString("unknown_val"))
    }
}
