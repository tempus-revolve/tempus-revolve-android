package com.tempusrevolve.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

internal data class MapPoint(val latitude: Double, val longitude: Double)

internal data class ArchivePhoto(
    @DrawableRes val image: Int,
    @StringRes val description: Int,
    @StringRes val credit: Int,
    val source: String
)

internal data class HistoricLocation(
    val id: String,
    @StringRes val name: Int,
    val mapPoint: MapPoint,
    @StringRes val placeAndPeriod: Int,
    @StringRes val history: Int,
    val photos: List<ArchivePhoto>,
    val sources: List<Pair<Int, String>>,
    @StringRes val modelNotes: Int? = null,
    val hasAr: Boolean = false
)

internal val NoviSadLocations = listOf(
    HistoricLocation(
        id = "dunderski-theatre",
        name = R.string.theatre_name,
        // Approximate map pin at the present-day Hotel Vojvodina. AR has its own local anchor.
        mapPoint = MapPoint(45.254606, 19.845114),
        placeAndPeriod = R.string.theatre_place,
        history = R.string.theatre_history,
        photos = listOf(
            ArchivePhoto(
                R.drawable.theatre_archive_courtyard,
                R.string.photo_courtyard_description,
                R.string.photo_courtyard_credit,
                "https://archive.neusatz.cc/i/02c24dec280f/"
            ),
            ArchivePhoto(
                R.drawable.theatre_archive_entrance,
                R.string.photo_entrance_description,
                R.string.photo_entrance_credit,
                "https://archive.neusatz.cc/i/ce81d81d49ac/"
            )
        ),
        sources = listOf(
            R.string.source_encyclopedia to "https://snp.org.rs/enciklopedija/?p=17788",
            R.string.source_facade to "https://archive.neusatz.cc/i/ac195f71abc9/",
            R.string.source_research to "https://erasedmemory.home.blog/projekat-izbrisano-pamcenje/objekti/pozoriste-dunderskih/"
        ),
        modelNotes = R.string.model_notes,
        hasAr = true
    )
)
