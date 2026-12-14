package com.tempusrevolve.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class RevolveGuidanceTest {
    @Test
    fun pointsAcrossTheDateLineAndWrapsRelativeBearingAtNorth() {
        val offset = geographicOffset(0.0, 179.999, 0.0, -179.999)
        assertEquals(222.4, offset.distanceMetres, 0.1)
        assertEquals(90.0, offset.bearingDegrees, 0.01)
        assertEquals(2.0, GeographicOffset(30.0, 1.0).relativeBearing(359.0, 1.0)!!, 0.01)
        assertEquals(-2.0, GeographicOffset(30.0, 359.0).relativeBearing(1.0, 1.0)!!, 0.01)
    }

    @Test
    fun suppressesBearingWhenTheTargetIsWithinPositionUncertainty() {
        assertNull(GeographicOffset(9.0, 90.0).relativeBearing(0.0, 5.0))
    }

    @Test
    fun readsCameraHeadingFromEastUpSouthAndSuppressesItWhenAimedStraightDown() {
        val halfTurn = sqrt(0.5f)
        assertEquals(0.0, cameraHeadingDegrees(floatArrayOf(0f, 0f, 0f, 1f))!!, 0.01)
        assertEquals(90.0, cameraHeadingDegrees(floatArrayOf(0f, -halfTurn, 0f, halfTurn))!!, 0.01)
        assertNull(cameraHeadingDegrees(floatArrayOf(-halfTurn, 0f, 0f, halfTurn)))
    }

    @Test
    fun avoidsTurningTheCameraWhenTheTargetMayAlreadyBeInFront() {
        assertNull(CameraTurn.towardBearing(31.0, 10.0))
        assertEquals(CameraTurn.Left, CameraTurn.towardBearing(-50.0, 10.0))
        assertEquals(CameraTurn.Right, CameraTurn.towardBearing(50.0, 10.0))
    }

    @Test
    fun usesTheScreenTopWhenTheCameraPointsDown() {
        val flat = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        assertEquals(0.0, magneticHeadingDegrees(flat, 0), 0.01)
        assertEquals(90.0, magneticHeadingDegrees(flat, 1), 0.01)
        assertEquals(180.0, magneticHeadingDegrees(flat, 2), 0.01)
        assertEquals(270.0, magneticHeadingDegrees(flat, 3), 0.01)

        val upright = floatArrayOf(0f, 0f, -1f, 1f, 0f, 0f, 0f, -1f, 0f)
        assertEquals(90.0, magneticHeadingDegrees(upright, 0), 0.01)
    }

    @Test
    fun showsDistanceOutsideTheZoneEvenWithoutHeading() {
        val view = GeographicOffset(81.0, 90.0)
        assertFalse(view.outsideViewpoint(radiusMetres = 20.0, accuracyMetres = 62.0))
        assertTrue(view.outsideViewpoint(radiusMetres = 20.0, accuracyMetres = 30.0))
        assertEquals(RevolveGuidance.Walk(null, 81, true), RevolveGuidance.Walk.toward(view, null, true))
        val turn = view.relativeBearing(0.0, 30.0)
        assertEquals(RevolveGuidance.Walk(90, 81, true), RevolveGuidance.Walk.toward(view, turn, true))
    }

    @Test
    fun pointsTowardReconstructionWhenItIsOutsideTheCameraFrame() {
        assertNull(CameraTurn.towardProjection(x = 0.5f, depth = 1f, clipX = 0.8f, clipY = -0.5f))
        assertEquals(CameraTurn.Right, CameraTurn.towardProjection(2f, 1f, 3f, 0f))
        assertEquals(CameraTurn.Left, CameraTurn.towardProjection(-2f, 1f, -3f, 0f))
        assertEquals(CameraTurn.Up, CameraTurn.towardProjection(0f, 1f, 0f, 3f))
        assertEquals(CameraTurn.Down, CameraTurn.towardProjection(0f, 1f, 0f, -3f))
        assertEquals(CameraTurn.Around, CameraTurn.towardProjection(0f, -1f, 0f, 0f))
    }
}
