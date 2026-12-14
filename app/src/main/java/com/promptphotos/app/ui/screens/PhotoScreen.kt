/*
  FILE OVERVIEW
  Full preview of one photo or video with its details: size, date, folder, quality estimate,
  categories, Smart Categories, document details, labels and text, and actions (open in gallery,
  share, add to album, delete).
*/

@file:OptIn(ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.ui.Alignment
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.TextFields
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.Exposure
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.Sharpness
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
        // The photo no longer exists: go back.
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    val ctx = LocalContext.current
    val uri = Uri.parse(p.media.uri)
    // Remembered for "Recently viewed" (only views inside this app can be known).
    // Remember the view for "Recently Viewed".
    LaunchedEffect(uriString) { vm.recordView(uriString) }
    val fav = vm.isFavourite(p)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar with the favourite button.
        topBar = {
            BackTopBar(p.media.name, { vm.pop() }) {
                IconButton(onClick = { vm.askDelete(listOf(p.media.uri)) }, modifier = Modifier.testTag("photoDelete")) {
                    Icon(Icons.Filled.Delete, contentDescription = if (p.media.isVideo) "Delete video" else "Delete photo")
                }
                IconButton(
                    onClick = { vm.toggleFavourite(p.media.uri) },
                    enabled = !p.media.isFavorite,
                    modifier = Modifier.testTag("favourite"),
                ) {
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (fav) "Remove from favourites" else "Add to favourites",
                        tint = if (fav) Brand.Red else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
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
            if (p.media.isVideo) Button(
                onClick = { vm.push(Route.VideoPlayer(p.media.uri)) },
                modifier = Modifier.fillMaxWidth().testTag("playVideo"),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Play video", modifier = Modifier.padding(start = 8.dp))
            }
            AppCard {
                Text(formatBytes(p.media.size) + if (p.media.width > 0) " · ${p.media.width} × ${p.media.height}" else "", fontWeight = FontWeight.Bold)
                if (p.media.isVideo && p.media.durationMs > 0) Text("Length ${formatDuration(p.media.durationMs)}")
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.media.dateTaken)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Folder: ${p.media.folderLabel}/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Pages and screenshots are meant to be bright and flat, so a photo-quality score would mislead.
                val textual = p.inCategory(Category.DOCUMENTS) || p.inCategory(Category.RECEIPTS) || p.inCategory(Category.SCREENSHOTS)
                p.quality?.takeUnless { textual }?.let { q ->
                    Text(
                        "Quality estimate ${q.score}/100 · ${q.sharpness?.label ?: "sharpness not measured"}" + (q.exposure?.let { " · ${it.label.lowercase()}" } ?: ""),
                        color = if (q.sharpness == Sharpness.CLEAR && q.exposure != Exposure.DARK && q.exposure != Exposure.BRIGHT) Brand.Green else Brand.Amber,
                        fontSize = 14.sp,
                    )
                } ?: ImageQuality.classify(p.info?.sharpness)?.takeUnless { textual }?.let { s ->
                    Text("Sharpness (estimate): ${s.label}", color = if (s.label == "Clear") Brand.Green else Brand.Amber, fontSize = 14.sp)
                }
                if (p.media.isFavorite) Text("Favourite in your gallery app", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CategoriesSection(vm, p)
            SmartCategorySection(vm, p)
            val labels = p.info?.labels.orEmpty()
            if (labels.isNotEmpty()) {
                Text("On-device labels (with confidence)", fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEach { (l, c) -> SuggestionChip(onClick = {}, label = { Text("$l ${(c * 100).toInt()}%") }) }
                }
            } else if (p.info == null) {
                Text("Not analysed yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // The text read from the photo: press and hold to select part of it, or copy it all.
            p.info?.text?.takeIf { it.isNotBlank() }?.let { text ->
                val clipboard = LocalClipboardManager.current
                AppCard(modifier = Modifier.testTag("photoText")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Text in photo", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(text))
                                Toast.makeText(ctx, "Text copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("copyText"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                    }
                    SelectionContainer { Text(text, fontSize = 14.sp) }
                }
            }
            // Text (OCR) is read only when asked: for receipts, screenshot types and text search.
            if (!p.media.isVideo) {
                val read = p.info?.text?.isNotBlank() == true
                OutlinedButton(
                    onClick = { vm.readText(listOf(p.media.uri)) },
                    enabled = !vm.readingText,
                    modifier = Modifier.testTag("readText"),
                ) {
                    Icon(Icons.Filled.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (vm.readingText) "Reading text…" else if (read) "Read text again" else "Read text in this photo")
                }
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
                OutlinedButton(onClick = { vm.askDelete(listOf(p.media.uri)) }) { Text("Delete…", color = MaterialTheme.colorScheme.error) }
            }
            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}
