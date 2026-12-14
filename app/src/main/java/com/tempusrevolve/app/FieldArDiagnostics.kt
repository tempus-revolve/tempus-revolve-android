package com.tempusrevolve.app

import android.media.Image
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Earth
import com.google.ar.core.Frame
import com.google.ar.core.GeospatialPose
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal class FieldArDiagnostics(private val report: ArDiagnostics) {
    private val id = UUID.randomUUID().toString().take(8)
    private var lastSample = -SampleIntervalMs
    private var lastWait = -WaitIntervalMs

    fun record(event: String) = report.record("field_ar run=$id $event")

    fun waiting(now: Long, reason: String, frame: Frame, pose: GeospatialPose?, target: Pose? = null, ground: Pose? = null) {
        if (now - lastWait < WaitIntervalMs) return
        lastWait = now
        record(
            "waiting reason=$reason cameraTracking=${frame.camera.trackingState} " +
                "cameraFailure=${frame.camera.trackingFailureReason} ${accuracy(pose)}" +
                if (target == null) "" else " rangeM=${metric(horizontalRange(frame.camera.pose, target))}" +
                    " planeMinusTerrainM=${metric(ground?.let { it.ty() - target.ty() })}"
        )
    }

    fun locked(frame: Frame, pose: GeospatialPose, terrain: Pose, ground: Pose, base: Pose, earth: Earth, site: HistoricalSite) {
        record(
            "ground_locked ${accuracy(pose)} ${offset(earth, site, base)} " +
                "rangeM=${metric(horizontalRange(frame.camera.pose, base))} " +
                "planeMinusTerrainM=${metric(ground.ty() - terrain.ty())} " +
                "baseMinusTerrainM=${metric(base.ty() - terrain.ty())} " +
                "baseMinusPlaneM=${metric(base.ty() - ground.ty())}"
        )
        lastSample = -SampleIntervalMs
    }

    fun markReport(modelShown: Boolean) {
        record("report_requested modelShown=$modelShown")
        lastSample = -SampleIntervalMs
    }

    fun sample(
        now: Long, frame: Frame, session: Session, site: HistoricalSite, base: Pose,
        heightMetres: Float, modelShown: Boolean
    ) {
        if (now - lastSample < SampleIntervalMs) return
        lastSample = now
        val earth = session.earth
        val depthMode = session.config.depthMode
        val camera = frame.camera.pose
        val ground = runCatching { frame.verifiedGroundUnder(base) }.getOrNull()
        val geo = earth?.takeIf { it.trackingState == TrackingState.TRACKING }
        val pose = geo?.let { runCatching { it.cameraGeospatialPose }.getOrNull() }
        val depth = if (modelShown) depthProbes(frame, base, heightMetres, depthMode) else "model_hidden"
        record(
            "sample modelShown=$modelShown earthTracking=${earth?.trackingState ?: "unavailable"} " +
                "${accuracy(pose)} ${offset(geo, site, base)} " +
                "rangeM=${metric(horizontalRange(camera, base))} cameraAboveBaseM=${metric(camera.ty() - base.ty())} " +
                "plane=${if (ground != null) "available" else if (frame.isOutsideGroundRange(base)) "out_of_range" else "no_usable_hit"} " +
                "baseMinusPlaneM=${metric(ground?.let { base.ty() - it.ty() })} " +
                "depthMode=$depthMode depthAt02_10_35pct=$depth"
        )
    }

    private fun depthProbes(frame: Frame, base: Pose, heightMetres: Float, mode: Config.DepthMode): String {
        if (mode != Config.DepthMode.AUTOMATIC) return "inactive"
        val projection = FloatArray(16)
        val camera = frame.camera
        camera.getProjectionMatrix(projection, 0, 0.1f, 1000f)
        val inverse = camera.displayOrientedPose.inverse()
        return try {
            frame.acquireDepthImage16Bits().use { image ->
                listOf(0.02f, 0.10f, 0.35f).joinToString(",") { fraction ->
                    val (x, y, z) = inverse.transformPoint(base.transformPoint(floatArrayOf(0f, fraction * heightMetres, 0f)))
                    val modelDepth = -z
                    if (modelDepth <= 0.1f) return@joinToString "behind"
                    val screenX = (projection[0] * x + projection[8] * z) / modelDepth
                    val screenY = (projection[5] * y + projection[9] * z) / modelDepth
                    if (screenX !in -1f..1f || screenY !in -1f..1f) return@joinToString "offscreen"
                    val uv = FloatArray(2)
                    frame.transformCoordinates2d(
                        Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, floatArrayOf(screenX, screenY),
                        Coordinates2d.TEXTURE_NORMALIZED, uv
                    )
                    val sceneDepth = image.depthMetresAt(uv[0], uv[1])
                    "${metric(modelDepth)}/${metric(sceneDepth)}/${metric(sceneDepth?.minus(modelDepth))}"
                }
            }
        } catch (error: Exception) {
            "unavailable_${error.javaClass.simpleName}"
        }
    }

    private fun Image.depthMetresAt(u: Float, v: Float): Float? {
        if (u !in 0f..<1f || v !in 0f..<1f) return null
        val plane = planes[0]
        val buffer = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
        val index = (v * height).toInt() * plane.rowStride + (u * width).toInt() * plane.pixelStride
        return (buffer.getShort(index).toInt() and 0xffff).takeIf { it > 0 }?.div(1000f)
    }

    private fun offset(earth: Earth?, site: HistoricalSite, base: Pose): String {
        val converted = earth?.let { runCatching { it.getGeospatialPose(base) }.getOrNull() }
            ?: return "anchorEastNorthM=na,na"
        val delta = geographicOffset(site.latitude, site.longitude, converted.latitude, converted.longitude)
        val radians = Math.toRadians(delta.bearingDegrees)
        return "anchorEastNorthM=${metric(delta.distanceMetres * sin(radians))},${metric(delta.distanceMetres * cos(radians))}"
    }

    private fun accuracy(pose: GeospatialPose?): String =
        "horizontalM=${metric(pose?.horizontalAccuracy)} verticalM=${metric(pose?.verticalAccuracy)} " +
            "yawDeg=${metric(pose?.orientationYawAccuracy)}"

    private fun horizontalRange(camera: Pose, target: Pose): Float =
        hypot(camera.tx() - target.tx(), camera.tz() - target.tz())

    private fun metric(value: Number?): String = value?.toDouble()?.takeIf(Double::isFinite)
        ?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "na"

    private companion object {
        const val SampleIntervalMs = 2_000L
        const val WaitIntervalMs = 4_000L
    }
}
