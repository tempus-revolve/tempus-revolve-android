package com.tempusrevolve.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoricalSiteTest {
    private val site = HistoricalSite(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 20.0, 2.0, 1.0, 5.0)

    @Test
    fun rotatesModelPositiveZToCardinalBearingsInEastUpSouth() {
        assertBearing(0.0, east = 0f, south = -1f)
        assertBearing(90.0, east = 1f, south = 0f)
        assertBearing(180.0, east = 0f, south = 1f)
        assertBearing(270.0, east = -1f, south = 0f)
    }

    @Test
    fun requiresThePositionAndItsReportedUncertaintyToFitTheViewZone() {
        assertTrue(site.canStartFrom(0.0, 0.0, 2.0))
        // A 0.00017° change in latitude is about 18.9 m.
        assertTrue(site.canStartFrom(0.00017, 0.0, 1.0))
        assertFalse(site.canStartFrom(0.00017, 0.0, 2.0))
        assertFalse(site.canStartFrom(0.00020, 0.0, 0.0))
    }

    @Test
    fun requiresAllReportedAccuraciesToMeetTheirConfiguredThresholds() {
        assertTrue(site.acceptsAccuracy(2.0, 1.0, 5.0))
        assertFalse(site.acceptsAccuracy(2.1, 1.0, 5.0))
        assertFalse(site.acceptsAccuracy(2.0, 1.1, 5.0))
        assertFalse(site.acceptsAccuracy(2.0, 1.0, 5.1))
        assertFalse(site.acceptsAccuracy(Double.NaN, 1.0, 5.0))
        assertFalse(site.acceptsAccuracy(2.0, -1.0, 5.0))
    }

    private fun assertBearing(bearing: Double, east: Float, south: Float) {
        val (x, y, z, w) = site.copy(positiveZBearingDegrees = bearing).orientation()
        val tolerance = 0.00001f
        assertEquals(1f, x * x + y * y + z * z + w * w, tolerance)
        assertEquals(east, 2 * (x * z + y * w), tolerance)
        assertEquals(0f, 2 * (y * z - x * w), tolerance)
        assertEquals(south, 1 - 2 * (x * x + y * y), tolerance)
    }
}
