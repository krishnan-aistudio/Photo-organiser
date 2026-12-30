/*
  FILE OVERVIEW
  The reusable gallery building blocks used by every screen that shows photos or videos: the media
  tile (thumbnail, video length, optional size, selection tick), grid items with consistent
  selection behaviour (long-press starts selecting, tap toggles, selection kept by media URI), the
  selection top bar (count, total size, Select all, Share, Delete, Cancel, more actions), the shared
  delete confirmation dialog, the feedback snackbar and the share helper. Deleting always goes
  through AppViewModel.askDelete -> MediaDeletionManager; no screen deletes on its own.
*/

@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import android.widget.Toast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.ui.theme.Glass
import com.promptphotos.app.ui.theme.LocalGlass
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.data.DeletionText
import com.promptphotos.app.domain.DeleteGuard
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.theme.Brand

/**
 * One photo or video tile. Shows a tick circle while [selecting]; a selected tile gets an accent-coloured frame
 * and a filled tick. Videos show their length; [showSize] adds the file size.
 */
@Composable
fun MediaTile(
    p: Photo,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSize: Boolean = false,
    durationMs: Long = p.media.durationMs,
    px: Int = 320,
    corner: Dp = 8.dp,
) {
    val ctx = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier.clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (selected) 3.dp else 0.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(corner))
            .combinedClickable(
                onClick = onClick, onLongClick = onLongClick,
                onClickLabel = if (selecting) (if (selected) "Deselect" else "Select") else "Open",
                onLongClickLabel = "Select",
            )
            .testTag("tile_${p.media.id}")
            .semantics {
                contentDescription = p.media.name
                if (selecting) stateDescription = if (selected) "Selected" else "Not selected"
            },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(px).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (selected) Box(Modifier.fillMaxSize().background(accent.copy(alpha = 0.18f)))
        if (p.media.isVideo) VideoBadge(durationMs)
        if (showSize) {
            Text(
                formatBytes(p.media.size), color = Color.White, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
                    .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) accent else Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp)
                    .background(if (selected) MaterialTheme.colorScheme.onPrimary else Color(0x33000000), CircleShape),
            )
        }
    }
}

/**
 * Grid items for [items] with the app-wide selection behaviour for screen [scope]:
 * not selecting -> tap opens ([open]), long-press selects; selecting -> tap toggles.
 * Items are keyed by URI so selection and scrolling stay stable in large libraries.
 */
fun LazyGridScope.mediaItems(
    vm: AppViewModel,
    scope: String,
    items: List<Photo>,
    showSize: Boolean = false,
    durationOf: (Photo) -> Long = { it.media.durationMs },
    corner: Dp = 8.dp,
    open: (Photo) -> Unit,
) {
    items(items, key = { it.media.uri }) { p ->
        val selecting = vm.isSelecting(scope)
        val selected = selecting && p.media.uri in vm.selection
        MediaTile(
            p, selected, selecting,
            onClick = { if (selecting) vm.toggle(p.media.uri) else open(p) },
            onLongClick = { if (selecting) vm.toggle(p.media.uri) else vm.startSelection(scope, p.media.uri) },
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            showSize = showSize,
            durationMs = durationOf(p),
            corner = corner,
        )
    }
}

/** Back leaves selection mode for [scope] instead of leaving the screen. */
@Composable
fun SelectionBackHandler(vm: AppViewModel, scope: String) {
    BackHandler(enabled = vm.isSelecting(scope)) { vm.endSelection() }
}

/** A secondary action in the selection bar's overflow menu (e.g. "Add to album"). */
data class SelectionAction(val label: String, val tag: String = "", val pro: Boolean = false, val onClick: () -> Unit)

/**
 * Top bar shown while selecting: Cancel, "N selected" with the total size, Select all (of the
 * current filtered list), Share, Delete, and an overflow menu for [more] actions.
 */
@Composable
fun SelectionTopBar(
    vm: AppViewModel,
    visible: List<Photo>,
    more: List<SelectionAction> = emptyList(),
    share: Boolean = true,
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val chosen = remember(vm.selection, vm.media) { vm.selectedItems() }
    val visibleUris = remember(visible) { visible.map { it.media.uri } }
    val allChosen = visibleUris.isNotEmpty() && vm.selection.containsAll(visibleUris)
    TopAppBar(
        title = {
            Column {
                Text("${chosen.size} selected", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.testTag("selectionCount"))
                Text(
                    if (chosen.isEmpty()) "Tap items to select" else "${DeletionText.mix(chosen)} · ${formatBytes(chosen.sumOf { it.size })}",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = { vm.endSelection() }, modifier = Modifier.testTag("selectionCancel")) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
            }
        },
        actions = {
            IconButton(
                onClick = { if (allChosen) vm.deselect(visibleUris) else vm.select(visibleUris) },
                modifier = Modifier.testTag("selectAll"),
            ) { Icon(Icons.Filled.SelectAll, contentDescription = if (allChosen) "Deselect all" else "Select all ${visibleUris.size}") }
            if (share) IconButton(onClick = { shareMedia(ctx, vm.selection) }, enabled = chosen.isNotEmpty()) {
                Icon(Icons.Filled.Share, contentDescription = "Share")
            }
            IconButton(
                onClick = { vm.askDelete(chosen.map { it.uri }) }, enabled = chosen.isNotEmpty() && !vm.deleting,
                modifier = Modifier.testTag("selectionDelete"),
            ) { Icon(Icons.Filled.Delete, contentDescription = "Delete selected", tint = if (chosen.isNotEmpty()) Brand.Red else MaterialTheme.colorScheme.outline) }
            if (more.isNotEmpty()) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    more.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.label) }, enabled = chosen.isNotEmpty(), trailingIcon = if (a.pro) ({ ProBadge() }) else null,
                            onClick = { menu = false; a.onClick() },
                            modifier = if (a.tag.isNotEmpty()) Modifier.testTag(a.tag) else Modifier,
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    )
}

/**
 * The one delete confirmation dialog, shown for [AppViewModel.deletePrompt] on any screen.
 * One item: file name and type. Several: count, photo/video mix and total size. Explains the
 * recycle bin, that only the copy on this phone is removed, and that Android asks next.
 */
@Composable
fun DeleteMediaDialog(vm: AppViewModel) {
    val uris = vm.deletePrompt ?: return
    val items = remember(uris, vm.media) { vm.itemsFor(uris) }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { vm.dismissDelete(); vm.showFeedback("Already deleted.") }
        return
    }
    val bin = Build.VERSION.SDK_INT >= 30 && vm.useRecycleBin
    val bytes = items.sumOf { it.size }
    val whole = remember(uris, vm.analysis) { DeleteGuard.fullyDeletedGroups(uris.toSet(), vm.analysis.exact + vm.analysis.similar) }
    var ack by remember(uris) { mutableStateOf(false) }
    val single = items.singleOrNull()
    AlertDialog(
        onDismissRequest = { vm.dismissDelete() },
        modifier = Modifier.testTag("deleteDialog"),
        title = {
            Text(
                when {
                    single != null && bin -> "Move this ${if (single.isVideo) "video" else "photo"} to the bin?"
                    single != null -> "Delete this ${if (single.isVideo) "video" else "photo"}?"
                    bin -> "Move ${plural(items.size, "item")} to the bin?"
                    else -> "Delete ${plural(items.size, "item")}?"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (single != null) {
                    Text(single.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("deleteName"))
                    Text(
                        "${if (single.isVideo) "Video" else "Photo"} · ${formatBytes(single.size)}" +
                            (if (single.isVideo && single.durationMs > 0) " · ${formatDuration(single.durationMs)}" else "") + " · ${single.folderLabel}",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text("${DeletionText.mix(items)} · ${formatBytes(bytes)}", fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("deleteSummary"))
                }
                Text(
                    if (bin) "They go to the phone's recycle bin and can be restored for about 30 days (Clean-up → Recycle bin)."
                    else "They are removed from this phone and can't be restored by this app.",
                    fontSize = 14.sp,
                )
                Text(
                    "Only the copy on this phone is affected. Backups in Google Photos or other cloud apps are not deleted by FrameSort; manage those in that app.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Android will ask you to confirm.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (whole.isNotEmpty()) {
                    Banner("In ${plural(whole.size, "group")} of copies every file is selected, so none of them would be kept.", Brand.Red) {
                        Row(Modifier.fillMaxWidth().clickable { ack = !ack }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = ack, onCheckedChange = { ack = it })
                            Text("I understand", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val canDelete = !vm.deleting && (whole.isEmpty() || ack)
            TextButton(
                onClick = { vm.confirmDeletePrompt() }, enabled = canDelete,
                modifier = Modifier.testTag("deleteConfirm"),
            ) {
                Text(
                    if (bin) "Move to bin" else "Delete", fontWeight = FontWeight.Bold,
                    color = if (canDelete) Brand.Red else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                )
            }
        },
        dismissButton = { TextButton(onClick = { vm.dismissDelete() }, modifier = Modifier.testTag("deleteCancel")) { Text("Cancel") } },
    )
}

/** Shows [AppViewModel.feedback] as a snackbar whenever a new message arrives. */
@Composable
fun FeedbackSnackbar(vm: AppViewModel, modifier: Modifier = Modifier) {
    val host = remember { SnackbarHostState() }
    LaunchedEffect(vm.feedbackId) {
        val text = vm.feedback
        if (vm.feedbackId > 0 && text != null) { host.currentSnackbarData?.dismiss(); host.showSnackbar(text) }
    }
    SnackbarHost(host, modifier.testTag("feedback"))
}

/** Opens Android's share sheet for one or more photos and videos. */
fun shareMedia(ctx: Context, uris: Collection<String>) {
    if (uris.isEmpty()) return
    val list = ArrayList(uris.map { Uri.parse(it) })
    val type = when {
        uris.all { it.contains("/video/") } -> "video/*"
        uris.none { it.contains("/video/") } -> "image/*"
        else -> "*/*"
    }
    val i = if (list.size == 1) Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, list.first())
    else Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, list)
    ctx.startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
}

/** Most items handed to the share sheet at once; larger lists would overflow Android's intent limit. */
const val SHARE_LIMIT = 500

/** Top-bar button that shares every photo and video in [items] (an album or a category). */
@Composable
fun ShareAllButton(items: List<Photo>) {
    val ctx = LocalContext.current
    IconButton(
        onClick = { shareAll(ctx, items) },
        enabled = items.isNotEmpty(),
        modifier = Modifier.testTag("shareAll"),
    ) { Icon(Icons.Filled.Share, contentDescription = "Share all") }
}

/** Shares every photo and video in [items], at most [SHARE_LIMIT]. */
fun shareAll(ctx: Context, items: List<Photo>) {
    if (items.isEmpty()) return
    if (items.size > SHARE_LIMIT) Toast.makeText(ctx, "Sharing the first $SHARE_LIMIT", Toast.LENGTH_SHORT).show()
    shareMedia(ctx, items.take(SHARE_LIMIT).map { it.media.uri })
}

/** Small round Share button drawn on an album or category cover, so sharing works straight from the list. */
@Composable
fun TileShareButton(name: String, items: List<Photo>, tag: String, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    val ctx = LocalContext.current
    Box(
        modifier.padding(6.dp).size(32.dp).clip(CircleShape)
            .background(if (LocalGlass.current) Glass.FloatingFill else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
            .clickable(onClickLabel = "Share") { shareAll(ctx, items) }
            .semantics { contentDescription = "Share $name" }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp)) }
}
