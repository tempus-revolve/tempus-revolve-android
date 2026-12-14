package com.tempusrevolve.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    val mapLocations = remember(locations) { locations.filter { it.id != LIBERTY_TEST_ID } }
    var showMap by rememberSaveable { mutableStateOf(mapLocations.size == locations.size) }
    var selectedId by rememberSaveable { mutableStateOf(locations.firstOrNull()?.id) }
    val selected = locations.firstOrNull { it.id == selectedId }
    val mapState = rememberSaveableStateHolder()
    val listState = rememberLazyListState()
    val openLocation: (HistoricLocation) -> Unit = { location ->
        selectedId = location.id
        onOpenLocation(location)
    }
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(45.25, 19.847), 13.5f)
    }
    var cameraPositioned by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.archive_orbit), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Text(stringResource(R.string.map_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.map_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (showMap && hasMap && mapLocations.isNotEmpty()) {
                val bounds = remember(mapLocations) {
                    LatLngBounds.builder().apply {
                        mapLocations.forEach { include(LatLng(it.mapPoint.latitude, it.mapPoint.longitude)) }
                    }.build()
                }
                val paddingPx = with(LocalDensity.current) { 36.dp.roundToPx() }
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraState,
                    uiSettings = MapUiSettings(mapToolbarEnabled = false),
                    onMapLoaded = {
                        if (!cameraPositioned) {
                            cameraState.move(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx))
                            cameraPositioned = true
                        }
                    }
                ) {
                    mapLocations.forEach { location ->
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
            } else if (showMap && mapLocations.isNotEmpty()) {
                mapState.SaveableStateProvider("offline") {
                    OfflineNoviSadMap(
                        locations = mapLocations,
                        selectedId = selectedId,
                        onSelect = openLocation,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                val enlargedText = LocalDensity.current.fontScale >= 1.6f
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(top = if (enlargedText) 84.dp else 68.dp)
                ) {
                    items(locations, key = { it.id }) { location ->
                        Surface(
                            selected = location.id == selectedId,
                            onClick = { openLocation(location) },
                            modifier = Modifier.fillMaxWidth(),
                            color = if (location.id == selectedId) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MapThumbnail(location)
                                Column(Modifier.weight(1f)) {
                                    Text(location.period, style = MaterialTheme.typography.labelSmall)
                                    Text(location.name, style = MaterialTheme.typography.titleMedium)
                                }
                                Icon(painterResource(R.drawable.archive_next), null, Modifier.size(18.dp))
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
            MapModeControl(showMap, { showMap = it }, Modifier.align(Alignment.TopStart).padding(12.dp))
        }
        if (showMap) {
            val attribution = if (hasMap) locations.firstNotNullOfOrNull { it.mapPoint.attribution }
                else stringResource(R.string.offline_map_attribution)
            if (attribution != null) {
                val uriHandler = LocalUriHandler.current
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                }) { Text(attribution, style = MaterialTheme.typography.labelSmall) }
            }
            if (selected != null) {
                HorizontalDivider()
                MapSelection(selected) { openLocation(selected) }
            }
        }
    }
}

@Composable
private fun MapModeControl(showMap: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp
    ) {
        Row(Modifier.selectableGroup().padding(2.dp)) {
            for (mapMode in listOf(true, false)) {
                val selected = showMap == mapMode
                Surface(
                    color = if (selected) colors.primaryContainer else colors.surface,
                    contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    shape = MaterialTheme.shapes.small
                ) {
                    Box(
                        Modifier.selectable(selected, role = Role.Tab, onClick = { onChange(mapMode) })
                            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ArchiveActionLabel(
                            stringResource(if (mapMode) R.string.map_mode else R.string.list_mode),
                            if (mapMode) R.drawable.archive_map else R.drawable.archive_list
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapSelection(location: HistoricLocation, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MapThumbnail(location)
        Column(Modifier.weight(1f)) {
            Text(location.period, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(location.name, style = MaterialTheme.typography.headlineSmall)
        }
        Surface(
            onClick = onClick,
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primary
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.archive_next), stringResource(R.string.map_open_place_name, location.name))
            }
        }
    }
}

@Composable
private fun MapThumbnail(location: HistoricLocation) {
    val photo = location.images.firstNotNullOfOrNull { it.bundled }
    if (photo != null) {
        Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.small)) {
            ArchivePhoto(photo, null, Modifier.fillMaxSize(), ContentScale.Crop, thumbnail = true)
        }
    }
}
