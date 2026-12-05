package com.tempusrevolve.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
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
    val yaw = Math.toRadians(azimuth.toDouble())
    val pitch = Math.toRadians(elevation.toDouble())
    val cameraDistance = distance * (0.7f / viewportAspect).coerceAtLeast(1f)
    SideEffect {
        camera.position = Position(
            (cameraDistance * cos(pitch) * sin(yaw)).toFloat(),
            (cameraDistance * sin(pitch)).toFloat(),
            (cameraDistance * cos(pitch) * cos(yaw)).toFloat()
        )
        camera.lookAt(Position(0f, 0f, 0f))
    }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ArchiveTopBar(stringResource(R.string.viewer_title), stringResource(R.string.back_to_card), onBack)
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(location.period, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(location.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
        }
        if (model == null) {
            Text(stringResource(R.string.viewer_error), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyLarge)
            ArchiveAction(stringResource(R.string.retry), onClick = { attempts++ }, Modifier.padding(horizontal = 20.dp), secondary = true)
        } else {
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp)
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
                    autoCenterContent = false
                ) {
                    ModelNode(
                        modelInstance = model,
                        autoAnimate = false,
                        scale = Scale(modelScale),
                        position = Position(0f, -reconstruction.heightMetres * modelScale / 2f, 0f)
                    )
                }
                Box(Modifier.matchParentSize().pointerInput(Unit) {
                    detectTransformGestures(panZoomLock = true) { _, pan, zoom, _ ->
                        if (zoom != 1f) {
                            distance = (distance / zoom).coerceIn(MinDistance, MaxDistance)
                        } else {
                            val sensitivity = 180f / size.width.coerceAtLeast(1)
                            azimuth = (azimuth - pan.x * sensitivity) % 360f
                            elevation = (elevation + pan.y * sensitivity).coerceIn(5f, 80f)
                        }
                    }
                })
            }
            Text(
                stringResource(R.string.viewer_gestures), Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            ArchiveAction(
                stringResource(R.string.viewer_reset),
                {
                    azimuth = reconstruction.previewAzimuth
                    elevation = InitialElevation
                    distance = initialDistance
                },
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp),
                secondary = true
            )
        }
    }
}
