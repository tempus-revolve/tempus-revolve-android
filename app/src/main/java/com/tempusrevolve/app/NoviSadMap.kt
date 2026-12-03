package com.tempusrevolve.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState

@Composable
internal fun NoviSadMap(locations: List<HistoricLocation>, onOpenLocation: (HistoricLocation) -> Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Text(
            stringResource(R.string.map_title),
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif)
        )
        HorizontalDivider()
        if (BuildConfig.HAS_MAPS_API_KEY) {
            val bounds = remember(locations) {
                LatLngBounds.builder().apply {
                    locations.forEach { include(LatLng(it.mapPoint.latitude, it.mapPoint.longitude)) }
                }.build()
            }
            val cameraState = rememberCameraPositionState()
            val paddingPx = with(LocalDensity.current) { 36.dp.roundToPx() }
            var cameraPositioned by rememberSaveable { mutableStateOf(false) }
            GoogleMap(
                modifier = Modifier.fillMaxWidth().weight(1f),
                cameraPositionState = cameraState,
                uiSettings = MapUiSettings(mapToolbarEnabled = false),
                onMapLoaded = {
                    if (!cameraPositioned) {
                        cameraState.move(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx))
                        cameraPositioned = true
                    }
                }
            ) {
                locations.forEach { location ->
                    key(location.id) {
                        Marker(
                            state = rememberUpdatedMarkerState(
                                LatLng(location.mapPoint.latitude, location.mapPoint.longitude)
                            ),
                            title = location.name,
                            onClick = {
                                onOpenLocation(location)
                                true
                            }
                        )
                    }
                }
            }
            val attribution = locations.firstNotNullOfOrNull { it.mapPoint.attribution }
            if (attribution != null) {
                val uriHandler = LocalUriHandler.current
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                }) { Text(attribution, style = MaterialTheme.typography.labelSmall) }
            }
            HorizontalDivider()
        } else {
            Text(
                stringResource(R.string.map_unavailable),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        val listSize = if (BuildConfig.HAS_MAPS_API_KEY) Modifier.heightIn(max = 168.dp) else Modifier.weight(1f)
        LazyColumn(Modifier.fillMaxWidth().then(listSize)) {
            items(locations, key = { it.id }) { location ->
                Surface(
                    onClick = { onOpenLocation(location) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        location.name,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
