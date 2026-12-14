package com.tempusrevolve.app

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun rememberViewpointLocation(enabled: Boolean): State<Location?> {
    val context = LocalContext.current
    val fix = remember { mutableStateOf<Location?>(null) }
    val current = fix.value
    LaunchedEffect(current) {
        if (current != null) {
            val ageMillis = (SystemClock.elapsedRealtimeNanos() - current.elapsedRealtimeNanos) / 1_000_000L
            delay((15_000L - ageMillis).coerceAtLeast(0L))
            if (fix.value === current) fix.value = null
        }
    }
    DisposableEffect(context, enabled) {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = LocationListenerCompat { candidate ->
            val recent = fix.value?.takeIf { it.isRecentForViewpoint() }
            if (candidate.isRecentForViewpoint() &&
                (recent == null || (candidate.elapsedRealtimeNanos >= recent.elapsedRealtimeNanos &&
                    (candidate.accuracy <= recent.accuracy * 1.5f ||
                        candidate.elapsedRealtimeNanos - recent.elapsedRealtimeNanos > 5_000_000_000L)))
            ) fix.value = candidate
        }
        if (enabled && manager != null && ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (provider !in manager.getProviders(true)) continue
                try {
                    manager.getLastKnownLocation(provider)?.let(listener::onLocationChanged)
                    manager.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper())
                } catch (_: SecurityException) {
                    // The permission can be revoked while the screen is active.
                } catch (_: IllegalArgumentException) {
                    // The provider can be disabled while subscribing.
                }
            }
        }
        onDispose {
            if (enabled) manager?.removeUpdates(listener)
            fix.value = null
        }
    }
    return fix
}

internal fun Location.isRecentForViewpoint(now: Long = SystemClock.elapsedRealtimeNanos()): Boolean =
    hasAccuracy() && accuracy in 0f..100f && now - elapsedRealtimeNanos in 0L..15_000_000_000L

@Composable
internal fun rememberMagneticHeading(enabled: Boolean): State<Double?> {
    val context = LocalContext.current
    val view = LocalView.current
    val heading = remember { mutableStateOf<Double?>(null) }
    DisposableEffect(context, view, enabled) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val matrix = FloatArray(9)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val accuracy = event.values.getOrNull(4)
                if (event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                    (accuracy != null && accuracy >= 0f && accuracy > Math.PI / 4)
                ) {
                    heading.value = null
                    return
                }
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                val screenTop = when (view.display?.rotation) {
                    Surface.ROTATION_90 -> 1
                    Surface.ROTATION_180 -> 2
                    Surface.ROTATION_270 -> 3
                    else -> 0
                }
                heading.value = magneticHeadingDegrees(matrix, screenTop).takeIf(Double::isFinite)
                    ?.let { (it / 5).roundToInt() * 5.0 }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) heading.value = null
            }
        }
        if (enabled && manager != null && sensor != null) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            if (enabled) manager?.unregisterListener(listener)
            heading.value = null
        }
    }
    return heading
}
