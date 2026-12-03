package com.fieldflow.widget

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCaptureNonceTest {

    @After
    fun tearDown() {
        QuickCaptureNonce.clearForTesting()
    }

    @Test
    fun mintedNonceIsSingleUseAndRejectsExternalOrReplayedIntents() {
        val nonce = QuickCaptureNonce.mint()

        // External intent without nonce or with wrong nonce must be rejected
        assertFalse(QuickCaptureNonce.consume(null))
        assertFalse(QuickCaptureNonce.consume(""))
        assertFalse(QuickCaptureNonce.consume("forged-external-token"))

        // Legitimate trampoline nonce succeeds once
        assertTrue(QuickCaptureNonce.consume(nonce))

        // Replay of the same nonce is rejected
        assertFalse(QuickCaptureNonce.consume(nonce))
    }
}
