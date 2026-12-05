package com.tempusrevolve.app

import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun LocationCard(
    location: HistoricLocation,
    site: HistoricalSite?,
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
        ArchiveTopBar(stringResource(R.string.locations_title), stringResource(R.string.back_to_map), onBack)
        HorizontalDivider()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.place_period_city, location.period),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                location.name,
                modifier = Modifier.widthIn(max = 300.dp).semantics { heading() },
                style = MaterialTheme.typography.displaySmall
            )
            val photos = location.images.filter { it.bundled != null || it.date != null }
            if (photos.isNotEmpty()) LocationPhotoGallery(photos, openSource)
            Text(location.summary, style = MaterialTheme.typography.bodyLarge)
            Column {
                LocationDetails(stringResource(R.string.viewpoint_title), R.drawable.archive_pin) {
                    if (site == null) {
                        Text(stringResource(R.string.viewpoint_pending), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        SourceLink(stringResource(R.string.viewpoint_open)) {
                            val lat = site.viewLatitude
                            val lon = site.viewLongitude
                            openSource("https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=19/$lat/$lon")
                        }
                    }
                    Text(location.mapLabel, style = MaterialTheme.typography.bodyMedium)
                    location.mapNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    location.mapPoint.attribution?.let { attribution ->
                        SourceLink(attribution) { openSource(location.mapPoint.source) }
                    }
                }
                LocationDetails(stringResource(R.string.place_history_sources)) {
                    Text(location.localTitle, style = MaterialTheme.typography.titleMedium)
                    Text(location.fact, style = MaterialTheme.typography.bodyMedium)
                    if (location.reconstruction != null) {
                        Text(stringResource(R.string.model_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(location.reconstruction.notes), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(stringResource(R.string.model_unavailable), style = MaterialTheme.typography.bodyMedium)
                    }
                    val references = location.images.filter { it.bundled == null && it.date == null }
                    if (references.isNotEmpty()) {
                        Text(stringResource(R.string.archive_links_title), style = MaterialTheme.typography.titleMedium)
                        references.forEach { image -> SourceLink(image.label) { openSource(image.source) } }
                    }
                    Text(stringResource(R.string.sources_title), style = MaterialTheme.typography.titleMedium)
                    location.sources.forEachIndexed { index, url ->
                        val host = Uri.parse(url).host.orEmpty().removePrefix("www.")
                        SourceLink(stringResource(R.string.source_link_label, index + 1, host)) { openSource(url) }
                    }
                    if (location.reconstruction != null) {
                        TextButton(onClick = onReport) { Text(stringResource(R.string.ar_report)) }
                    }
                }
                HorizontalDivider()
            }
        }
        if (location.reconstruction != null) {
            HorizontalDivider()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ArchiveAction(stringResource(R.string.open_ar_on_site), onOpenAr, Modifier.fillMaxWidth(), icon = R.drawable.archive_orbit)
                ArchiveAction(
                    stringResource(R.string.open_viewer), onOpenViewer, Modifier.fillMaxWidth(), secondary = true,
                    icon = R.drawable.archive_cube
                )
            }
        }
    }
}

@Composable
private fun LocationDetails(
    title: String,
    @DrawableRes icon: Int? = null,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val state = stringResource(if (expanded) R.string.details_expanded else R.string.details_collapsed)
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
            .semantics { stateDescription = state }.heightIn(min = 48.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(painterResource(R.drawable.archive_next), null, Modifier.size(18.dp).rotate(if (expanded) 90f else 0f))
    }
    if (expanded) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun SourceLink(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 12.dp),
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
            modifier = Modifier.fillMaxWidth().aspectRatio(1.7f)
                .clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.onSurface)
        ) { page ->
            val photo = photos[page]
            val bundled = photo.bundled
            if (bundled != null) {
                ArchivePhoto(bundled, photo.label, Modifier.fillMaxSize(), ContentScale.Fit)
            } else {
                Box(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ArchiveAction(stringResource(R.string.photo_open_in_archive), { openSource(photo.source) }, secondary = true)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable { openSource(selected.source) }
                    .heightIn(min = 48.dp).padding(end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(selected.label, style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(
                        R.string.photo_credit_link,
                        listOfNotNull(selected.credit, selected.date, selected.license).joinToString(" · ")
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    textDecoration = TextDecoration.Underline
                )
            }
            if (photos.size > 1) {
                val previousLabel = stringResource(R.string.previous_archive_photo, pager.settledPage + 1, photos.size)
                val nextLabel = stringResource(R.string.next_archive_photo, pager.settledPage + 1, photos.size)
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = {
                        scope.launch { pager.animateScrollToPage((pager.settledPage + photos.size - 1) % photos.size) }
                    }
                ) {
                    Icon(painterResource(R.drawable.archive_next), previousLabel, Modifier.size(16.dp).rotate(180f))
                }
                Text(stringResource(R.string.photo_count, pager.settledPage + 1, photos.size), style = MaterialTheme.typography.labelSmall)
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = {
                        scope.launch { pager.animateScrollToPage((pager.settledPage + 1) % photos.size) }
                    }
                ) {
                    Icon(painterResource(R.drawable.archive_next), nextLabel, Modifier.size(16.dp))
                }
            }
        }
    }
}
