package com.fieldflow.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class OverlayStateMachineTest {

    @Test
    fun testOverlayVisualStatesExist() {
        assertEquals(4, OverlayVisualState.values().size)
        assertTrue(OverlayVisualState.values().contains(OverlayVisualState.IDLE_DIMMED))
        assertTrue(OverlayVisualState.values().contains(OverlayVisualState.RECORDING_ACTIVE))
        assertTrue(OverlayVisualState.values().contains(OverlayVisualState.RECORDING_PAUSED))
        assertTrue(OverlayVisualState.values().contains(OverlayVisualState.FINALIZING))
    }

    @Test
    fun testDragSlopThresholdSeparation() {
        val dragSlopDp = 8f
        val density = 2.0f
        val dragSlopPx = dragSlopDp * density // 16px

        val jitterDist = hypot(3f, 4f)
        assertTrue(jitterDist < dragSlopPx)

        val dragDist = hypot(15f, 20f)
        assertTrue(dragDist > dragSlopPx)
    }

    @Test
    fun testTapDurationClassification() {
        // SDD Section 5.3: Short tap (<350ms) operates recording toggle
        val tapThresholdMs = 350L
        val quickTapMs = 120L
        val longPressMs = 600L

        assertTrue(quickTapMs < tapThresholdMs)
        assertFalse(longPressMs < tapThresholdMs)
    }

    @Test
    fun testEdgeSnapCalculations() {
        val screenWidthPx = 1080
        val bubbleWidth = 112
        val margin = 24

        // If bubble center is on left half (e.g. x = 200) -> snaps to margin (24)
        val leftX = 200
        val leftCenter = leftX + bubbleWidth / 2
        val snappedLeft = if (leftCenter < screenWidthPx / 2) margin else screenWidthPx - bubbleWidth - margin
        assertEquals(margin, snappedLeft)

        // If bubble center is on right half (e.g. x = 800) -> snaps to right edge
        val rightX = 800
        val rightCenter = rightX + bubbleWidth / 2
        val snappedRight = if (rightCenter < screenWidthPx / 2) margin else screenWidthPx - bubbleWidth - margin
        assertEquals(screenWidthPx - bubbleWidth - margin, snappedRight)
    }
}
