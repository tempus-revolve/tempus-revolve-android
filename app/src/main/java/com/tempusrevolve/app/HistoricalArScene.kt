package com.tempusrevolve.app

import android.hardware.GeomagneticField
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.Earth
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotTrackingException
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay

private const val FieldGroundRangeMetres = 8f

@Composable
internal fun HistoricalArScene(
    location: HistoricLocation,
    site: HistoricalSite,
    onError: (Exception) -> Unit,
    onInternetUnavailable: () -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    onOpenViewer: () -> Unit,
    diagnostics: ArDiagnostics,
    onReport: () -> Unit
) {
    val reconstruction = checkNotNull(location.reconstruction)
    val fieldStatue = location.id == LIBERTY_TEST_ID
    val verifyGround = fieldStatue && site.terrainRelative
    val fieldLog = remember(verifyGround, diagnostics) {
        if (verifyGround) FieldArDiagnostics(diagnostics) else null
    }
    val engine = rememberEngine()
    val loader = rememberModelLoader(engine)
    val loaded = remember(loader, reconstruction) { runCatching { loader.createModelInstance(reconstruction.assetPath) } }
    val model = loaded.getOrNull()
    if (model == null) {
        LaunchedEffect(loaded) { loaded.exceptionOrNull()?.let { onError(IllegalStateException(it)) } }
        return
    }

    var status by remember { mutableStateOf(HistoricalArStatus.Searching) }
    var guidance by remember { mutableStateOf<RevolveGuidance?>(null) }
    val projection = remember { FloatArray(16) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val placementAttempt = remember { RevolvePlacement() }
    var fieldLocked by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            placementAttempt.interrupt()
            if (verifyGround && !fieldLocked) anchor?.detach()
        }
    }
    var showModel by remember { mutableStateOf(true) }
    var sessionActive by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val needViewpoint = sessionActive && anchor == null &&
        (status == HistoricalArStatus.Searching || status == HistoricalArStatus.OutsideViewpoint ||
            status == HistoricalArStatus.AccuracyInsufficient)
    val phoneFix by rememberViewpointLocation(needViewpoint)
    val magneticHeading by rememberMagneticHeading(needViewpoint || (sessionActive && verifyGround && !fieldLocked))
    var hasGeoPosition by remember { mutableStateOf(false) }
    val declination = remember(phoneFix, site) {
        val latitude = phoneFix?.latitude ?: site.viewLatitude
        val longitude = phoneFix?.longitude ?: site.viewLongitude
        GeomagneticField(latitude.toFloat(), longitude.toFloat(), 0f, System.currentTimeMillis()).declination
    }
    val needsGeospatial = if (verifyGround) !fieldLocked else anchor == null
    LaunchedEffect(sessionActive, needsGeospatial) {
        if (!sessionActive || !needsGeospatial) return@LaunchedEffect
        var consecutiveOfflineChecks = 0
        while (true) {
            consecutiveOfflineChecks = if (context.hasValidatedInternet()) 0 else consecutiveOfflineChecks + 1
            if (consecutiveOfflineChecks == 2) {
                onInternetUnavailable()
                break
            }
            delay(1_000L)
        }
    }
    var waitExpired by remember { mutableStateOf(false) }
    val waiting = status == HistoricalArStatus.Searching || status == HistoricalArStatus.CheckingGround ||
        status == HistoricalArStatus.Lost || status == HistoricalArStatus.AccuracyInsufficient
    LaunchedEffect(sessionActive, waiting) {
        waitExpired = false
        if (sessionActive && waiting) {
            delay(30_000)
            waitExpired = true
        }
    }
    LaunchedEffect(status) {
        if (fieldLog != null) fieldLog.record("status=${status.name}")
        else diagnostics.record("historical_ar status=${status.name}")
    }

    Box(Modifier.fillMaxSize().background(ArchiveCamera)) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            surfaceType = SurfaceType.TextureSurface,
            engine = engine,
            modelLoader = loader,
            planeFindingMode = if (verifyGround) Config.PlaneFindingMode.HORIZONTAL else Config.PlaneFindingMode.DISABLED,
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
                fieldLog?.record(
                    "resumed build=${BuildConfig.VERSION_NAME} depthMode=${session.config.depthMode} " +
                        "occlusionRequested=true modelHeightM=${reconstruction.heightMetres} localAnchor=$fieldLocked"
                )
                sessionActive = true
                guidance = null
                hasGeoPosition = false
                status = if (session.config.geospatialMode == Config.GeospatialMode.ENABLED) {
                    if (anchor == null) HistoricalArStatus.Searching else HistoricalArStatus.Lost
                } else {
                    HistoricalArStatus.Unsupported
                }
            },
            onSessionPaused = {
                diagnostics.record("historical_session_paused")
                fieldLog?.record("paused localAnchor=$fieldLocked")
                sessionActive = false
                guidance = null
                hasGeoPosition = false
                placementAttempt.interrupt()
                if (anchor != null) status = HistoricalArStatus.Lost
            },
            onSessionUpdated = frame@{ session, frame ->
                if (!sessionActive || frame.timestamp == 0L) return@frame
                val now = SystemClock.elapsedRealtime()
                if (status == HistoricalArStatus.Unsupported || status.isServiceFailure) {
                    guidance = null
                    return@frame
                }
                val installed = anchor?.takeIf { !verifyGround || fieldLocked }
                if (installed != null) {
                    status = when (installedAnchorState(frame.camera.trackingState, installed.trackingState)) {
                        InstalledAnchorState.Visible -> HistoricalArStatus.Confirmed
                        InstalledAnchorState.WaitingForTracking -> HistoricalArStatus.Lost
                        InstalledAnchorState.RequiresRetry -> HistoricalArStatus.AnchorStopped
                    }
                    if (status == HistoricalArStatus.Confirmed) {
                        val base = installed.pose
                        guidance = if (showModel) frame.camera.aimAt(base, reconstruction.heightMetres, projection) else null
                        fieldLog?.sample(now, frame, session, site, base, reconstruction.heightMetres, showModel)
                    } else {
                        guidance = null
                        fieldLog?.waiting(now, "local_anchor_${anchor?.trackingState}", frame, null)
                    }
                    return@frame
                }
                val earth = session.earth
                if (earth == null) {
                    placementAttempt.interrupt()
                    guidance = null
                    hasGeoPosition = false
                    status = HistoricalArStatus.Searching
                    return@frame
                }
                if (earth.earthState != Earth.EarthState.ENABLED) {
                    placementAttempt.interrupt()
                    guidance = null
                    diagnostics.record("historical_earth error=${earth.earthState.name}")
                    status = when (earth.earthState) {
                        Earth.EarthState.ERROR_NOT_AUTHORIZED -> HistoricalArStatus.NotAuthorized
                        Earth.EarthState.ERROR_APK_VERSION_TOO_OLD -> HistoricalArStatus.UpdateAr
                        Earth.EarthState.ERROR_RESOURCE_EXHAUSTED -> HistoricalArStatus.QuotaExceeded
                        else -> HistoricalArStatus.ServiceError
                    }
                    return@frame
                }
                if (anchor?.trackingState == TrackingState.STOPPED) {
                    if (verifyGround) anchor?.detach()
                    anchor = null
                    placementAttempt.interrupt()
                }
                val pose = if (earth.trackingState == TrackingState.TRACKING &&
                    frame.camera.trackingState == TrackingState.TRACKING
                ) earth.cameraGeospatialPose else null
                hasGeoPosition = pose != null && pose.horizontalAccuracy in 0.0..25.0
                val heading = if (pose != null && pose.orientationYawAccuracy in 0.0..25.0) {
                    cameraHeadingDegrees(pose.eastUpSouthQuaternion)
                } else null
                if (pose != null &&
                    !site.canStartFrom(pose.latitude, pose.longitude, pose.horizontalAccuracy)
                ) {
                    fieldLog?.waiting(now, "viewpoint_gate", frame, pose)
                    placementAttempt.interrupt()
                    val view = geographicOffset(pose.latitude, pose.longitude, site.viewLatitude, site.viewLongitude)
                    val definitelyOutside = view.outsideViewpoint(site.viewRadiusMetres, pose.horizontalAccuracy)
                    val bearing = (heading ?: magneticHeading?.plus(declination.toDouble()))?.let {
                        view.relativeBearing(it, pose.horizontalAccuracy)
                    }
                    guidance = if (definitelyOutside ||
                        (bearing != null && pose.horizontalAccuracy in 0.0..site.maxHorizontalAccuracyMetres)
                    ) RevolveGuidance.Walk.toward(view, bearing, towardViewpoint = true) else null
                    status = if (definitelyOutside) {
                        HistoricalArStatus.OutsideViewpoint
                    } else HistoricalArStatus.AccuracyInsufficient
                    return@frame
                }
                if (pose == null || !site.acceptsAccuracy(
                        pose.horizontalAccuracy, pose.verticalAccuracy, pose.orientationYawAccuracy
                    )
                ) {
                    fieldLog?.waiting(now, if (pose == null) "geospatial_tracking" else "geospatial_accuracy", frame, pose)
                    guidance = null
                    placementAttempt.interrupt()
                    status = if (pose == null) HistoricalArStatus.Searching else HistoricalArStatus.AccuracyInsufficient
                    return@frame
                }
                val toModel = geographicOffset(pose.latitude, pose.longitude, site.latitude, site.longitude)
                val modelBearing = heading?.let { toModel.relativeBearing(it, pose.horizontalAccuracy) }
                val approachGround = if (verifyGround && toModel.distanceMetres > FieldGroundRangeMetres) {
                    val bearing = modelBearing ?: magneticHeading?.let {
                        toModel.relativeBearing(it + declination, pose.horizontalAccuracy)
                    }
                    RevolveGuidance.Walk.toward(toModel, bearing, towardViewpoint = false)
                } else null
                val aimBeforePlacement = if (anchor == null && approachGround == null) {
                    modelBearing?.let { CameraTurn.towardBearing(it, pose.orientationYawAccuracy) }
                        ?.let { RevolveGuidance.Aim(it) }
                } else null
                if (anchor != null && anchor?.trackingState != TrackingState.TRACKING) {
                    placementAttempt.interrupt()
                    guidance = null
                    status = HistoricalArStatus.Searching
                    return@frame
                }
                if (!placementAttempt.trackingReady(now)) {
                    guidance = if (anchor == null) approachGround ?: aimBeforePlacement else null
                    status = HistoricalArStatus.Searching
                    return@frame
                }
                try {
                    if (anchor == null) {
                        val orientation = site.orientation()
                        if (site.terrainRelative) {
                            guidance = approachGround ?: aimBeforePlacement
                            status = HistoricalArStatus.Searching
                            placementAttempt.requestTerrain { takeResult ->
                                fieldLog?.record("terrain_requested")
                                val future = earth.resolveAnchorOnTerrainAsync(
                                    site.latitude, site.longitude, site.altitudeMetres,
                                    orientation[0], orientation[1], orientation[2], orientation[3]
                                ) { resolved, result ->
                                    if (!takeResult()) {
                                        resolved?.detach()
                                        return@resolveAnchorOnTerrainAsync
                                    }
                                    if (result == Anchor.TerrainAnchorState.SUCCESS && resolved != null) {
                                        anchor = resolved
                                        if (fieldLog != null) fieldLog.record("terrain_resolved")
                                        else diagnostics.record("historical_anchor_created")
                                    } else {
                                        fieldLog?.record("terrain_failed result=${result.name}")
                                        diagnostics.record("historical_terrain error=${result.name}")
                                        status = when (result) {
                                            Anchor.TerrainAnchorState.ERROR_NOT_AUTHORIZED -> HistoricalArStatus.NotAuthorized
                                            Anchor.TerrainAnchorState.ERROR_UNSUPPORTED_LOCATION -> HistoricalArStatus.TerrainUnavailable
                                            else -> HistoricalArStatus.ServiceError
                                        }
                                    }
                                }
                                val cancel: () -> Unit = { future.cancel() }
                                cancel
                            }
                            return@frame
                        }
                        anchor = earth.createAnchor(
                            site.latitude, site.longitude, site.altitudeMetres,
                            orientation[0], orientation[1], orientation[2], orientation[3]
                        )
                        diagnostics.record("historical_anchor_created")
                    }
                    if (verifyGround) {
                        val terrain = checkNotNull(anchor)
                        val target = terrain.pose
                        val ground = frame.verifiedGroundUnder(target)
                        if (ground == null || pose.horizontalAccuracy > 3.0) {
                            val reason = when {
                                ground != null -> "ground_horizontal_accuracy"
                                frame.isOutsideGroundRange(target) -> "ground_range"
                                else -> "ground_no_usable_plane"
                            }
                            fieldLog?.waiting(now, reason, frame, pose, target, ground)
                            guidance = approachGround.takeIf { frame.isOutsideGroundRange(target) }
                            placementAttempt.resetGround()
                            status = if (ground != null) HistoricalArStatus.AccuracyInsufficient
                                else HistoricalArStatus.CheckingGround
                            return@frame
                        }
                        if (!placementAttempt.groundReady(now, ground.tx(), ground.ty(), ground.tz())) {
                            fieldLog?.waiting(now, "ground_settling", frame, pose, target, ground)
                            guidance = null
                            status = HistoricalArStatus.CheckingGround
                            return@frame
                        }
                        val placement = Pose(
                            floatArrayOf(ground.tx(), ground.ty() + site.altitudeMetres.toFloat(), ground.tz()),
                            target.rotationQuaternion
                        )
                        val local = session.createAnchor(placement)
                        terrain.detach()
                        anchor = local
                        fieldLocked = true
                        fieldLog?.locked(frame, pose, target, ground, local.pose, earth, site)
                    }
                    status = if (anchor?.trackingState == TrackingState.TRACKING) {
                        HistoricalArStatus.Confirmed
                    } else {
                        HistoricalArStatus.Searching
                    }
                    guidance = if (status == HistoricalArStatus.Confirmed && showModel) {
                        frame.camera.aimAt(checkNotNull(anchor).pose, reconstruction.heightMetres, projection)
                    } else null
                } catch (_: NotTrackingException) {
                    guidance = null
                    placementAttempt.interrupt()
                    status = HistoricalArStatus.Searching
                } catch (error: RuntimeException) {
                    onError(error)
                }
            }
        ) {
            anchor?.takeIf { !verifyGround || fieldLocked }?.let { placed ->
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

        val phoneGuidance = if (needViewpoint && !hasGeoPosition && guidance == null) phoneFix?.let { fix ->
            val view = geographicOffset(fix.latitude, fix.longitude, site.viewLatitude, site.viewLongitude)
            val accuracy = fix.accuracy.toDouble()
            if (!view.outsideViewpoint(site.viewRadiusMetres, accuracy)) null else {
                val bearing = magneticHeading?.let { view.relativeBearing(it + declination, accuracy) }
                RevolveGuidance.Walk.toward(view, bearing, towardViewpoint = true)
            }
        } else null
        val visibleStatus = if (phoneGuidance != null) HistoricalArStatus.OutsideViewpoint else status
        val visibleGuidance = (guidance ?: phoneGuidance)
            .takeIf { sessionActive && !status.isServiceFailure && (showModel || status != HistoricalArStatus.Confirmed) }
        val confirmed = status == HistoricalArStatus.Confirmed
        val canRetry = waitExpired || status == HistoricalArStatus.ServiceError ||
            status == HistoricalArStatus.AnchorStopped
        val instruction = when {
            confirmed && !showModel -> R.string.ar_today_hint
            confirmed && fieldStatue -> R.string.geo_statue_test_scale
            visibleStatus == HistoricalArStatus.OutsideViewpoint && visibleGuidance?.arrowDegrees == null ->
                R.string.geo_viewpoint_compass_pending
            visibleStatus == HistoricalArStatus.OutsideViewpoint -> visibleStatus.message
            waitExpired && anchor == null && status == HistoricalArStatus.Searching -> R.string.geo_wait_expired
            else -> visibleStatus.message
        }
        val actions: (@Composable () -> Unit)? = if (canRetry || needViewpoint) {
            {
                if (needViewpoint) {
                    ArchiveAction(
                        stringResource(R.string.viewpoint_open),
                        {
                            try {
                                uriHandler.openUri(site.viewpointMapUrl)
                            } catch (_: IllegalArgumentException) {
                                Toast.makeText(context, R.string.source_unavailable, Toast.LENGTH_SHORT).show()
                            }
                        },
                        Modifier.fillMaxWidth(),
                        secondary = true
                    )
                }
                if (canRetry) {
                    ArchiveAction(stringResource(R.string.revolve_retry_aim), onRestart, Modifier.fillMaxWidth(), secondary = true)
                }
            }
        } else null
        RevolveChrome(
            location = location,
            title = stringResource(visibleStatus.title),
            instruction = stringResource(instruction),
            onBack = onBack,
            onOpenViewer = onOpenViewer,
            confirmed = confirmed,
            warning = !confirmed && (waitExpired || visibleStatus != HistoricalArStatus.Searching),
            aiming = waiting && visibleStatus != HistoricalArStatus.OutsideViewpoint && visibleGuidance == null,
            guidance = visibleGuidance,
            showModel = showModel,
            onComparison = if (confirmed) ({ showModel = it }) else null,
            onReport = if (fieldStatue || canRetry || status.isServiceFailure || status == HistoricalArStatus.Unsupported) {
                {
                    fieldLog?.markReport(showModel && confirmed)
                    onReport()
                }
            } else null,
            actions = actions
        )
    }
}

private fun Camera.aimAt(target: Pose, heightMetres: Float, projection: FloatArray): RevolveGuidance? {
    val (x, y, z) = displayOrientedPose.inverse().transformPoint(
        floatArrayOf(target.tx(), target.ty() + heightMetres / 2f, target.tz())
    )
    getProjectionMatrix(projection, 0, 0.1f, 1000f)
    return CameraTurn.towardProjection(
        x, -z, projection[0] * x + projection[8] * z, projection[5] * y + projection[9] * z
    )?.let { RevolveGuidance.Aim(it) }
}

internal fun Frame.isOutsideGroundRange(target: Pose): Boolean {
    val camera = camera.pose
    val dx = camera.tx() - target.tx()
    val dz = camera.tz() - target.tz()
    return dx * dx + dz * dz > FieldGroundRangeMetres * FieldGroundRangeMetres
}

internal fun Frame.verifiedGroundUnder(target: Pose): Pose? {
    if (isOutsideGroundRange(target)) return null
    val camera = camera.pose
    val rayOrigin = floatArrayOf(target.tx(), camera.ty() - 0.60f, target.tz())
    return hitTest(rayOrigin, 0, floatArrayOf(0f, -1f, 0f), 0).firstNotNullOfOrNull { hit ->
        val plane = hit.trackable as? Plane ?: return@firstNotNullOfOrNull null
        val ground = hit.hitPose
        if (plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING && plane.trackingState == TrackingState.TRACKING &&
            plane.subsumedBy == null && plane.isPoseInPolygon(ground) && camera.ty() - ground.ty() in 0.60f..2.80f
        ) ground else null
    }
}

private enum class HistoricalArStatus(
    @StringRes val title: Int,
    @StringRes val message: Int,
    val isServiceFailure: Boolean = false
) {
    Searching(R.string.revolve_search_title, R.string.geo_searching),
    AccuracyInsufficient(R.string.geo_accuracy_title, R.string.geo_accuracy_instruction),
    CheckingGround(R.string.geo_ground_title, R.string.geo_ground_instruction),
    OutsideViewpoint(R.string.revolve_outside_title, R.string.geo_outside_viewpoint),
    Confirmed(R.string.revolve_confirmed_title, R.string.revolve_full_scale),
    Lost(R.string.revolve_lost_title, R.string.geo_lost),
    AnchorStopped(R.string.revolve_lost_title, R.string.geo_anchor_stopped),
    Unsupported(R.string.revolve_unavailable_title, R.string.geo_unsupported),
    NotAuthorized(R.string.geo_not_authorized_title, R.string.geo_not_authorized, isServiceFailure = true),
    UpdateAr(R.string.revolve_unavailable_title, R.string.geo_update_ar, isServiceFailure = true),
    QuotaExceeded(R.string.revolve_unavailable_title, R.string.geo_quota_exceeded, isServiceFailure = true),
    TerrainUnavailable(R.string.revolve_unavailable_title, R.string.geo_terrain_unavailable, isServiceFailure = true),
    ServiceError(R.string.revolve_unavailable_title, R.string.geo_service_error, isServiceFailure = true)
}
