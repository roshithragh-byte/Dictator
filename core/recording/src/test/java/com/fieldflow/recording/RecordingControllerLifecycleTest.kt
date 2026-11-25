package com.fieldflow.recording

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RecordingControllerLifecycleTest {

    private lateinit var controller: FakeRecordingController

    @Before
    fun setUp() {
        controller = FakeRecordingController()
    }

    @Test
    fun testStartPauseResumeStopSequence() = runBlocking {
        assertEquals(RecordingState.IDLE, controller.snapshot.value.state)

        controller.startRecording("A")
        assertEquals(RecordingState.RECORDING, controller.snapshot.value.state)
        assertEquals("test-rec-1", controller.snapshot.value.activeRecordingId)
        assertEquals("A", controller.snapshot.value.activeFolderId)

        controller.pauseRecording()
        assertEquals(RecordingState.PAUSED, controller.snapshot.value.state)

        controller.resumeRecording()
        assertEquals(RecordingState.RECORDING, controller.snapshot.value.state)

        val finalizedId = controller.stopRecording()
        assertEquals("test-rec-1", finalizedId)
        assertEquals(RecordingState.IDLE, controller.snapshot.value.state)
    }

    @Test
    fun testLockPreventsStateChanges() = runBlocking {
        controller.startRecording("B")
        assertEquals(RecordingState.RECORDING, controller.snapshot.value.state)

        // Lock dictaphone
        controller.toggleLock()
        assertTrue(controller.snapshot.value.isLocked)

        // Attempting to pause or stop while locked is ignored
        controller.pauseRecording()
        assertEquals(RecordingState.RECORDING, controller.snapshot.value.state)

        val stoppedId = controller.stopRecording()
        assertEquals(null, stoppedId)
        assertEquals(RecordingState.RECORDING, controller.snapshot.value.state)

        // Unlock dictaphone
        controller.toggleLock()
        assertFalse(controller.snapshot.value.isLocked)

        // Stop succeeds now
        val realStoppedId = controller.stopRecording()
        assertEquals("test-rec-1", realStoppedId)
        assertEquals(RecordingState.IDLE, controller.snapshot.value.state)
    }
}
