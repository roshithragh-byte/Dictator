package com.fieldflow.data

/**
 * S1-1: Typed recording lifecycle states with explicit transition validation.
 *
 * Lifecycle paths:
 * Normal: CREATED -> RECORDING -> [SLIDE_LOCKED] -> FINALIZING -> QUEUED -> TRANSCRIBING -> TRANSCRIBED
 * Interrupt: RECORDING / SLIDE_LOCKED / FINALIZING -> INTERRUPTED
 * Error: QUEUED / TRANSCRIBING -> FAILED (with retry back to QUEUED)
 */
enum class RecordingStatus {
    CREATED,
    RECORDING,
    SLIDE_LOCKED,
    FINALIZING,
    QUEUED,
    TRANSCRIBING,
    TRANSCRIBED,
    PENDING_MODEL,
    AUDIO_ONLY,
    INTERRUPTED,
    FAILED;

    companion object {
        fun fromString(value: String): RecordingStatus {
            return try {
                valueOf(value.uppercase())
            } catch (e: IllegalArgumentException) {
                if (value.equals("ERROR", ignoreCase = true)) FAILED else CREATED
            }
        }
    }

    /**
     * Enforces the valid transition contract.
     */
    fun canTransitionTo(next: RecordingStatus): Boolean {
        if (this == next) return true
        return when (this) {
            CREATED -> next in setOf(RECORDING, AUDIO_ONLY, INTERRUPTED, FAILED)
            RECORDING -> next in setOf(SLIDE_LOCKED, FINALIZING, AUDIO_ONLY, INTERRUPTED, FAILED)
            SLIDE_LOCKED -> next in setOf(FINALIZING, INTERRUPTED, FAILED)
            FINALIZING -> next in setOf(QUEUED, AUDIO_ONLY, INTERRUPTED, FAILED)
            QUEUED -> next in setOf(TRANSCRIBING, PENDING_MODEL, INTERRUPTED, FAILED)
            TRANSCRIBING -> next in setOf(TRANSCRIBED, PENDING_MODEL, QUEUED, INTERRUPTED, FAILED)
            TRANSCRIBED -> false // Terminal success
            PENDING_MODEL -> next in setOf(QUEUED, TRANSCRIBING, FAILED) // Retryable once model installed
            AUDIO_ONLY -> next in setOf(QUEUED, TRANSCRIBING, FAILED)
            INTERRUPTED -> next in setOf(FINALIZING, QUEUED, FAILED) // Recovery retry
            FAILED -> next in setOf(QUEUED) // Retryable
        }
    }
}
