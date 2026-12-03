package com.tempusrevolve.app

import android.net.Uri

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun LocationCard(
    location: HistoricLocation,
    onBack: () -> Unit,
    onOpenAr: () -> Unit,
    onOpenViewer: () -> Unit,
    onReport: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val openSource: (String) -> Unit = { url ->
        try {
            uriHandler.openUri(url)
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, R.string.source_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back_to_map)) }
            Text(
                stringResource(R.string.locations_title),
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        HorizontalDivider()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                location.period,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                location.name,
                style = MaterialTheme.typography.displaySmall
            )
            Text(location.localTitle, style = MaterialTheme.typography.titleMedium)
            val photos = location.images.filter { it.bundled != null }
            if (photos.isNotEmpty()) LocationPhotoGallery(photos, openSource)
            Text(location.mapLabel, style = MaterialTheme.typography.bodyMedium)
            location.mapNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            location.mapPoint.attribution?.let { attribution ->
                SourceLink(attribution) { openSource(location.mapPoint.source) }
            }
            Text(location.summary, style = MaterialTheme.typography.bodyLarge)
            Text(location.fact, style = MaterialTheme.typography.bodyMedium)
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (location.reconstruction != null) {
                        Text(stringResource(R.string.model_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(location.reconstruction.notes), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(stringResource(R.string.model_unavailable), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            val references = location.images.filter { it.bundled == null }
            if (references.isNotEmpty()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.archive_links_title), style = MaterialTheme.typography.titleLarge)
                    references.forEach { image ->
                        SourceLink(image.label) { openSource(image.source) }
                    }
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sources_title), style = MaterialTheme.typography.titleLarge)
                location.sources.forEachIndexed { index, url ->
                    val host = Uri.parse(url).host.orEmpty().removePrefix("www.")
                    SourceLink(stringResource(R.string.source_link_label, index + 1, host)) { openSource(url) }
                }
            }
            if (location.hasAr) TextButton(onClick = onReport) { Text(stringResource(R.string.ar_report)) }
        }
        if (location.reconstruction != null) {
            HorizontalDivider()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (location.hasAr) {
                    ArchiveAction(stringResource(R.string.open_ar), onOpenAr, Modifier.fillMaxWidth())
                }
                ArchiveAction(
                    stringResource(R.string.open_viewer), onOpenViewer, Modifier.fillMaxWidth(), secondary = location.hasAr
                )
            }
        }
    }
}

@Composable
private fun SourceLink(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
        Text("↗", color = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider()
}

@Composable
private fun LocationPhotoGallery(photos: List<ArchiveImage>, openSource: (String) -> Unit) {
    val pager = rememberPagerState { photos.size }
    val scope = rememberCoroutineScope()
    val selected = photos[pager.settledPage]
    Column(Modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.62f)
                .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.onSurface)
        ) { page ->
            val photo = photos[page]
            val bundled = requireNotNull(photo.bundled)
            Image(
                painter = painterResource(bundled.image),
                contentDescription = photo.label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { openSource(selected.source) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(requireNotNull(selected.bundled).credit))
            }
            if (photos.size > 1) {
                val nextLabel = stringResource(R.string.next_archive_photo, pager.settledPage + 1, photos.size)
                IconButton(
                    modifier = Modifier.semantics { contentDescription = nextLabel },
                    onClick = {
                        scope.launch { pager.animateScrollToPage((pager.settledPage + 1) % photos.size) }
                    }
                ) { Text("→", style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
}
