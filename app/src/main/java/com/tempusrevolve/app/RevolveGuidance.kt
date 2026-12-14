package com.tempusrevolve.app

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal data class GeographicOffset(val distanceMetres: Double, val bearingDegrees: Double) {
    fun relativeBearing(headingDegrees: Double, horizontalAccuracy: Double): Double? {
        if (distanceMetres <= maxOf(2.0, horizontalAccuracy * 2)) return null
        return (bearingDegrees - headingDegrees + 540) % 360 - 180
    }
}

internal fun geographicOffset(
    fromLat: Double, fromLon: Double, toLat: Double, toLon: Double
): GeographicOffset {
    val from = Math.toRadians(fromLat)
    val to = Math.toRadians(toLat)
    val east = Math.toRadians(toLon - fromLon)
    val arc = (sin((to - from) / 2) * sin((to - from) / 2) +
        cos(from) * cos(to) * sin(east / 2) * sin(east / 2)).coerceIn(0.0, 1.0)
    val bearing = atan2(sin(east) * cos(to), cos(from) * sin(to) - sin(from) * cos(to) * cos(east))
    return GeographicOffset(
        12_742_000 * atan2(sqrt(arc), sqrt(1 - arc)),
        (Math.toDegrees(bearing) + 360) % 360
    )
}

internal fun cameraHeadingDegrees(quaternion: FloatArray): Double? {
    // Rotate camera forward (-Z) into ARCore's East-Up-South frame.
    val (x, y, z, w) = quaternion
    val east = -2.0 * (x * z + w * y)
    val north = 1.0 - 2.0 * (x * x + y * y)
    if (east * east + north * north < 0.09) return null
    return (Math.toDegrees(atan2(east, north)) + 360) % 360
}

internal fun magneticHeadingDegrees(matrix: FloatArray, screenTop: Int): Double {
    // The rear camera points along -Z. When aimed down or up, use the top of the display.
    val east = -matrix[2].toDouble()
    val north = -matrix[5].toDouble()
    if (east * east + north * north >= 0.25) return Math.toDegrees(atan2(east, north))
    val column = if (screenTop % 2 == 0) 1 else 0
    val sign = if (screenTop < 2) 1 else -1
    val heading = atan2(sign * matrix[column].toDouble(), sign * matrix[column + 3].toDouble())
    return (Math.toDegrees(heading) + 360) % 360
}

internal fun GeographicOffset.outsideViewpoint(radiusMetres: Double, accuracyMetres: Double): Boolean =
    accuracyMetres in 0.0..100.0 && distanceMetres - accuracyMetres > radiusMetres

internal enum class CameraTurn(val arrowDegrees: Int) {
    Left(-90), Right(90), Up(0), Down(180), Around(180);

    companion object {
        fun towardBearing(relativeBearing: Double, yawAccuracy: Double): CameraTurn? = when {
            abs(relativeBearing) >= 150 -> Around
            relativeBearing > 25 + yawAccuracy -> Right
            relativeBearing < -25 - yawAccuracy -> Left
            else -> null
        }

        fun towardProjection(x: Float, depth: Float, clipX: Float, clipY: Float): CameraTurn? {
            if (depth <= 0f) {
                if (abs(x) <= -depth * 0.5f || abs(x) < 0.01f) return Around
                return if (x > 0) Right else Left
            }
            if (maxOf(abs(clipX), abs(clipY)) <= depth) return null
            return if (abs(clipX) > abs(clipY)) {
                if (clipX > 0) Right else Left
            } else {
                if (clipY > 0) Up else Down
            }
        }
    }
}

internal sealed interface RevolveGuidance {
    val arrowDegrees: Int?

    data class Walk(override val arrowDegrees: Int?, val distanceMetres: Int, val towardViewpoint: Boolean) :
        RevolveGuidance {
        companion object {
            fun toward(offset: GeographicOffset, relativeBearing: Double?, towardViewpoint: Boolean): Walk =
                Walk(relativeBearing?.let { (it / 15).roundToInt() * 15 }, offset.distanceMetres.roundToInt(), towardViewpoint)
        }
    }

    data class Aim(val turn: CameraTurn) : RevolveGuidance {
        override val arrowDegrees: Int get() = turn.arrowDegrees
    }
}
