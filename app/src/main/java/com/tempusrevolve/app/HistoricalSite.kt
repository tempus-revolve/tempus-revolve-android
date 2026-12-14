package com.tempusrevolve.app

import android.content.res.AssetManager
import org.json.JSONException
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.cos
import kotlin.math.sin

internal data class HistoricalSite(
    val latitude: Double,
    val longitude: Double,
    val altitudeMetres: Double,
    val positiveZBearingDegrees: Double,
    val viewLatitude: Double,
    val viewLongitude: Double,
    val viewRadiusMetres: Double,
    val maxHorizontalAccuracyMetres: Double,
    val maxVerticalAccuracyMetres: Double,
    val maxYawAccuracyDegrees: Double,
    val terrainRelative: Boolean = false
) {
    val viewpointMapUrl: String
        get() = "https://www.openstreetmap.org/?mlat=$viewLatitude&mlon=$viewLongitude#map=19/$viewLatitude/$viewLongitude"

    fun acceptsAccuracy(horizontal: Double, vertical: Double, yaw: Double): Boolean =
        horizontal in 0.0..maxHorizontalAccuracyMetres &&
            vertical in 0.0..maxVerticalAccuracyMetres &&
            yaw in 0.0..maxYawAccuracyDegrees

    fun canStartFrom(latitude: Double, longitude: Double, horizontalAccuracy: Double): Boolean =
        geographicOffset(latitude, longitude, viewLatitude, viewLongitude).distanceMetres +
            horizontalAccuracy <= viewRadiusMetres

    // At identity, glTF +Z points south in the East-Up-South coordinate frame.
    fun orientation(): FloatArray {
        val halfAngle = Math.toRadians(180 - positiveZBearingDegrees) / 2
        return floatArrayOf(0f, sin(halfAngle).toFloat(), 0f, cos(halfAngle).toFloat())
    }
}

internal fun loadHistoricalSites(
    assets: AssetManager,
    fileName: String = "historical-sites.json"
): Map<String, HistoricalSite> {
    val root = try {
        assets.open(fileName).bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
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
            val fieldTestCandidate = BuildConfig.GEOSPATIAL_FIELD_TEST && entry.optBoolean("fieldTest")
            if (!entry.optBoolean("surveyed") && !fieldTestCandidate) continue
            val site = entry.toHistoricalSite()
            if (site != null) put(id, site)
        }
    }
}

private fun JSONObject.toHistoricalSite(): HistoricalSite? {
    val anchor = optJSONObject("anchor") ?: return null
    val viewpoint = optJSONObject("viewpoint") ?: return null
    val accuracy = optJSONObject("accuracy") ?: return null
    val terrainRelative = anchor.has("altitudeAboveTerrainMetres")
    if (terrainRelative == anchor.has("altitudeWgs84Metres")) return null
    val altitudeField = if (terrainRelative) "altitudeAboveTerrainMetres" else "altitudeWgs84Metres"
    return HistoricalSite(
        latitude = anchor.optDouble("latitude"),
        longitude = anchor.optDouble("longitude"),
        altitudeMetres = anchor.optDouble(altitudeField),
        positiveZBearingDegrees = anchor.optDouble("positiveZBearingDegrees"),
        viewLatitude = viewpoint.optDouble("latitude"),
        viewLongitude = viewpoint.optDouble("longitude"),
        viewRadiusMetres = viewpoint.optDouble("radiusMetres"),
        maxHorizontalAccuracyMetres = accuracy.optDouble("horizontalMetres"),
        maxVerticalAccuracyMetres = accuracy.optDouble("verticalMetres"),
        maxYawAccuracyDegrees = accuracy.optDouble("yawDegrees"),
        terrainRelative = terrainRelative
    ).takeIf {
        it.latitude > -89.9 && it.latitude < 89.9 &&
            it.longitude in -180.0..180.0 &&
            it.altitudeMetres.isFinite() &&
            it.positiveZBearingDegrees >= 0.0 && it.positiveZBearingDegrees < 360.0 &&
            it.viewLatitude in -90.0..90.0 && it.viewLongitude in -180.0..180.0 &&
            it.viewRadiusMetres.isFinite() && it.viewRadiusMetres > 0 &&
            it.maxHorizontalAccuracyMetres in Double.MIN_VALUE..it.viewRadiusMetres &&
            it.maxVerticalAccuracyMetres.isFinite() && it.maxVerticalAccuracyMetres > 0 &&
            it.maxYawAccuracyDegrees > 0 && it.maxYawAccuracyDegrees <= 180.0
    }
}
