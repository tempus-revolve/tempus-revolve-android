package com.tempusrevolve.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroundContactStabilityTest {
    @Test
    fun requiresStablePositionAndHeightBeforePlacement() {
        val ground = GroundContactStability()
        assertFalse(ground.accepts(1_000L, 0f, 0f, 0f))
        assertFalse(ground.accepts(1_799L, 0.1f, 0.1f, 0.1f))
        assertTrue(ground.accepts(1_800L, 0.1f, 0.1f, 0.1f))
    }

    @Test
    fun beginsNewWindowAfterVerticalOrHorizontalCorrectionOrTrackingLoss() {
        val ground = GroundContactStability()
        assertFalse(ground.accepts(1_000L, 0f, 0f, 0f))
        assertFalse(ground.accepts(1_800L, 0f, 0.3f, 0f))
        assertFalse(ground.accepts(2_600L, 0.4f, 0.3f, 0f))
        assertTrue(ground.accepts(3_400L, 0.4f, 0.3f, 0f))
        ground.reset()
        assertFalse(ground.accepts(4_200L, 0.4f, 0.3f, 0f))
    }
}
