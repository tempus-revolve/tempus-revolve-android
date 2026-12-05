package com.tempusrevolve.app

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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

    Box(Modifier.fillMaxSize().background(ArchiveCamera)) {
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

        val confirmed = status == HistoricalArStatus.Confirmed
        val canRetry = waitExpired || status == HistoricalArStatus.ServiceError
        val instruction = when {
            confirmed && !showModel -> R.string.ar_today_hint
            waitExpired && anchor == null -> R.string.geo_wait_expired
            else -> status.message
        }
        val retryAction: (@Composable () -> Unit)? = if (canRetry) {
            { ArchiveAction(stringResource(R.string.revolve_retry_aim), onRestart, Modifier.fillMaxWidth(), secondary = true) }
        } else null
        RevolveChrome(
            location = location,
            title = stringResource(status.title),
            instruction = stringResource(instruction),
            onBack = onBack,
            onOpenViewer = onOpenViewer,
            confirmed = confirmed,
            warning = !confirmed && (waitExpired || status != HistoricalArStatus.Searching),
            aiming = waiting,
            showModel = showModel,
            onComparison = if (confirmed) ({ showModel = it }) else null,
            onReport = if (canRetry || status == HistoricalArStatus.Unsupported) onReport else null,
            actions = retryAction
        )
    }
}

private enum class HistoricalArStatus(@StringRes val title: Int, @StringRes val message: Int) {
    Searching(R.string.revolve_search_title, R.string.geo_searching),
    OutsideViewpoint(R.string.revolve_outside_title, R.string.geo_outside_viewpoint),
    Confirmed(R.string.revolve_confirmed_title, R.string.revolve_full_scale),
    Lost(R.string.revolve_lost_title, R.string.geo_lost),
    Unsupported(R.string.revolve_unavailable_title, R.string.geo_unsupported),
    ServiceError(R.string.revolve_unavailable_title, R.string.geo_service_error)
}
