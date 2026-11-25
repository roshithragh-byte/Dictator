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
            CREATED -> next in setOf(RECORDING, INTERRUPTED, FAILED)
            RECORDING -> next in setOf(SLIDE_LOCKED, FINALIZING, INTERRUPTED, FAILED)
            SLIDE_LOCKED -> next in setOf(FINALIZING, INTERRUPTED, FAILED)
            FINALIZING -> next in setOf(QUEUED, INTERRUPTED, FAILED)
            QUEUED -> next in setOf(TRANSCRIBING, INTERRUPTED, FAILED)
            TRANSCRIBING -> next in setOf(TRANSCRIBED, QUEUED, INTERRUPTED, FAILED)
            TRANSCRIBED -> false // Terminal success
            INTERRUPTED -> next in setOf(FINALIZING, QUEUED, FAILED) // Recovery retry
            FAILED -> next in setOf(QUEUED) // Retryable
        }
    }
}
