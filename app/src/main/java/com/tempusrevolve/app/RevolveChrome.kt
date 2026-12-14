package com.tempusrevolve.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun RevolveChrome(
    location: HistoricLocation,
    title: String,
    instruction: String,
    onBack: () -> Unit,
    onOpenViewer: () -> Unit,
    confirmed: Boolean = false,
    warning: Boolean = false,
    aiming: Boolean = false,
    guidance: RevolveGuidance? = null,
    showModel: Boolean = true,
    onComparison: ((Boolean) -> Unit)? = null,
    onReport: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null
) {
    val paper = MaterialTheme.colorScheme.surface
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
        if (aiming) RevolveAim(Modifier.align(Alignment.Center))
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(shape = MaterialTheme.shapes.small, color = ArchiveCamera, contentColor = paper) {
                IconButton(onBack, Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.archive_back), stringResource(R.string.back_to_card))
                }
            }
            Surface(
                modifier = Modifier.weight(1f, fill = false),
                shape = MaterialTheme.shapes.small, color = ArchiveCamera, contentColor = paper
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(location.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                    Text(location.period, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = maxHeight * 0.68f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (guidance != null) RevolveDirection(guidance)
            Surface(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                shape = MaterialTheme.shapes.medium,
                color = if (warning) MaterialTheme.colorScheme.errorContainer else paper
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val statusColor = when {
                            confirmed -> ArchivePositive
                            warning -> MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Icon(
                            painterResource(if (confirmed) R.drawable.archive_check else R.drawable.archive_status),
                            null, Modifier.size(18.dp), tint = statusColor
                        )
                        Text(title, style = MaterialTheme.typography.titleMedium, color = statusColor)
                    }
                    Text(
                        instruction, style = MaterialTheme.typography.bodyMedium,
                        color = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onComparison != null) RevolveComparison(showModel, onComparison)
            if (actions != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = paper
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
                }
            }
            Button(
                onClick = onOpenViewer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = ArchiveCamera, contentColor = paper),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                ArchiveActionLabel(stringResource(R.string.open_viewer), R.drawable.archive_cube)
            }
            if (onReport != null) {
                Surface(shape = MaterialTheme.shapes.small, color = ArchiveCamera, contentColor = paper) {
                    TextButton(onClick = onReport) { Text(stringResource(R.string.ar_report), color = paper) }
                }
            }
        }
    }
}

@Composable
private fun RevolveDirection(guidance: RevolveGuidance) {
    val text = when (guidance) {
        is RevolveGuidance.Walk -> stringResource(
            if (guidance.towardViewpoint) R.string.geo_walk_to_viewpoint else R.string.geo_walk_to_target,
            guidance.distanceMetres
        )
        is RevolveGuidance.Aim -> stringResource(
            when (guidance.turn) {
                CameraTurn.Left -> R.string.geo_camera_left
                CameraTurn.Right -> R.string.geo_camera_right
                CameraTurn.Up -> R.string.geo_camera_up
                CameraTurn.Down -> R.string.geo_camera_down
                CameraTurn.Around -> R.string.geo_camera_around
            }
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = ArchiveCamera,
        contentColor = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val angle = guidance.arrowDegrees
            Icon(
                painterResource(if (angle == null) R.drawable.archive_pin else R.drawable.archive_direction),
                null,
                Modifier.size(36.dp).rotate(angle?.toFloat() ?: 0f)
            )
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun RevolveComparison(showModel: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ArchiveCamera,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Row(Modifier.selectableGroup().padding(4.dp)) {
            for (show in listOf(false, true)) {
                val selected = showModel == show
                Surface(
                    modifier = Modifier.weight(if (show) 1.3f else 1f),
                    color = if (selected) colors.surface else ArchiveCamera,
                    contentColor = if (selected) colors.onSurface else colors.surface,
                    shape = MaterialTheme.shapes.small
                ) {
                    Box(
                        Modifier.selectable(selected, role = Role.Tab, onClick = { onSelect(show) })
                            .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(if (show) R.string.reconstruction_view else R.string.modern_view),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RevolveAim(modifier: Modifier) {
    Canvas(modifier.widthIn(max = 210.dp).fillMaxWidth(0.58f).aspectRatio(1.25f)) {
        val arm = 20.dp.toPx()
        val stroke = 2.dp.toPx()
        for (x in listOf(0f, size.width)) {
            for (y in listOf(0f, size.height)) {
                val corner = Offset(x, y)
                val horizontal = Offset(x + if (x == 0f) arm else -arm, y)
                val vertical = Offset(x, y + if (y == 0f) arm else -arm)
                drawLine(ArchiveCamera, corner, horizontal, stroke * 2, StrokeCap.Round)
                drawLine(ArchiveCamera, corner, vertical, stroke * 2, StrokeCap.Round)
                drawLine(Color.White, corner, horizontal, stroke, StrokeCap.Round)
                drawLine(Color.White, corner, vertical, stroke, StrokeCap.Round)
            }
        }
    }
}
