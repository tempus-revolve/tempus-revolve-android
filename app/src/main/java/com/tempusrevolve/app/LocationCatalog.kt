package com.tempusrevolve.app

import android.content.res.AssetManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONObject

internal data class MapPoint(
    val latitude: Double,
    val longitude: Double,
    val source: String,
    val attribution: String?
)

internal data class ArchiveImage(
    val label: String,
    val source: String,
    val bundled: BundledImage?
)

internal data class BundledImage(@DrawableRes val image: Int, @StringRes val credit: Int)

internal data class HistoricLocation(
    val id: String,
    val name: String,
    val localTitle: String,
    val period: String,
    val mapLabel: String,
    val mapPoint: MapPoint,
    val mapNote: String?,
    val summary: String,
    val fact: String,
    val images: List<ArchiveImage>,
    val sources: List<String>,
    val reconstruction: BundledReconstruction?
) {
    val hasAr: Boolean get() = reconstruction?.fileName == THEATRE_MODEL_FILE
}

internal fun loadNoviSadLocations(assets: AssetManager): List<HistoricLocation> {
    val catalog = assets.open("catalog/cards.ru.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val modelFiles = assets.list("models").orEmpty().toSet()
    return JSONObject(catalog).getJSONArray("places").entries { index ->
        val place = getJSONObject(index)
        val id = place.getString("id")
        val point = place.getJSONObject("mapPoint")
        HistoricLocation(
            id = id,
            name = place.getString("title"),
            localTitle = place.getString("localTitle"),
            period = place.getString("period"),
            mapLabel = place.getString("mapLabel"),
            mapPoint = MapPoint(
                latitude = point.getDouble("lat"),
                longitude = point.getDouble("lon"),
                source = point.getString("source"),
                attribution = point.optString("attribution").ifBlank { null }
            ),
            mapNote = place.optString("mapNote").ifBlank { null },
            summary = place.getString("summary"),
            fact = place.getString("fact"),
            images = place.getJSONArray("images").entries { imageIndex ->
                val image = getJSONObject(imageIndex)
                val url = image.getString("url")
                val bundled = BundledImages[url]?.takeIf { image.getString("usage") == "public_domain_as_labeled" }
                ArchiveImage(image.getString("label"), url, bundled)
            },
            sources = place.getJSONArray("sources").entries { getString(it) },
            reconstruction = BundledReconstructions[id]?.takeIf { it.fileName in modelFiles }
        )
    }
}

private inline fun <T> JSONArray.entries(read: JSONArray.(Int) -> T): List<T> =
    List(length()) { index -> read(index) }

private val BundledImages = mapOf(
    "https://archive.neusatz.cc/i/02c24dec280f/" to
        BundledImage(R.drawable.theatre_archive_courtyard, R.string.photo_courtyard_credit),
    "https://archive.neusatz.cc/i/ce81d81d49ac/" to
        BundledImage(R.drawable.theatre_archive_entrance, R.string.photo_entrance_credit),
    "https://archive.neusatz.cc/i/444d1ac23df3/" to
        BundledImage(R.drawable.armenian_church_archive, R.string.photo_church_credit),
    "https://archive.neusatz.cc/i/f438702b49fc/" to
        BundledImage(R.drawable.railway_archive_platform, R.string.photo_railway_platform_credit),
    "https://archive.neusatz.cc/i/48d09400c47b/" to
        BundledImage(R.drawable.railway_archive_forecourt, R.string.photo_railway_forecourt_credit)
)
