package com.tempusrevolve.app

import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import kotlin.math.cos
import kotlin.math.sin

private const val PreviewSize = 2f
private const val InitialElevation = 21f
private const val InitialDistance = 4.2f
private const val InitialWideModelDistance = 4.8f
private const val MinDistance = 2f
private const val MaxDistance = 7f

@Composable
internal fun LocationViewer(
    location: HistoricLocation,
    reconstruction: BundledReconstruction,
    onBack: () -> Unit
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val camera = rememberCameraNode(engine)
    var attempts by remember { mutableIntStateOf(0) }
    val model = remember(modelLoader, reconstruction, attempts) {
        runCatching { modelLoader.createModelInstance(reconstruction.assetPath) }.getOrNull()
    }
    val modelScale = PreviewSize / reconstruction.longestDimension
    val initialDistance = if (reconstruction.widthMetres == reconstruction.longestDimension) {
        InitialWideModelDistance
    } else {
        InitialDistance
    }
    var azimuth by rememberSaveable { mutableFloatStateOf(reconstruction.previewAzimuth) }
    var elevation by rememberSaveable { mutableFloatStateOf(InitialElevation) }
    var distance by rememberSaveable { mutableFloatStateOf(initialDistance) }
    var viewportAspect by remember { mutableFloatStateOf(1f) }
    val enlargedText = LocalDensity.current.fontScale >= 1.6f
    val context = LocalContext.current
    val zoomGesture = remember(context) {
        ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                distance = (distance / detector.scaleFactor).coerceIn(MinDistance, MaxDistance)
                return true
            }
        }).apply { isQuickScaleEnabled = false }
    }
    val rotateGesture = remember(context, zoomGesture) {
        GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true

            override fun onScroll(
                start: MotionEvent?,
                event: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (event.pointerCount != 1 || zoomGesture.isInProgress) return false
                azimuth = (azimuth + distanceX * 0.3f) % 360f
                elevation = (elevation - distanceY * 0.3f).coerceIn(5f, 80f)
                return true
            }
        })
    }
    SideEffect {
        val yaw = Math.toRadians(azimuth.toDouble())
        val pitch = Math.toRadians(elevation.toDouble())
        val cameraDistance = distance * (0.7f / viewportAspect).coerceAtLeast(1f)
        camera.position = Position(
            (cameraDistance * cos(pitch) * sin(yaw)).toFloat(),
            (cameraDistance * sin(pitch)).toFloat(),
            (cameraDistance * cos(pitch) * cos(yaw)).toFloat()
        )
        camera.lookAt(Position(0f, 0f, 0f))
    }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) {
            Text(stringResource(R.string.back_to_card))
        }
        Text(location.period, style = MaterialTheme.typography.labelLarge)
        Text(location.name, style = MaterialTheme.typography.displaySmall)
        if (model == null) {
            Text(stringResource(R.string.viewer_error), style = MaterialTheme.typography.bodyLarge)
            ArchiveAction(stringResource(R.string.retry), onClick = { attempts++ }, secondary = true)
        } else {
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)
                    .onSizeChanged { if (it.height > 0) viewportAspect = it.width.toFloat() / it.height }
            ) {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    surfaceType = SurfaceType.TextureSurface,
                    engine = engine,
                    modelLoader = modelLoader,
                    cameraNode = camera,
                    cameraManipulator = null,
                    isOpaque = false,
                    autoCenterContent = false,
                    onTouchEvent = { event, _ ->
                        zoomGesture.onTouchEvent(event)
                        rotateGesture.onTouchEvent(event)
                        true
                    }
                ) {
                    ModelNode(
                        modelInstance = model,
                        autoAnimate = false,
                        scale = Scale(modelScale),
                        position = Position(0f, -reconstruction.heightMetres * modelScale / 2f, 0f)
                    )
                }
            }
            Text(stringResource(R.string.viewer_gestures), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArchiveAction(
                    stringResource(if (enlargedText) R.string.viewer_rotate_short else R.string.viewer_rotate),
                    { azimuth = (azimuth + 45f) % 360f },
                    Modifier.weight(1f), secondary = true
                )
                ArchiveAction(
                    stringResource(if (enlargedText) R.string.viewer_reset_short else R.string.viewer_reset),
                    {
                        azimuth = reconstruction.previewAzimuth
                        elevation = InitialElevation
                        distance = initialDistance
                    },
                    Modifier.weight(1f), secondary = true
                )
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val zoomIn = stringResource(R.string.viewer_zoom_in)
                val zoomOut = stringResource(R.string.viewer_zoom_out)
                ArchiveAction(
                    if (enlargedText) "+" else zoomIn, { distance = (distance / 1.25f).coerceAtLeast(MinDistance) },
                    Modifier.weight(1f).semantics { if (enlargedText) contentDescription = zoomIn },
                    enabled = distance > MinDistance, secondary = true
                )
                ArchiveAction(
                    if (enlargedText) "−" else zoomOut, { distance = (distance * 1.25f).coerceAtMost(MaxDistance) },
                    Modifier.weight(1f).semantics { if (enlargedText) contentDescription = zoomOut },
                    enabled = distance < MaxDistance, secondary = true
                )
            }
        }
    }
}
