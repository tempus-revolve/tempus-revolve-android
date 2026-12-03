package com.tempusrevolve.app

import android.content.res.AssetManager
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class HistoricalSite(
    val latitude: Double,
    val longitude: Double,
    val altitudeWgs84Metres: Double,
    val positiveZBearingDegrees: Double,
    val viewLatitude: Double,
    val viewLongitude: Double,
    val viewRadiusMetres: Double,
    val maxHorizontalAccuracyMetres: Double,
    val maxVerticalAccuracyMetres: Double,
    val maxYawAccuracyDegrees: Double
) {
    fun acceptsAccuracy(horizontal: Double, vertical: Double, yaw: Double): Boolean =
        horizontal in 0.0..maxHorizontalAccuracyMetres &&
            vertical in 0.0..maxVerticalAccuracyMetres &&
            yaw in 0.0..maxYawAccuracyDegrees

    fun canStartFrom(latitude: Double, longitude: Double, horizontalAccuracy: Double): Boolean {
        val north = Math.toRadians(latitude - viewLatitude)
        val east = Math.toRadians(longitude - viewLongitude)
        val haversine = sin(north / 2) * sin(north / 2) +
            cos(Math.toRadians(viewLatitude)) * cos(Math.toRadians(latitude)) *
            sin(east / 2) * sin(east / 2)
        val arc = haversine.coerceIn(0.0, 1.0)
        val distance = 12_742_000 * atan2(sqrt(arc), sqrt(1 - arc))
        return distance + horizontalAccuracy <= viewRadiusMetres
    }

    // At identity, glTF +Z points south in the East-Up-South coordinate frame.
    fun orientation(): FloatArray {
        val halfAngle = Math.toRadians(180 - positiveZBearingDegrees) / 2
        return floatArrayOf(0f, sin(halfAngle).toFloat(), 0f, cos(halfAngle).toFloat())
    }
}

internal fun loadHistoricalSites(assets: AssetManager): Map<String, HistoricalSite> {
    val root = try {
        assets.open("historical-sites.json").bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
    } catch (_: FileNotFoundException) {
        return emptyMap()
    } catch (_: IOException) {
        return emptyMap()
    } catch (_: JSONException) {
        return emptyMap()
    }
    return buildMap {
        for (id in root.keys()) {
            val entry = root.optJSONObject(id) ?: continue
            if (!entry.optBoolean("surveyed")) continue
            val site = entry.toHistoricalSite()
            if (site != null) put(id, site)
        }
    }
}

private fun JSONObject.toHistoricalSite(): HistoricalSite? {
    val anchor = optJSONObject("anchor") ?: return null
    val viewpoint = optJSONObject("viewpoint") ?: return null
    val accuracy = optJSONObject("accuracy") ?: return null
    return HistoricalSite(
        latitude = anchor.optDouble("latitude"),
        longitude = anchor.optDouble("longitude"),
        altitudeWgs84Metres = anchor.optDouble("altitudeWgs84Metres"),
        positiveZBearingDegrees = anchor.optDouble("positiveZBearingDegrees"),
        viewLatitude = viewpoint.optDouble("latitude"),
        viewLongitude = viewpoint.optDouble("longitude"),
        viewRadiusMetres = viewpoint.optDouble("radiusMetres"),
        maxHorizontalAccuracyMetres = accuracy.optDouble("horizontalMetres"),
        maxVerticalAccuracyMetres = accuracy.optDouble("verticalMetres"),
        maxYawAccuracyDegrees = accuracy.optDouble("yawDegrees")
    ).takeIf {
        it.latitude > -89.9 && it.latitude < 89.9 &&
            it.longitude in -180.0..180.0 &&
            it.altitudeWgs84Metres.isFinite() &&
            it.positiveZBearingDegrees >= 0.0 && it.positiveZBearingDegrees < 360.0 &&
            it.viewLatitude in -90.0..90.0 && it.viewLongitude in -180.0..180.0 &&
            it.viewRadiusMetres.isFinite() && it.viewRadiusMetres > 0 &&
            it.maxHorizontalAccuracyMetres in Double.MIN_VALUE..it.viewRadiusMetres &&
            it.maxVerticalAccuracyMetres.isFinite() && it.maxVerticalAccuracyMetres > 0 &&
            it.maxYawAccuracyDegrees > 0 && it.maxYawAccuracyDegrees <= 180.0
    }
}
