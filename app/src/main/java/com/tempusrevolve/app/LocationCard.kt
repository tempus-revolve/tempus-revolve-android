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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun LocationCard(
    location: HistoricLocation,
    onBack: () -> Unit,
    onOpenAr: () -> Unit,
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
                stringResource(R.string.app_name),
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        HorizontalDivider()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                location.period,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                location.name,
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Serif, lineHeight = 40.sp)
            )
            Text(location.localTitle, style = MaterialTheme.typography.titleMedium)
            Text(location.mapLabel, style = MaterialTheme.typography.bodyMedium)
            location.mapNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            location.mapPoint.attribution?.let { attribution ->
                SourceLink(attribution) { openSource(location.mapPoint.source) }
            }
            val photos = location.images.filter { it.bundled != null }
            if (photos.isNotEmpty()) LocationPhotoGallery(photos, openSource)
            Text(location.summary, style = MaterialTheme.typography.bodyLarge)
            Text(location.fact, style = MaterialTheme.typography.bodyMedium)
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (location.hasAr) {
                        Text(stringResource(R.string.model_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.model_notes), style = MaterialTheme.typography.bodyMedium)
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
        if (location.hasAr) {
            HorizontalDivider()
            Button(onClick = onOpenAr, modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp)) {
                Text(stringResource(R.string.open_ar), Modifier.padding(vertical = 4.dp))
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
        TextButton(onClick = { openSource(selected.source) }) {
            Text(stringResource(requireNotNull(selected.bundled).credit))
        }
    }
}
