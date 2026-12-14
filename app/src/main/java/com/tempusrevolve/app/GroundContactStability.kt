package com.tempusrevolve.app

internal class GroundContactStability {
    private var since = 0L
    private var firstX = 0f
    private var firstY = 0f
    private var firstZ = 0f

    fun reset() {
        since = 0L
    }

    fun accepts(now: Long, x: Float, y: Float, z: Float): Boolean {
        val dx = x - firstX
        val dz = z - firstZ
        if (since == 0L || dx * dx + dz * dz > 0.30f * 0.30f || kotlin.math.abs(y - firstY) > 0.20f) {
            since = now
            firstX = x
            firstY = y
            firstZ = z
        }
        return now - since >= 800L
    }
}
