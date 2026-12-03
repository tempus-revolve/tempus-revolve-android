package com.tempusrevolve.app

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Earth
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotTrackingException
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay

@Composable
internal fun HistoricalArScene(
    location: HistoricLocation,
    site: HistoricalSite,
    onError: (Exception) -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    onOpenViewer: () -> Unit,
    diagnostics: ArDiagnostics,
    onReport: () -> Unit
) {
    val reconstruction = checkNotNull(location.reconstruction)
    val engine = rememberEngine()
    val loader = rememberModelLoader(engine)
    val loaded = remember(loader, reconstruction) { runCatching { loader.createModelInstance(reconstruction.assetPath) } }
    val model = loaded.getOrNull()
    if (model == null) {
        LaunchedEffect(loaded) { loaded.exceptionOrNull()?.let { onError(IllegalStateException(it)) } }
        return
    }

    var status by remember { mutableStateOf(HistoricalArStatus.Searching) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var showModel by remember { mutableStateOf(true) }
    var trackingSince by remember { mutableLongStateOf(0L) }
    var sessionActive by remember { mutableStateOf(false) }
    var waitExpired by remember { mutableStateOf(false) }
    val waiting = status == HistoricalArStatus.Searching || status == HistoricalArStatus.Lost
    LaunchedEffect(sessionActive, waiting) {
        waitExpired = false
        if (sessionActive && waiting) {
            delay(30_000)
            waitExpired = true
        }
    }
    LaunchedEffect(status) { diagnostics.record("historical_ar status=${status.name}") }

    BoxWithConstraints(Modifier.fillMaxSize().background(ArchiveCamera)) {
        val panelHeight = maxHeight * 0.6f
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            surfaceType = SurfaceType.TextureSurface,
            engine = engine,
            modelLoader = loader,
            planeFindingMode = Config.PlaneFindingMode.DISABLED,
            planeRenderer = false,
            depthMode = Config.DepthMode.AUTOMATIC,
            sceneUnderstanding = SceneUnderstanding(occlusion = true),
            sessionConfiguration = { session, config ->
                if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) {
                    config.geospatialMode = Config.GeospatialMode.ENABLED
                }
            },
            permissionHandler = null,
            onSessionFailed = onError,
            onSessionResumed = { session ->
                diagnostics.record("historical_session_resumed")
                sessionActive = true
                status = if (session.config.geospatialMode == Config.GeospatialMode.ENABLED) {
                    if (anchor == null) HistoricalArStatus.Searching else HistoricalArStatus.Lost
                } else {
                    HistoricalArStatus.Unsupported
                }
            },
            onSessionPaused = {
                diagnostics.record("historical_session_paused")
                sessionActive = false
                trackingSince = 0L
                if (anchor != null) status = HistoricalArStatus.Lost
            },
            onSessionUpdated = frame@{ session, frame ->
                if (frame.timestamp == 0L) return@frame
                if (status == HistoricalArStatus.Unsupported || status == HistoricalArStatus.ServiceError) return@frame
                val earth = session.earth ?: return@frame
                if (earth.earthState != Earth.EarthState.ENABLED) {
                    diagnostics.record("historical_earth error=${earth.earthState.name}")
                    status = HistoricalArStatus.ServiceError
                    return@frame
                }
                if (anchor?.trackingState == TrackingState.STOPPED) {
                    anchor = null
                    trackingSince = 0L
                }
                val pose = if (earth.trackingState == TrackingState.TRACKING &&
                    frame.camera.trackingState == TrackingState.TRACKING
                ) earth.cameraGeospatialPose else null
                if (pose == null || !site.acceptsAccuracy(
                        pose.horizontalAccuracy, pose.verticalAccuracy, pose.orientationYawAccuracy
                    )
                ) {
                    trackingSince = 0L
                    status = if (anchor == null) HistoricalArStatus.Searching else HistoricalArStatus.Lost
                    return@frame
                }
                if (anchor == null && !site.canStartFrom(pose.latitude, pose.longitude, pose.horizontalAccuracy)) {
                    trackingSince = 0L
                    status = HistoricalArStatus.OutsideViewpoint
                    return@frame
                }
                val now = SystemClock.elapsedRealtime()
                if (trackingSince == 0L) trackingSince = now
                if (now - trackingSince < 1_000L ||
                    (anchor != null && anchor?.trackingState != TrackingState.TRACKING)
                ) {
                    status = if (anchor == null) HistoricalArStatus.Searching else HistoricalArStatus.Lost
                    return@frame
                }
                try {
                    if (anchor == null) {
                        val orientation = site.orientation()
                        anchor = earth.createAnchor(
                            site.latitude, site.longitude, site.altitudeWgs84Metres,
                            orientation[0], orientation[1], orientation[2], orientation[3]
                        )
                        diagnostics.record("historical_anchor_created")
                    }
                    status = if (anchor?.trackingState == TrackingState.TRACKING) {
                        HistoricalArStatus.Confirmed
                    } else {
                        HistoricalArStatus.Searching
                    }
                } catch (_: NotTrackingException) {
                    trackingSince = 0L
                    status = HistoricalArStatus.Searching
                } catch (error: RuntimeException) {
                    onError(error)
                }
            }
        ) {
            anchor?.let { placed ->
                key(placed) {
                    AnchorNode(anchor = placed, apply = { isPositionEditable = false }) {
                        ModelNode(
                            modelInstance = model,
                            autoAnimate = false,
                            scale = Scale(1f),
                            isVisible = status == HistoricalArStatus.Confirmed && showModel
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)
                .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
        ) { Text(stringResource(R.string.back_to_card)) }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp).fillMaxWidth().heightIn(max = panelHeight),
            shape = MaterialTheme.shapes.large
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(location.name, style = MaterialTheme.typography.titleMedium)
                Text(location.period, style = MaterialTheme.typography.labelSmall)
                Text(
                    stringResource(if (waitExpired && anchor == null) R.string.geo_wait_expired else status.message),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (anchor != null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !showModel, onClick = { showModel = false },
                            enabled = status == HistoricalArStatus.Confirmed,
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text(stringResource(R.string.modern_view)) }
                        SegmentedButton(
                            selected = showModel, onClick = { showModel = true },
                            enabled = status == HistoricalArStatus.Confirmed,
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text(stringResource(R.string.reconstruction_view)) }
                    }
                }
                if (waitExpired || status == HistoricalArStatus.ServiceError) {
                    ArchiveAction(stringResource(R.string.retry), onRestart, Modifier.fillMaxWidth())
                }
                ArchiveAction(stringResource(R.string.open_viewer), onOpenViewer, Modifier.fillMaxWidth(), secondary = true)
                TextButton(onClick = onReport) { Text(stringResource(R.string.ar_report)) }
            }
        }
    }
}

private enum class HistoricalArStatus(@StringRes val message: Int) {
    Searching(R.string.geo_searching),
    OutsideViewpoint(R.string.geo_outside_viewpoint),
    Confirmed(R.string.geo_confirmed),
    Lost(R.string.geo_lost),
    Unsupported(R.string.geo_unsupported),
    ServiceError(R.string.geo_service_error)
}
