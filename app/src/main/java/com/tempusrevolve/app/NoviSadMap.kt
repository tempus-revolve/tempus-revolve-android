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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState

@Composable
internal fun NoviSadMap(onOpenLocation: (HistoricLocation) -> Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Text(
            stringResource(R.string.map_title),
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif)
        )
        HorizontalDivider()
        if (BuildConfig.HAS_MAPS_API_KEY) {
            val cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(LatLng(45.255, 19.845), 15f)
            }
            GoogleMap(
                modifier = Modifier.fillMaxWidth().weight(1f),
                cameraPositionState = cameraState
            ) {
                NoviSadLocations.forEach { location ->
                    key(location.id) {
                        Marker(
                            state = rememberUpdatedMarkerState(
                                LatLng(location.mapPoint.latitude, location.mapPoint.longitude)
                            ),
                            title = stringResource(location.name),
                            onClick = {
                                onOpenLocation(location)
                                true
                            }
                        )
                    }
                }
            }
            HorizontalDivider()
        } else {
            Text(
                stringResource(R.string.map_unavailable),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 144.dp)) {
            items(NoviSadLocations, key = { it.id }) { location ->
                Surface(
                    onClick = { onOpenLocation(location) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(location.name),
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
