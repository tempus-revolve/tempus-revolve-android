package com.tempusrevolve.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState

@Composable
internal fun NoviSadMap(locations: List<HistoricLocation>, onOpenLocation: (HistoricLocation) -> Unit) {
    val hasMap = BuildConfig.HAS_MAPS_API_KEY
    var showMap by rememberSaveable { mutableStateOf(true) }
    var selectedId by rememberSaveable { mutableStateOf(locations.firstOrNull()?.id) }
    val selected = locations.firstOrNull { it.id == selectedId }
    val openLocation: (HistoricLocation) -> Unit = { location ->
        selectedId = location.id
        onOpenLocation(location)
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(45.25, 19.847), 13.5f)
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.map_title), style = MaterialTheme.typography.displaySmall)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            SegmentedButton(
                selected = showMap, onClick = { showMap = true },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text(stringResource(R.string.map_mode)) }
            SegmentedButton(
                selected = !showMap, onClick = { showMap = false },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text(stringResource(R.string.list_mode)) }
        }
        HorizontalDivider()
        if (showMap && locations.isNotEmpty()) {
            if (hasMap) {
                val bounds = remember(locations) {
                    LatLngBounds.builder().apply {
                        locations.forEach { include(LatLng(it.mapPoint.latitude, it.mapPoint.longitude)) }
                    }.build()
                }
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
                                icon = BitmapDescriptorFactory.defaultMarker(
                                    if (location.id == selectedId) BitmapDescriptorFactory.HUE_ORANGE else BitmapDescriptorFactory.HUE_RED
                                ),
                                onClick = {
                                    openLocation(location)
                                    true
                                }
                            )
                        }
                    }
                }
            } else {
                OfflineNoviSadMap(
                    locations = locations,
                    selectedId = selectedId,
                    onSelect = openLocation,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
            val attribution = if (hasMap) locations.firstNotNullOfOrNull { it.mapPoint.attribution }
                else stringResource(R.string.offline_map_attribution)
            if (attribution != null) {
                val uriHandler = LocalUriHandler.current
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                }) { Text(attribution, style = MaterialTheme.typography.labelSmall) }
            }
            HorizontalDivider()
            selected?.let { location ->
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(location.period, style = MaterialTheme.typography.labelLarge)
                        Text(location.name, style = MaterialTheme.typography.titleLarge)
                        ArchiveAction(
                            stringResource(R.string.open_location), { onOpenLocation(location) },
                            Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(locations, key = { it.id }) { location ->
                    Surface(
                        selected = location.id == selectedId,
                        onClick = { openLocation(location) },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (location.id == selectedId) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surface
                    ) {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            Text(location.period, style = MaterialTheme.typography.labelSmall)
                            Text(location.name, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
