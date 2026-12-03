package com.tempusrevolve.app

import androidx.annotation.StringRes

internal data class BundledReconstruction(
    val fileName: String,
    val widthMetres: Float,
    val heightMetres: Float,
    val lengthMetres: Float,
    @StringRes val notes: Int,
    val previewAzimuth: Float = 24f
) {
    val assetPath: String get() = "models/$fileName"
    val longestDimension: Float get() = maxOf(widthMetres, heightMetres, lengthMetres)
}

internal const val THEATRE_MODEL_FILE = "dunderski_theatre.glb"

internal val BundledReconstructions = mapOf(
    "dunderski-theatre" to BundledReconstruction(
        THEATRE_MODEL_FILE, 21.30f, 16.34f, 45.00f, R.string.model_notes
    ),
    "armenian-church" to BundledReconstruction(
        "armenian-church-r1.glb", 9.50f, 24.71f, 28.68f, R.string.church_model_notes
    ),
    "old-railway-station" to BundledReconstruction(
        "old-railway-station-r1.glb", 71.20f, 11.35f, 19.19f, R.string.station_model_notes, previewAzimuth = 18f
    ),
    "old-matica-srpska" to BundledReconstruction(
        "old-matica-srpska-r1.glb", 31.68f, 13.82f, 13.82f, R.string.matica_model_notes, previewAzimuth = 18f
    ),
    "prince-tomislav-bridge" to BundledReconstruction(
        "prince-tomislav-bridge-r1.glb", 132.78f, 27.97f, 13.57f, R.string.bridge_model_notes, previewAzimuth = 12f
    )
)
