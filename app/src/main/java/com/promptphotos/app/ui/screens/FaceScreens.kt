/*
  FILE OVERVIEW
  Faces screens: the Faces tile on the Smart Categories grid, the Faces screen (turn on, people
  grid, progress) and one person's photos (name, merge, hide, "Not this person"). Round face
  pictures are cut from the photo's thumbnail when shown; no face picture is ever saved.
*/

package com.promptphotos.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.plural
import com.promptphotos.app.faces.FaceBox
import com.promptphotos.app.faces.FacesModel
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.ShareAllButton
import com.promptphotos.app.ui.components.mediaItems
import com.promptphotos.app.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** The model shared by the Faces screens, fed with the main view model's photos. */
@Composable
internal fun facesModel(vm: AppViewModel): FacesModel {
    val m: FacesModel = viewModel()
    LaunchedEffect(vm.photos) { m.setPhotos(vm.photos) }
    return m
}

/** A round picture of one face, cut from the photo's thumbnail (kept only in memory). */
@Composable
fun FaceAvatar(photo: Photo, box: FaceBox, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, photo.media.uri, box) {
        value = withContext(Dispatchers.IO) {
            try {
                val raw = ctx.contentResolver.loadThumbnail(Uri.parse(photo.media.uri), Size(720, 720), null)
                val src = if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() } else raw
                val w = src.width; val h = src.height
                val cx = (box.left + box.right) / 2f * w
                val cy = (box.top + box.bottom) / 2f * h
                // A little room around the face; square, kept inside the photo.
                val side = (max((box.right - box.left) * w, (box.bottom - box.top) * h) * 1.5f).roundToInt().coerceIn(1, minOf(w, h))
                val x = (cx - side / 2f).roundToInt().coerceIn(0, w - side)
                val y = (cy - side / 2f).roundToInt().coerceIn(0, h - side)
                Bitmap.createBitmap(src, x, y, side, side).also { if (it !== src) src.recycle() }
            } catch (_: Throwable) {
                null
            }
        }
    }
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Filled.Face, contentDescription = null, tint = Brand.Muted, modifier = Modifier.size(size / 2))
    }
}

/** The Faces tile at the start of the Smart Photo Categories grid. */
@Composable
fun FacesTile(vm: AppViewModel) {
    val m = facesModel(vm)
    val shown = m.people.filter { !it.hidden }
    val count = if (m.enabled) plural(shown.size, "person", "people") else "Off"
    Surface(
        onClick = { vm.push(Route.Faces) },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.alpha(if (shown.isEmpty()) 0.55f else 1f).testTag("cat_faces")
            .semantics(mergeDescendants = true) { contentDescription = "Faces, $count" },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.3f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (shown.isEmpty()) Icon(Icons.Filled.Face, contentDescription = null, tint = Brand.Muted, modifier = Modifier.size(28.dp))
                else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    shown.take(3).forEach { FaceAvatar(it.cover, it.coverBox, 30.dp) }
                }
            }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Faces", fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2)
                Text(count, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** People found in the photos. */
@Composable
fun FacesScreen(vm: AppViewModel) {
    val m = facesModel(vm)
    var menu by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf(false) }
    var confirmRegroup by remember { mutableStateOf(false) }
    val visible = m.people.filter { showHidden || !it.hidden }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar("Faces", { vm.pop() }, subtitle = if (m.enabled) plural(m.people.count { !it.hidden }, "person", "people") else null) {
                if (m.enabled) Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("facesMenu")) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (m.people.any { it.hidden }) DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide hidden people" else "Show hidden people") },
                            onClick = { menu = false; showHidden = !showHidden },
                        )
                        DropdownMenuItem(text = { Text("Regroup faces") }, onClick = { menu = false; confirmRegroup = true })
                        DropdownMenuItem(text = { Text("Turn off and delete face data") }, onClick = { menu = false; confirmOff = true }, modifier = Modifier.testTag("facesOff"))
                    }
                }
            }
        },
    ) { pad ->
        if (!m.enabled) {
            Column(Modifier.fillMaxSize().padding(pad)) {
                EmptyState(
                    Icons.Filled.Face, "Group photos by face",
                    "Faces are found and grouped on this phone only. Nothing is uploaded. Turn off any time to delete all face data.",
                ) {
                    Button(onClick = { m.turnOn() }, modifier = Modifier.testTag("facesOn")) { Text("Turn on") }
                }
            }
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            modifier = Modifier.fillMaxSize().padding(pad).testTag("facesGrid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (m.running || m.checked < m.images) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (m.running && m.progressTotal > 0) "Finding faces ${"%,d".format(m.progressDone)} of ${"%,d".format(m.progressTotal)}…"
                        else "${"%,d".format(m.checked)} of ${"%,d".format(m.images)} photos checked",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    )
                    if (m.running && m.progressTotal > 0) LinearProgressIndicator(progress = { m.progressDone / m.progressTotal.toFloat() }, modifier = Modifier.fillMaxWidth())
                    else if (m.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            if (m.ready && visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Filled.Face, "No people yet", "People appear here once a face is found in two or more photos.")
            }
            items(visible, key = { it.id }) { p ->
                Column(
                    Modifier.alpha(if (p.hidden) 0.5f else 1f).clickable { vm.push(Route.FacePerson(p.id)) }.testTag("person_${p.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FaceAvatar(p.cover, p.coverBox, 88.dp)
                    Text(
                        p.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(plural(p.photos.size, "photo"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (confirmOff) AlertDialog(
        onDismissRequest = { confirmOff = false },
        title = { Text("Turn off Faces?") },
        text = { Text("All face data and names are deleted from this phone. Your photos are not changed.") },
        confirmButton = { TextButton(onClick = { confirmOff = false; m.turnOffAndDelete() }, modifier = Modifier.testTag("facesOffConfirm")) { Text("Turn off") } },
        dismissButton = { TextButton(onClick = { confirmOff = false }) { Text("Cancel") } },
    )
    if (confirmRegroup) AlertDialog(
        onDismissRequest = { confirmRegroup = false },
        title = { Text("Regroup faces?") },
        text = { Text("Faces are grouped again from scratch. Names and merges are lost.") },
        confirmButton = { TextButton(onClick = { confirmRegroup = false; m.regroup() }) { Text("Regroup") } },
        dismissButton = { TextButton(onClick = { confirmRegroup = false }) { Text("Cancel") } },
    )
}

/** One person's photos. */
@Composable
fun PersonScreen(vm: AppViewModel, id: Long) {
    val m = facesModel(vm)
    val person = m.person(id)
    val items = person?.photos.orEmpty()
    val scope = "person:$id"
    val selecting = vm.isSelecting(scope)
    SelectionBackHandler(vm, scope)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) SelectionTopBar(
                vm, items,
                more = listOf(
                    SelectionAction("Not this person", "notThisPerson") { confirmRemove = true },
                    SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) },
                ),
            ) else BackTopBar(person?.label ?: "Person", { vm.pop() }, subtitle = plural(items.size, "photo")) {
                IconButton(onClick = { renaming = true }, enabled = person != null, modifier = Modifier.testTag("renamePerson")) {
                    Icon(Icons.Filled.Edit, contentDescription = "Name")
                }
                ShareAllButton(items)
                IconButton(onClick = { vm.startSelection(scope) }, enabled = items.isNotEmpty(), modifier = Modifier.testTag("personSelect")) {
                    Icon(Icons.Filled.Checklist, contentDescription = "Select")
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Merge with…") }, onClick = { menu = false; merging = true }, modifier = Modifier.testTag("mergePerson"))
                        if (person != null) DropdownMenuItem(
                            text = { Text(if (person.hidden) "Show person" else "Hide person") },
                            onClick = { menu = false; m.setHidden(id, !person.hidden) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (person != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FaceAvatar(person.cover, person.coverBox, 56.dp)
                    if (person.name.isBlank()) TextButton(onClick = { renaming = true }, modifier = Modifier.padding(start = 8.dp)) { Text("Add name") }
                }
            }
            if (m.ready && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Filled.Face, "No photos", "This person has no photos in the chosen folders.")
            }
            mediaItems(vm, scope, items) { p -> vm.push(openRoute(p, items)) }
        }
    }

    if (renaming && person != null) {
        var text by remember { mutableStateOf(person.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Name") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.testTag("personName")) },
            confirmButton = { TextButton(onClick = { m.rename(id, text); renaming = false }, modifier = Modifier.testTag("savePersonName")) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (merging) {
        val others = m.people.filter { it.id != id }
        AlertDialog(
            onDismissRequest = { merging = false },
            title = { Text("Merge with") },
            text = {
                if (others.isEmpty()) Text("No other people yet.")
                else LazyColumn(Modifier.fillMaxWidth()) {
                    items(others, key = { it.id }) { o ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                merging = false
                                m.merge(id, o.id)
                                vm.replaceTop(Route.FacePerson(o.id))
                            }.padding(vertical = 8.dp).testTag("mergeInto_${o.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FaceAvatar(o.cover, o.coverBox, 40.dp)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(o.label, fontWeight = FontWeight.Medium)
                                Text(plural(o.photos.size, "photo"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { merging = false }) { Text("Cancel") } },
        )
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Not ${person?.label ?: "this person"}?") },
        text = { Text("${plural(vm.selection.size, "photo")} will leave this person. Your photos are not changed.") },
        confirmButton = {
            TextButton(onClick = {
                m.removePhotos(id, vm.selection)
                confirmRemove = false; vm.endSelection()
            }, modifier = Modifier.testTag("notThisPersonConfirm")) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
    )
}
