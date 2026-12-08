@file:OptIn(ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Full preview of one photo or video with its details. No ads on this screen. */
@Composable
fun PhotoScreen(vm: AppViewModel, uriString: String) {
    val p = remember(uriString, vm.media, vm.analysis) { vm.photoByUri(uriString) }
    if (p == null) {
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    val ctx = LocalContext.current
    val uri = Uri.parse(p.media.uri)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(p.media.name, { vm.pop() }) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A screen-sized preview (at most 2048 px), never the full-resolution decode.
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(uri).size(2048).build(),
                contentDescription = p.media.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(16.dp)),
            )
            AppCard {
                Text(formatBytes(p.media.size) + if (p.media.width > 0) " · ${p.media.width} × ${p.media.height}" else "", fontWeight = FontWeight.Bold)
                if (p.media.isVideo && p.media.durationMs > 0) Text("Length ${formatDuration(p.media.durationMs)}")
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.media.dateTaken)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Folder: ${p.media.folderLabel}/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ImageQuality.classify(p.info?.sharpness)?.let { s ->
                    Text("Sharpness (estimate): ${s.label}", color = if (s.label == "Clear") Brand.Green else Brand.Amber, fontSize = 14.sp)
                }
            }
            val labels = p.info?.labels.orEmpty()
            if (labels.isNotEmpty()) {
                Text("On-device labels", fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEach { (l, c) -> SuggestionChip(onClick = {}, label = { Text("$l ${(c * 100).toInt()}%") }) }
                }
            } else if (p.info == null) {
                Text("Not analysed yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.info?.text?.takeIf { it.isNotBlank() }?.let {
                Text("Text in photo", fontWeight = FontWeight.Bold)
                Text(it, fontSize = 14.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, p.media.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) {
                        Toast.makeText(ctx, "No gallery app found", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Open in Gallery") }
                OutlinedButton(onClick = {
                    val i = Intent(Intent.ACTION_SEND).setType(p.media.mime).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(i, "Share"))
                }) { Text("Share") }
                OutlinedButton(onClick = { vm.push(Route.AddToAlbum(setOf(p.media.uri))) }) { Text("Add to album") }
                OutlinedButton(onClick = {
                    vm.clearSelection()
                    vm.toggle(p.media.uri)
                    vm.reviewSelection()
                }) { Text("Delete…", color = MaterialTheme.colorScheme.error) }
            }
            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}
