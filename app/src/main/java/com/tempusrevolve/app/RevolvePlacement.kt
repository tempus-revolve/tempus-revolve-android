package com.tempusrevolve.app

import com.google.ar.core.TrackingState

internal class RevolvePlacement {
    private var readySince: Long? = null
    private val ground = GroundContactStability()
    private var terrainRequest: Any? = null
    private var cancelTerrain: (() -> Unit)? = null

    fun interrupt() {
        readySince = null
        ground.reset()
        val cancel = cancelTerrain
        terrainRequest = null
        cancelTerrain = null
        cancel?.invoke()
    }

    fun trackingReady(now: Long): Boolean {
        val since = readySince ?: now.also { readySince = it }
        return now - since >= 1_000L
    }

    fun groundReady(now: Long, x: Float, y: Float, z: Float): Boolean = ground.accepts(now, x, y, z)

    fun resetGround() = ground.reset()

    fun requestTerrain(start: (takeResult: () -> Boolean) -> (() -> Unit)) {
        if (terrainRequest != null) return
        val ticket = Any()
        terrainRequest = ticket
        try {
            val cancel = start {
                if (terrainRequest !== ticket) false else {
                    terrainRequest = null
                    cancelTerrain = null
                    true
                }
            }
            if (terrainRequest === ticket) cancelTerrain = cancel
        } catch (error: RuntimeException) {
            interrupt()
            throw error
        }
    }
}

internal enum class InstalledAnchorState { Visible, WaitingForTracking, RequiresRetry }

internal fun installedAnchorState(camera: TrackingState, anchor: TrackingState): InstalledAnchorState = when {
    anchor == TrackingState.STOPPED -> InstalledAnchorState.RequiresRetry
    camera == TrackingState.TRACKING && anchor == TrackingState.TRACKING -> InstalledAnchorState.Visible
    else -> InstalledAnchorState.WaitingForTracking
}
