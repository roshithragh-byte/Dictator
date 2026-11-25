package com.fieldflow.recording

import kotlinx.coroutines.flow.StateFlow

/**
 * SDD Section 7.3: Shared Recording Contract.
 *
 * All recording control surfaces (Main LCD Dictaphone UI, Floating Overlay, Notification Controls)
 * must communicate through this unified contract.
 */
interface RecordingController {

    val snapshot: StateFlow<RecordingSnapshot>

    suspend fun startRecording(folderId: String = "A")

    suspend fun pauseRecording()

    suspend fun resumeRecording()

    suspend fun stopRecording(): String?

    fun toggleLock()
}
