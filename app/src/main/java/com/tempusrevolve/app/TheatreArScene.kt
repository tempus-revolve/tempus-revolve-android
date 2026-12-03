package com.tempusrevolve.app

import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.DeadlineExceededException
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.ResourceExhaustedException
import com.google.ar.core.exceptions.SessionPausedException
import io.github.sceneview.SurfaceType
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode as SceneAnchorNode
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val THEATRE_MODEL_ASSET = "models/dunderski_theatre.glb"

@Composable
internal fun TheatreArScene(
    location: HistoricLocation,
    onError: (Exception) -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    onOpenViewer: () -> Unit,
    diagnostics: ArDiagnostics,
    onReport: () -> Unit
) {
    val resources = LocalContext.current.resources
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = remember(modelLoader) {
        runCatching { modelLoader.createModelInstance(THEATRE_MODEL_ASSET) }
    }
    val theatre = model.getOrNull()
    if (theatre == null) {
        LaunchedEffect(model) {
            onError(IllegalStateException("Could not load $THEATRE_MODEL_ASSET", model.exceptionOrNull()))
        }
        return
    }

    val sceneFrame = remember { SceneFrame() }
    var placement by remember { mutableStateOf<TheatrePlacement?>(null) }
    var selectedSize by remember { mutableStateOf(TheatreSize.Full) }
    var showReconstruction by remember { mutableStateOf(false) }
    var reconstructionStarted by remember { mutableStateOf(false) }
    var scanState by remember { mutableIntStateOf(R.string.starting) }
    var tapFeedback by remember { mutableStateOf<Int?>(null) }
    var restartAvailable by remember { mutableStateOf(false) }
    var trackingRetryAvailable by remember { mutableStateOf(false) }
    var fullScaleHint by remember { mutableIntStateOf(R.string.full_scale_hint) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reportError by rememberUpdatedState(onError)
    val recoveringPlacement = placement != null &&
        scanState != R.string.placed && scanState != R.string.starting

    fun selectFloorAt(x: Float, y: Float) {
        if (placement != null) return
        val frame = sceneFrame.latest ?: return
        val camera = frame.camera
        if (camera.trackingState != TrackingState.TRACKING) {
            scanState = trackingMessage(camera.trackingFailureReason, sceneFrame.hasTracked)
            diagnostics.record("placement_rejected camera=${camera.trackingState} reason=${camera.trackingFailureReason}")
            return
        }

        try {
            val hit = frame.findHorizontalHit(x, y, viewport)
            if (hit == null) {
                Log.d(LOG_TAG, "Placement missed a horizontal surface")
                diagnostics.record("placement_rejected no_horizontal_hit")
                tapFeedback = R.string.tap_inside_plane
                return
            }
            val trackable = hit.trackable
            val anchorPose = Pose.makeTranslation(hit.hitPose.translation)
            val cameraInAnchor = anchorPose.inverse().transformPoint(camera.pose.translation)
            val yaw = Math.toDegrees(
                atan2(cameraInAnchor[0].toDouble(), cameraInAnchor[2].toDouble())
            ).toFloat()
            placement = TheatrePlacement(trackable.createAnchor(anchorPose), yaw, trackable as? Plane, selectedSize)
            tapFeedback = null
            fullScaleHint = R.string.full_scale_hint
            sceneFrame.nextFramingCheckAt = 0L
            Log.i(LOG_TAG, "Local theatre anchor created from ${trackable.javaClass.simpleName}")
            diagnostics.record("anchor_created surface=${trackable.javaClass.simpleName}")
            diagnostics.record("scale_set percent=${selectedSize.percent}")
        } catch (exception: RuntimeException) {
            diagnostics.record("placement_error type=${exception.javaClass.simpleName}")
            when (exception) {
                is NotTrackingException, is SessionPausedException, is DeadlineExceededException ->
                    scanState = R.string.recovering_tracking
                is ResourceExhaustedException -> {
                    Log.w(LOG_TAG, "Could not create local anchor", exception)
                    tapFeedback = R.string.anchor_failed
                }
                else -> reportError(exception)
            }
        }
    }

    LaunchedEffect(tapFeedback) {
        if (tapFeedback != null) {
            delay(2_000)
            tapFeedback = null
        }
    }

    LaunchedEffect(lifecycle, recoveringPlacement) {
        restartAvailable = false
        if (recoveringPlacement) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(ANCHOR_RECOVERY_TIMEOUT_MS)
                restartAvailable = true
            }
        }
    }

    LaunchedEffect(lifecycle, sceneFrame) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val resumedAt = SystemClock.elapsedRealtime()
            while (true) {
                delay(1_000)
                val now = SystemClock.elapsedRealtime()
                val lastImageAt = maxOf(resumedAt, sceneFrame.lastImageAt)
                if (now - lastImageAt >= CAMERA_TIMEOUT_MS) {
                    reportError(CameraFramesTimeout())
                    break
                }
                trackingRetryAvailable =
                    now - maxOf(resumedAt, sceneFrame.lastReliableTrackingAt) >= TRACKING_RETRY_MS
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(ArchiveCamera)) {
        val panelMaxHeight = maxHeight * 0.65f
        ARSceneView(
            modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it },
            surfaceType = SurfaceType.TextureSurface,
            engine = engine,
            modelLoader = modelLoader,
            sessionCameraConfig = null,
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            depthMode = Config.DepthMode.AUTOMATIC,
            sceneUnderstanding = SceneUnderstanding(occlusion = true),
            planeRenderer = placement == null,
            permissionHandler = null,
            onSessionFailed = reportError,
            onSessionResumed = { session ->
                Log.i(LOG_TAG, "AR session resumed, depth mode=${session.config.depthMode}")
                diagnostics.record("session_resumed depth=${session.config.depthMode}")
                sceneFrame.lastImageAt = 0
                sceneFrame.sessionResumedAt = SystemClock.elapsedRealtime()
                sceneFrame.reportedPlacementReady = false
            },
            onSessionPaused = {
                diagnostics.record("session_paused")
                trackingRetryAvailable = false
                fullScaleHint = R.string.full_scale_hint
                sceneFrame.latest = null
                sceneFrame.hasCenterHit = false
                sceneFrame.hasSurface = false
                sceneFrame.nextPlaneCheckAt = 0L
                sceneFrame.nextFramingCheckAt = 0L
                sceneFrame.pendingHint = R.string.starting
                sceneFrame.trackingSince = 0L
                tapFeedback = null
                scanState = R.string.starting
            },
            onSessionUpdated = update@{ session, frame ->
                val timestamp = frame.timestamp
                if (timestamp == 0L) return@update
                val now = SystemClock.elapsedRealtime()
                if (timestamp != sceneFrame.lastTimestamp) {
                    if (sceneFrame.lastImageAt == 0L) {
                        Log.i(LOG_TAG, "AR camera delivered its first image")
                        diagnostics.record("first_camera_frame after_ms=${now - sceneFrame.sessionResumedAt}")
                    }
                    sceneFrame.lastTimestamp = timestamp
                    sceneFrame.lastImageAt = now
                }
                sceneFrame.latest = frame
                val camera = frame.camera
                sceneFrame.cameraTracking = camera.trackingState
                val cameraIsTracking = sceneFrame.cameraTracking == TrackingState.TRACKING
                sceneFrame.cameraFailure = if (cameraIsTracking) TrackingFailureReason.NONE else camera.trackingFailureReason
                if (cameraIsTracking) {
                    if (sceneFrame.trackingSince == 0L) sceneFrame.trackingSince = now
                    if (now - sceneFrame.trackingSince >= RELIABLE_TRACKING_MS) {
                        sceneFrame.lastReliableTrackingAt = now
                        trackingRetryAvailable = false
                    }
                } else {
                    sceneFrame.trackingSince = 0L
                }
                val anchorState = placement?.anchor?.trackingState
                if (anchorState != sceneFrame.anchorTracking) {
                    sceneFrame.anchorTracking = anchorState
                    diagnostics.record("anchor_tracking state=${anchorState ?: "NONE"}")
                }
                if (anchorState == TrackingState.STOPPED) {
                    Log.i(LOG_TAG, "Local theatre anchor stopped tracking")
                    placement = null
                    showReconstruction = false
                    reconstructionStarted = false
                }
                if (cameraIsTracking) {
                    sceneFrame.hasTracked = true
                    if (placement == null && viewport != IntSize.Zero &&
                        now >= sceneFrame.nextPlaneCheckAt
                    ) {
                        val hit = frame.findHorizontalHit(viewport.width / 2f, viewport.height / 2f, viewport)
                        sceneFrame.hasCenterHit = hit != null
                        if (hit != null && !sceneFrame.reportedPlacementReady) {
                            val elapsed = now - sceneFrame.sessionResumedAt
                            Log.i(LOG_TAG, "Placement ready after ${elapsed}ms from ${hit.trackable.javaClass.simpleName}")
                            diagnostics.record("surface_ready after_ms=$elapsed surface=${hit.trackable.javaClass.simpleName}")
                            sceneFrame.reportedPlacementReady = true
                        }
                        sceneFrame.hasSurface = sceneFrame.hasCenterHit ||
                            session.getAllTrackables(Plane::class.java).any { it.isPlacementSurface() }
                        sceneFrame.nextPlaneCheckAt = now + PLANE_CHECK_INTERVAL_MS
                    }
                    val placed = placement
                    if (placed != null && anchorState == TrackingState.TRACKING && showReconstruction &&
                        placed.size == TheatreSize.Full && now >= sceneFrame.nextFramingCheckAt
                    ) {
                        val hint = camera.fullScaleFramingHint(placed.groundedPose().translation, sceneFrame.projection)
                        if (hint != fullScaleHint) {
                            Log.i(LOG_TAG, "Full scale framing guidance=$hint")
                            diagnostics.record("full_scale_framing hint=${resources.getResourceEntryName(hint)}")
                        }
                        fullScaleHint = hint
                        sceneFrame.nextFramingCheckAt = now + PLANE_CHECK_INTERVAL_MS
                    }
                } else {
                    sceneFrame.hasCenterHit = false
                    sceneFrame.nextPlaneCheckAt = 0L
                }
                val hint = when {
                    !cameraIsTracking ->
                        trackingMessage(sceneFrame.cameraFailure, sceneFrame.hasTracked)
                    anchorState == TrackingState.TRACKING -> R.string.placed
                    placement != null -> R.string.recovering_tracking
                    sceneFrame.hasCenterHit -> R.string.placement_ready
                    sceneFrame.hasSurface -> R.string.surface_found
                    else -> R.string.scan_surface
                }
                if (sceneFrame.pendingHint != hint) {
                    sceneFrame.pendingHint = hint
                    sceneFrame.hintPendingSince = now
                }
                if (hint != scanState && (scanState == R.string.starting ||
                            hint == R.string.placed || hint == R.string.placement_ready ||
                            now - sceneFrame.hintPendingSince >= HINT_DELAY_MS)
                ) {
                    scanState = hint
                    diagnostics.record("ar_state hint=${resources.getResourceEntryName(hint)} camera=${sceneFrame.cameraTracking} reason=${sceneFrame.cameraFailure}")
                    if (hint == R.string.placed) Log.i(LOG_TAG, "Local theatre anchor is tracking")
                }
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, _ -> selectFloorAt(event.x, event.y) }
            )
        ) {
            placement?.let { placed ->
                val grounding = remember(placed.anchor) { TheatreGrounding() }
                val scale = placed.size.scale
                val visible = showReconstruction && scanState == R.string.placed
                if (visible) {
                    placed.floor?.let { ShadowReceiverPlane(it, shadowIntensity = 0.35f) }
                }
                AnchorNode(
                    anchor = placed.anchor,
                    updateAnchorPose = false,
                    onUpdated = { grounding.update(placed) },
                    apply = {
                        isPositionEditable = false
                        grounding.node = this
                        grounding.update(placed)
                    }
                ) {
                    ModelNode(
                        modelInstance = theatre,
                        autoAnimate = false,
                        position = theatreModelOffset(scale, placed.yaw),
                        rotation = Rotation(y = placed.yaw),
                        scale = Scale(scale),
                        isVisible = visible
                    )
                }
                SideEffect { grounding.update(placed) }
            }
        }
        val canRevolve = placement != null && scanState == R.string.placed
        val showRestart = restartAvailable && recoveringPlacement
        Surface(
            modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            shape = MaterialTheme.shapes.large
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back_to_card)) }
        }
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            shape = MaterialTheme.shapes.large
        ) {
            TextButton(onClick = {
                placement?.takeIf { it.anchor.trackingState == TrackingState.TRACKING }?.let { placed ->
                    val correctionMm = ((placed.groundedPose().ty() - placed.anchor.pose.ty()) * 1_000).roundToInt()
                    diagnostics.record("floor_contact plane_confirmed=${placed.floor != null} correction_mm=$correctionMm")
                }
                diagnostics.record(
                    "issue_marked camera=${sceneFrame.cameraTracking} reason=${sceneFrame.cameraFailure} " +
                        "anchor=${sceneFrame.anchorTracking ?: "NONE"} center_hit=${sceneFrame.hasCenterHit} " +
                        "scale=${selectedSize.percent} reconstruction=$showReconstruction " +
                        "hint=${resources.getResourceEntryName(scanState)} framing=${resources.getResourceEntryName(fullScaleHint)}"
                )
                onReport()
            }) { Text(stringResource(R.string.ar_report)) }
        }
        if (placement == null && scanState != R.string.starting) {
            Canvas(Modifier.align(Alignment.Center).size(24.dp)) {
                drawCircle(Color.Black, style = Stroke(4.dp.toPx()))
                drawCircle(if (scanState == R.string.placement_ready) Color(0xFF9BE6A0) else Color.White, style = Stroke(2.dp.toPx()))
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
                .fillMaxWidth()
                .heightIn(max = panelMaxHeight),
            shape = MaterialTheme.shapes.large,
            color = if (recoveringPlacement) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
        ) {
            val message = when {
                showRestart -> R.string.anchor_recovery_timeout
                recoveringPlacement -> R.string.ar_tracking_lost
                canRevolve && !reconstructionStarted -> R.string.point_selected
                canRevolve && !showReconstruction -> R.string.ar_today_hint
                canRevolve && selectedSize == TheatreSize.Full -> fullScaleHint
                else -> tapFeedback ?: scanState
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(location.name, style = MaterialTheme.typography.titleMedium)
                Text(location.period, style = MaterialTheme.typography.labelSmall)
                Text(
                    stringResource(if (canRevolve && reconstructionStarted) R.string.ar_tracking_confirmed else R.string.ar_manual),
                    color = if (canRevolve && reconstructionStarted) ArchivePositive else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    stringResource(message),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    TheatreSize.entries.forEachIndexed { index, size ->
                        SegmentedButton(
                            selected = selectedSize == size,
                            onClick = {
                                if (selectedSize != size || placement != null) {
                                    selectedSize = size
                                    placement = null
                                    showReconstruction = false
                                    reconstructionStarted = false
                                    tapFeedback = null
                                    sceneFrame.hasCenterHit = false
                                    sceneFrame.nextPlaneCheckAt = 0L
                                    scanState = R.string.scan_surface
                                    diagnostics.record("size_selected percent=${size.percent}")
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, TheatreSize.entries.size),
                            icon = {}
                        ) { Text(stringResource(size.label)) }
                    }
                }
                Text(
                    stringResource(R.string.scale_value, selectedSize.percent, THEATRE_LENGTH_METRES * selectedSize.scale),
                    style = MaterialTheme.typography.labelLarge
                )
                fun displayReconstruction(visible: Boolean) {
                    if (showReconstruction != visible) {
                        showReconstruction = visible
                        sceneFrame.nextFramingCheckAt = 0L
                        val mode = if (visible) "reconstruction" else "today"
                        diagnostics.record("view_set mode=$mode")
                    }
                }
                if (reconstructionStarted) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !showReconstruction, onClick = { displayReconstruction(false) },
                            enabled = canRevolve, shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text(stringResource(R.string.modern_view)) }
                        SegmentedButton(
                            selected = showReconstruction, onClick = { displayReconstruction(true) },
                            enabled = canRevolve, shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text(stringResource(R.string.reconstruction_view)) }
                    }
                } else {
                    ArchiveAction(
                        stringResource(R.string.revolve),
                        {
                            reconstructionStarted = true
                            displayReconstruction(true)
                        },
                        Modifier.fillMaxWidth(),
                        enabled = canRevolve
                    )
                }
                if (showRestart) {
                    Button(onClick = onRestart, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.restart_placement))
                    }
                }
                if (trackingRetryAvailable && placement == null && scanState != R.string.placement_ready) {
                    Button(onClick = onRestart, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.restart_ar))
                    }
                }
                ArchiveAction(
                    stringResource(R.string.open_viewer), onOpenViewer, Modifier.fillMaxWidth(), secondary = true
                )
            }
        }
    }
}

private class SceneFrame {
    var latest: Frame? = null
    var lastTimestamp = 0L
    var lastImageAt = 0L
    var cameraTracking = TrackingState.PAUSED
    var cameraFailure = TrackingFailureReason.NONE
    var anchorTracking: TrackingState? = null
    var trackingSince = 0L
    var lastReliableTrackingAt = 0L
    var hasTracked = false
    var hasCenterHit = false
    var hasSurface = false
    var nextPlaneCheckAt = 0L
    var nextFramingCheckAt = 0L
    var sessionResumedAt = 0L
    var reportedPlacementReady = false
    val projection = FloatArray(16)
    var pendingHint = R.string.starting
    var hintPendingSince = 0L
}

internal enum class TheatreSize(val percent: Int, @StringRes val label: Int) {
    Full(100, R.string.size_full),
    Medium(10, R.string.size_medium),
    Small(1, R.string.size_small);

    val scale: Float get() = percent / 100f
}

private class TheatrePlacement(
    val anchor: Anchor,
    val yaw: Float,
    private val supportPlane: Plane?,
    val size: TheatreSize
) {
    val floor: Plane?
        get() = supportPlane?.let { plane ->
            generateSequence(plane) { it.subsumedBy }.last().takeIf { it.isPlacementSurface() }
        }

    fun groundedPose(): Pose {
        val level = anchor.pose.levelled()
        val plane = floor?.centerPose ?: return level
        return level.onGroundAt(level.translation, plane)
    }
}

private class TheatreGrounding {
    var node: SceneAnchorNode? = null

    fun update(placement: TheatrePlacement) {
        if (placement.anchor.trackingState == TrackingState.TRACKING) {
            node?.pose = placement.groundedPose()
        }
    }
}

// Apply horizontal displacement in a gravity-aligned frame while following the anchor's translation and heading.
internal fun Pose.levelled(): Pose {
    val forward = zAxis
    val halfYaw = atan2(forward[0], forward[2]) / 2f
    return Pose(translation, floatArrayOf(0f, sin(halfYaw), 0f, cos(halfYaw)))
}

internal fun Pose.onGroundAt(step: FloatArray, plane: Pose): Pose {
    val localHeight = plane.inverse().transformPoint(step)[1]
    val correction = -localHeight / plane.yAxis[1]
    if (!correction.isFinite() || abs(correction) > GROUND_HEIGHT_TOLERANCE_METRES) return this
    return Pose(floatArrayOf(tx(), ty() + correction, tz()), rotationQuaternion)
}

internal class CameraFramesTimeout : Exception("No fresh frames from ARCore")

private const val LOG_TAG = "TempusRevolve"
private const val THEATRE_LENGTH_METRES = 45f
// Centre of the front edge of the main entrance's ground-level step in the r3 colour GLB.
private const val ENTRANCE_X_METRES = 0.72f
private const val ENTRANCE_Z_METRES = 22.09f
private const val GROUND_HEIGHT_TOLERANCE_METRES = 0.06f
private const val CAMERA_TIMEOUT_MS = 8_000L
private const val TRACKING_RETRY_MS = 25_000L
private const val RELIABLE_TRACKING_MS = 1_500L
private const val PLANE_CHECK_INTERVAL_MS = 250L
private const val HINT_DELAY_MS = 650L
private const val ANCHOR_RECOVERY_TIMEOUT_MS = 8_000L

internal fun theatreModelOffset(scale: Float, yawDegrees: Float): Position {
    val yaw = Math.toRadians(yawDegrees.toDouble())
    val x = ENTRANCE_X_METRES * cos(yaw) + ENTRANCE_Z_METRES * sin(yaw)
    val z = ENTRANCE_Z_METRES * cos(yaw) - ENTRANCE_X_METRES * sin(yaw)
    return Position(-scale * x.toFloat(), 0f, -scale * z.toFloat())
}

@StringRes
private fun Camera.fullScaleFramingHint(entrance: FloatArray, projection: FloatArray): Int {
    val viewPose = displayOrientedPose
    val worldToView = viewPose.inverse()
    val step = worldToView.transformPoint(entrance)
    val door = worldToView.transformPoint(floatArrayOf(entrance[0], entrance[1] + 1.5f, entrance[2]))
    getProjectionMatrix(projection, 0, 0.1f, 100f)
    if (!isEntranceInView(step[0], step[1], step[2], projection) &&
        !isEntranceInView(door[0], door[1], door[2], projection)
    ) return R.string.full_scale_aim_at_entrance
    val distance = hypot(viewPose.tx() - entrance[0], viewPose.tz() - entrance[2])
    return if (distance < 4f) R.string.full_scale_step_back else R.string.full_scale_hint
}

internal fun isEntranceInView(x: Float, y: Float, z: Float, projection: FloatArray): Boolean {
    val w = -z
    if (w <= 0.1f) return false
    val clipX = projection[0] * x + projection[8] * z
    val clipY = projection[5] * y + projection[9] * z
    return abs(clipX) <= w && abs(clipY) <= w
}

private fun Frame.findHorizontalHit(x: Float, y: Float, viewport: IntSize): HitResult? {
    val hits = hitTest(x, y)
    hits.firstOrNull { candidate ->
        val plane = candidate.trackable as? Plane
        plane != null && plane.isPlacementSurface() && plane.isPoseInPolygon(candidate.hitPose)
    }?.let { return it }

    val center = hits.firstDepthHit() ?: return null
    val offset = minOf(viewport.width, viewport.height) * 0.08f
    if (offset <= 0f || x < offset || x > viewport.width - offset ||
        y < offset || y > viewport.height - offset
    ) return null

    // In ARCore world coordinates +Y is up. Compare metric height along both screen axes.
    val centerPose = center.hitPose
    val neighbors = listOf(x - offset to y, x + offset to y, x to y - offset, x to y + offset)
        .map { (sampleX, sampleY) ->
            hitTest(sampleX, sampleY).firstDepthHit()?.hitPose?.let { pose ->
                isLevelDepthOffset(pose.tx() - centerPose.tx(), pose.ty() - centerPose.ty(), pose.tz() - centerPose.tz())
            }
        }
    return center.takeIf { hasLevelDepthSupport(neighbors) }
}

internal fun hasLevelDepthSupport(neighbors: List<Boolean?>): Boolean =
    neighbors.count { it == true } >= 3 && false !in neighbors

private fun List<HitResult>.firstDepthHit() = firstOrNull { hit ->
    val depth = hit.trackable as? DepthPoint
    depth?.trackingState == TrackingState.TRACKING && hit.distance in 0.45f..5f
}

internal fun isLevelDepthOffset(dx: Float, dy: Float, dz: Float): Boolean {
    val run = hypot(dx, dz)
    return run >= 0.035f && abs(dy) <= minOf(0.04f, run * 0.18f)
}

private fun Plane.isPlacementSurface() =
    type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
        trackingState == TrackingState.TRACKING &&
        subsumedBy == null

@StringRes
private fun trackingMessage(reason: TrackingFailureReason, hasTracked: Boolean) = when (reason) {
    TrackingFailureReason.INSUFFICIENT_LIGHT -> R.string.more_light
    TrackingFailureReason.EXCESSIVE_MOTION -> R.string.move_slowly
    TrackingFailureReason.INSUFFICIENT_FEATURES -> R.string.more_detail
    TrackingFailureReason.CAMERA_UNAVAILABLE -> R.string.camera_unavailable
    else -> if (hasTracked) R.string.recovering_tracking else R.string.start_tracking
}
