package com.tempusrevolve.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.json.JSONArray
import kotlin.math.min
import kotlin.math.roundToInt

// Local projection in kilometres at the latitude of Novi Sad.
private fun cityPoint(latitude: Double, longitude: Double) =
    Offset(((longitude - 19.846) * 78.3).toFloat(), ((45.250 - latitude) * 111.1).toFloat())

private data class CityPath(val kind: String, val path: Path)

@Composable
internal fun OfflineNoviSadMap(
    locations: List<HistoricLocation>,
    selectedId: String?,
    onSelect: (HistoricLocation) -> Unit,
    modifier: Modifier = Modifier
) {
    val assets = LocalContext.current.assets
    val paths = remember(assets) {
        val data = assets.open("map/novi-sad.json").bufferedReader().use { JSONArray(it.readText()) }
        List(data.length()) { index ->
            val row = data.getJSONArray(index)
            val kind = row.getString(0)
            val path = Path()
            for (pointIndex in 1 until row.length() step 2) {
                val point = cityPoint(row.getDouble(pointIndex), row.getDouble(pointIndex + 1))
                if (pointIndex == 1) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            if (kind == "water") path.close()
            CityPath(kind, path)
        }
    }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var centreX by rememberSaveable { mutableFloatStateOf(0f) }
    var centreY by rememberSaveable { mutableFloatStateOf(0f) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val pixelsPerKilometre = min(viewport.width / 2.45f, viewport.height / 1.95f).coerceAtLeast(1f) * zoom
    val origin = Offset(viewport.width / 2f, viewport.height / 2f) -
        Offset(centreX, centreY) * pixelsPerKilometre
    val markerRadius = with(LocalDensity.current) { 24.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    val projectedLocations = remember(locations) {
        locations.associateWith { cityPoint(it.mapPoint.latitude, it.mapPoint.longitude) }
    }

    Box(
        modifier.clipToBounds().background(Color(0xFFEDE8DC)).onSizeChanged { viewport = it }
            .pointerInput(Unit) {
                detectTransformGestures(panZoomLock = true) { focus, pan, scale, _ ->
                    val oldZoom = zoom
                    zoom = (zoom * scale).coerceIn(1f, 5f)
                    val base = min(size.width / 2.45f, size.height / 1.95f).coerceAtLeast(1f)
                    val fromCentre = focus - Offset(size.width / 2f, size.height / 2f)
                    val shift = fromCentre / (base * oldZoom) - (fromCentre + pan) / (base * zoom)
                    centreX = (centreX + shift.x).coerceIn(-1.1f, 1.1f)
                    centreY = (centreY + shift.y).coerceIn(-1f, 1.2f)
                }
            }
            .pointerInput(projectedLocations, onSelect) {
                detectTapGestures { tap ->
                    val mapScale = min(size.width / 2.45f, size.height / 1.95f).coerceAtLeast(1f) * zoom
                    val mapOrigin = Offset(size.width / 2f, size.height / 2f) - Offset(centreX, centreY) * mapScale
                    val kilometres = (tap - mapOrigin) / mapScale
                    val nearest = projectedLocations.minByOrNull { (_, point) ->
                        (point - kilometres).getDistanceSquared()
                    }
                    if (nearest != null && (nearest.value - kilometres).getDistance() * mapScale <= 24.dp.toPx()) {
                        onSelect(nearest.key)
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            withTransform({
                translate(origin.x, origin.y)
                scale(pixelsPerKilometre, pixelsPerKilometre, pivot = Offset.Zero)
            }) {
                paths.forEach { (kind, path) ->
                    when (kind) {
                        "water" -> drawPath(path, Color(0xFFA8C9CD))
                        "main" -> drawPath(path, Color(0xFFFCF8E8), style = Stroke(
                            width = 3.2.dp.toPx() / pixelsPerKilometre, cap = StrokeCap.Round, join = StrokeJoin.Round
                        ))
                        else -> drawPath(path, Color(0xFFF9F4E9), style = Stroke(
                            width = 1.5.dp.toPx() / pixelsPerKilometre, cap = StrokeCap.Round, join = StrokeJoin.Round
                        ))
                    }
                }
            }
        }
        val riverLabel = cityPoint(45.2488, 19.8578) * pixelsPerKilometre + origin
        Text(
            stringResource(R.string.map_danube),
            Modifier.offset { IntOffset(riverLabel.x.roundToInt(), riverLabel.y.roundToInt()) },
            color = Color(0xFF365F63),
            style = MaterialTheme.typography.labelLarge.copy(fontStyle = FontStyle.Italic)
        )
        projectedLocations.forEach { (location, mapPoint) ->
            val isSelected = location.id == selectedId
            val point = mapPoint * pixelsPerKilometre + origin
            Box(
                Modifier.offset { IntOffset((point.x - markerRadius).roundToInt(), (point.y - markerRadius).roundToInt()) }
                    .zIndex(if (isSelected) 1f else 0f)
                    .size(48.dp)
                    .semantics {
                        contentDescription = location.name
                        selected = isSelected
                        role = Role.Button
                        onClick {
                            onSelect(location)
                            true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(if (isSelected) 23.dp else 18.dp)) {
                    val mid = size.width / 2f
                    val edge = size.width * 0.18f
                    val body = Path().apply {
                        moveTo(mid, size.height * 0.91f)
                        cubicTo(edge, size.height * 0.65f, edge, mid, edge, mid * 0.83f)
                        cubicTo(edge, 0f, size.width - edge, 0f, size.width - edge, mid * 0.83f)
                        cubicTo(size.width - edge, mid, size.width - edge, size.height * 0.65f, mid, size.height * 0.91f)
                        close()
                    }
                    val outline = Color(0xFF6A5646)
                    drawPath(body, if (isSelected) accent else Color(0xFFFFFAF1))
                    drawPath(body, if (isSelected) Color.White else outline, style = Stroke(width = 1.6.dp.toPx()))
                    drawCircle(if (isSelected) Color.White else outline, radius = size.width * 0.105f, center = Offset(mid, mid * 0.84f))
                }
            }
        }
    }
}
