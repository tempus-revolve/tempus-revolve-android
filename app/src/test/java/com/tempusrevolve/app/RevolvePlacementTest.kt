package com.tempusrevolve.app

import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RevolvePlacementTest {
    @Test
    fun interruptionRestartsTheTrackingAndGroundWindows() {
        val attempt = RevolvePlacement()
        assertFalse(attempt.trackingReady(0))
        assertTrue(attempt.trackingReady(1000))
        assertFalse(attempt.groundReady(1000, 0f, 0f, 0f))
        assertFalse(attempt.groundReady(1700, 0f, 0.21f, 0f))
        attempt.interrupt()
        assertFalse(attempt.trackingReady(2000))
        assertFalse(attempt.trackingReady(2999))
        assertTrue(attempt.trackingReady(3000))
        assertFalse(attempt.groundReady(3000, 0f, 0.21f, 0f))
        assertTrue(attempt.groundReady(3800, 0f, 0.21f, 0f))
        attempt.resetGround()
        assertFalse(attempt.groundReady(3801, 0f, 0.21f, 0f))
    }

    @Test
    fun interruptionInvalidatesLateResultsAndCancelsOnlyOnce() {
        val attempt = RevolvePlacement()
        lateinit var oldResult: () -> Boolean
        lateinit var newResult: () -> Boolean
        var cancellations = 0
        attempt.requestTerrain { takeResult ->
            oldResult = takeResult
            val cancel: () -> Unit = {
                cancellations++
                assertFalse(takeResult())
            }
            cancel
        }
        attempt.requestTerrain { error("Terrain request already pending") }
        attempt.interrupt()
        attempt.interrupt()
        assertEquals(1, cancellations)

        attempt.requestTerrain { takeResult ->
            newResult = takeResult
            val cancel: () -> Unit = { cancellations++ }
            cancel
        }
        assertFalse(oldResult())
        assertTrue(newResult())
        assertFalse(newResult())
        attempt.interrupt()
        assertEquals(1, cancellations)
    }

    @Test
    fun completionDuringStartDoesNotLeaveARequestPending() {
        val attempt = RevolvePlacement()
        var completions = 0
        repeat(2) {
            attempt.requestTerrain { takeResult ->
                assertTrue(takeResult())
                completions++
                val cancel: () -> Unit = { error("Completed request was cancelled") }
                cancel
            }
        }
        assertEquals(2, completions)
        attempt.interrupt()
    }

    @Test
    fun installedAnchorIsReusedAfterTrackingReturnsAndStoppedAnchorRequiresRetry() {
        val tracking = TrackingState.TRACKING
        val paused = TrackingState.PAUSED
        assertEquals(InstalledAnchorState.Visible, installedAnchorState(tracking, tracking))
        assertEquals(InstalledAnchorState.WaitingForTracking, installedAnchorState(paused, tracking))
        assertEquals(InstalledAnchorState.WaitingForTracking, installedAnchorState(tracking, paused))
        assertEquals(InstalledAnchorState.Visible, installedAnchorState(tracking, tracking))
        assertEquals(InstalledAnchorState.RequiresRetry, installedAnchorState(tracking, TrackingState.STOPPED))
    }
}
