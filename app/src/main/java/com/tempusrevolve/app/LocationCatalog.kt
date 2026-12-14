package com.tempusrevolve.app

import android.content.res.AssetManager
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
    val date: String?,
    val credit: String?,
    val license: String?,
    val bundled: BundledImage?
)

internal data class BundledImage(val fileName: String)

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
)

internal const val LIBERTY_TEST_ID = "statue-of-liberty-test"

internal fun loadLibertyTestLocation(assets: AssetManager, site: HistoricalSite): HistoricLocation? {
    val model = BundledReconstruction("statue-of-liberty-test.glb", 0.63f, 2f, 0.64f, R.string.liberty_test_model_notes)
    if (model.fileName !in assets.list("models").orEmpty()) return null
    val source = "https://mint.gg/free-3d-models/statue-of-liberty"
    return HistoricLocation(
        id = LIBERTY_TEST_ID,
        name = "Статуя Свободы · AR-тест",
        localTitle = "Statue of Liberty",
        period = "Полевая проверка Geospatial",
        mapLabel = "Локальная тестовая площадка",
        mapPoint = MapPoint(site.latitude, site.longitude, source, null),
        mapNote = null,
        summary = "Тестовая копия высотой 2 м. Открой Revolve со второй метки и направь камеру к первой.",
        fact = "Проверь, остаётся ли основание на месте при движении и повторном запуске.",
        images = emptyList(),
        sources = listOf(source),
        reconstruction = model
    )
}

internal fun loadNoviSadLocations(assets: AssetManager): List<HistoricLocation> {
    val catalog = assets.open("catalog/cards.ru.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val modelFiles = assets.list("models").orEmpty().toSet()
    val photoFiles = assets.list("archive").orEmpty().toSet()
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
                val fileName = image.optString("asset")
                val bundled = when (image.getString("usage")) {
                    "reuse_verified", "public_domain_as_labeled" -> fileName.takeIf { it in photoFiles }?.let(::BundledImage)
                    else -> null
                }
                ArchiveImage(
                    label = image.getString("label"),
                    source = url,
                    date = image.optString("date").ifBlank { null },
                    credit = image.optString("credit").ifBlank { null },
                    license = image.optString("license").ifBlank { null },
                    bundled = bundled
                )
            },
            sources = place.getJSONArray("sources").entries { getString(it) },
            reconstruction = BundledReconstructions[id]?.takeIf { it.fileName in modelFiles }
        )
    }
}

private inline fun <T> JSONArray.entries(read: JSONArray.(Int) -> T): List<T> =
    List(length()) { index -> read(index) }
