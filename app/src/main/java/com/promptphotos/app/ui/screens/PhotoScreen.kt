/*
  FILE OVERVIEW
  Full preview of one photo or video with its details: size, date, folder, quality estimate,
  categories, Smart Categories and labels (under a collapsed Details section), text, actions (open in
  gallery, share, add to album, delete), and a full-screen view with zoom.
*/

@file:OptIn(ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.material.icons.outlined.Lock
import com.promptphotos.app.ui.components.ProBadge
import com.promptphotos.app.pro.ProFeature
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.IdUnlock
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
import com.promptphotos.app.ui.components.neighbours
import com.promptphotos.app.ui.components.swipeToNeighbour
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/**
 * Full preview of one photo or video with its details. No ads on this screen.
 * Swipe left or right for the next or previous photo of [list] (the list it was opened from).
 */
@Composable
fun PhotoScreen(vm: AppViewModel, uriString: String, list: List<String> = emptyList()) {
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
    var showDetails by rememberSaveable(uriString) { mutableStateOf(false) }
    var showTools by rememberSaveable(uriString) { mutableStateOf(false) }
    // Next/previous photo for a swipe (locked private photos are skipped).
    val swipeList = remember(list, vm.idUnlocked) { IdLock.swipeable(vm, list, uriString) }
    val near = neighbours(swipeList, uriString)
    var dragX by remember { mutableFloatStateOf(0f) }
    val goTo: (String) -> Unit = { vm.replaceTop(Route.PhotoDetail(it, list)) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar with the favourite button.
        topBar = {
            BackTopBar(p.media.name, { vm.pop() }, subtitle = if (near.index >= 0 && near.size > 1) "${near.index + 1} of ${near.size}" else null) {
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
            Modifier.fillMaxSize().padding(pad)
                .swipeToNeighbour(
                    hasPrevious = near.previous != null, hasNext = near.next != null,
                    onPrevious = { near.previous?.let(goTo) }, onNext = { near.next?.let(goTo) },
                    onDrag = { dragX = it },
                )
                .verticalScroll(rememberScrollState()).padding(16.dp).testTag("photoSwipe"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A screen-sized preview (at most 2048 px), never the full-resolution decode.
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(uri).size(2048).build(),
                contentDescription = p.media.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
                    .graphicsLayer { translationX = dragX * 0.6f }
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { if (p.media.isVideo) vm.push(Route.VideoPlayer(p.media.uri)) else vm.view(p.media.uri, swipeList) }
                    .testTag("photoPreview"),
            )
            if (p.media.isVideo) Button(
                onClick = { vm.push(Route.VideoPlayer(p.media.uri)) },
                modifier = Modifier.fillMaxWidth().testTag("playVideo"),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Play video", modifier = Modifier.padding(start = 8.dp))
            }
            // Details start hidden; tap the header to show them.
            CollapsibleHeader(Icons.Outlined.Info, "Details", "detailsToggle", expanded = showDetails) { showDetails = !showDetails }
            AnimatedVisibility(visible = showDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("photoDetails")) {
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
                        Text("Labels", fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            labels.forEach { (l, c) -> SuggestionChip(onClick = {}, label = { Text("$l ${(c * 100).toInt()}%") }) }
                        }
                    } else if (p.info == null) {
                        Text("Not analysed yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // Tools start hidden too: read text, open, share, add to album, delete.
            CollapsibleHeader(Icons.Outlined.Handyman, "Tools", "toolsToggle", expanded = showTools) { showTools = !showTools }
            AnimatedVisibility(visible = showTools) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("photoTools")) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        // Text (OCR) is read only when asked: for receipts, screenshot types and text search.
                        if (!p.media.isVideo) {
                            val read = p.info?.text?.isNotBlank() == true
                            ToolRow(
                                Icons.Filled.TextFields,
                                if (vm.readingText) "Reading text…" else if (read) "Read text again" else "Read text",
                                "readText", enabled = !vm.readingText,
                                pro = ProFeature.READ_TEXT.isPro, proLocked = ProFeature.READ_TEXT.isPro && !vm.proUnlocked,
                            ) { vm.readText(listOf(p.media.uri)) }
                        }
                        ToolRow(Icons.AutoMirrored.Filled.OpenInNew, "Open in Gallery", "openGallery") {
                            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, p.media.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) {
                                Toast.makeText(ctx, "No gallery app found", Toast.LENGTH_SHORT).show()
                            }
                        }
                        ToolRow(Icons.Filled.Share, "Share", "sharePhoto") {
                            val i = Intent(Intent.ACTION_SEND).setType(p.media.mime).putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(i, "Share"))
                        }
                        ToolRow(Icons.Filled.PhotoAlbum, "Add to album", "addToAlbum") { vm.push(Route.AddToAlbum(setOf(p.media.uri))) }
                        ToolRow(Icons.Outlined.Delete, "Delete", "deleteTool", danger = true) { vm.askDelete(listOf(p.media.uri)) }
                    }
                }
            }
            // The text read from the photo: press and hold to select part of it, or copy it all.
            // ID & Personal Documents photos only open once unlocked (AppRoot); ID numbers found
            // elsewhere stay masked unless ID documents are unlocked.
            p.info?.text?.takeIf { it.isNotBlank() }?.let { text ->
                val sensitive = remember(text) { IdText.isSensitive(text) }
                val shown = if (sensitive && !vm.idUnlocked) IdText.mask(text) else text
                AppCard(modifier = Modifier.testTag("photoText")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Text in photo", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                IdUnlock.copy(ctx, shown, sensitive)
                                Toast.makeText(ctx, "Text copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("copyText"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                    }
                    SelectionContainer { Text(shown, fontSize = 14.sp) }
                }
            }
            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

/** A tappable section header (Details, Tools) with an arrow that turns when it opens. */
@Composable
private fun CollapsibleHeader(icon: ImageVector, title: String, tag: String, expanded: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "${tag}Arrow")
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).testTag(tag),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "Hide ${title.lowercase()}" else "Show ${title.lowercase()}",
                modifier = Modifier.rotate(turn),
            )
        }
    }
}

/** One action in the Tools group: plain icon and label; Delete in red. */
@Composable
private fun ToolRow(
    icon: ImageVector, label: String, tag: String, enabled: Boolean = true, danger: Boolean = false,
    pro: Boolean = false, proLocked: Boolean = false, onClick: () -> Unit,
) {
    val colour = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp).testTag(tag),
    ) {
        Icon(icon, contentDescription = null, tint = if (danger) colour else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = if (enabled && !proLocked) colour else colour.copy(alpha = 0.5f), fontSize = 16.sp)
        if (pro) ProBadge(Modifier.padding(start = 8.dp))
        // After the free trial: a lock, and a tap only opens the Upgrade dialog.
        if (proLocked) {
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.Lock, contentDescription = "Pro", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp))
        }
    }
}
