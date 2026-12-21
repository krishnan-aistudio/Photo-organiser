/*
  FILE OVERVIEW
  Album screens: the Albums tab of the bottom bar (a link to the Gallery; two sections: phone
  folders such as Camera, Screenshots, WhatsApp and Downloads, then Smart Categories; your own
  albums after them once you have any; all as compact tiles with photo and video counts), one album's
  photos and videos with sorting and the app-wide selection (select, share, delete, remove from
  album), picking photos for an album, adding photos to an album, and "Organise with a prompt".
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.promptphotos.app.domain.DeviceAlbums
import com.promptphotos.app.ui.components.ProFeature
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.ShareAllButton
import com.promptphotos.app.ui.components.TileShareButton
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.MoreVert
import com.promptphotos.app.ui.components.SettingsAction
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.RoundButton
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.mediaItems
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AlbumRef
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.ads.BannerAd
import com.promptphotos.app.domain.Album
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.AlbumSort
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SelectableThumb
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand

// ------------------------------------------------------------------ Albums screen

/** The Albums tab: a link to all media, then phone folders, your albums and smart albums as small tiles. */
@Composable
fun AlbumsTab(vm: AppViewModel) {
    var creating by remember { mutableStateOf(false) }
    var allFolders by rememberSaveable { mutableStateOf(false) }
    val notScanned = vm.photos.isNotEmpty() && vm.photos.none { it.info != null }
    val folders = remember(vm.photos) { DeviceAlbums.build(vm.photos) }
    val byUri = remember(vm.photos) { vm.photos.associateBy { it.media.uri } }
    val smart = smartModel(vm)
    /** Photo Smart Categories that have photos, A to Z (the model keeps them sorted). */
    val cats = smart.categories.filter { it.isTop && it.enabled && !it.isVideo && (smart.groups[it.key]?.items?.size ?: 0) > 0 }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Large title with "New album" and Settings buttons.
        topBar = {
            LargeTitleHeader("Albums") {
                RoundButton(Icons.Filled.Add, "New album", "newAlbum") { creating = true }
                SettingsAction(vm)
            }
        },
    ) { pad ->
      BoxWithConstraints(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
        val cols = SmartGridLayout.columns((maxWidth - 32.dp).value)
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize().testTag("albumsGrid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = FloatingBarSpace + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlbumLink(Icons.Filled.PhotoLibrary, Brand.Cyan, "All media", "Photos and videos", "galleryEntry") { vm.push(Route.Gallery(0)) }
                }
            }

            // ---- folders on the phone
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle("On this phone") {
                    if (folders.size > cols * 2) TextButton(onClick = { allFolders = !allFolders }, modifier = Modifier.testTag("foldersAll")) {
                        Text(if (allFolders) "Show less" else "View all ${folders.size}")
                    }
                }
            }
            if (folders.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (vm.loading) "Reading your library…" else "No photos or videos in the chosen folders.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(if (allFolders) folders else folders.take(cols * 2), key = { "dev_" + it.key }) { f ->
                CompactAlbumTile(f.name, countLabel(f.photos, f.videos), f.items.firstOrNull(), "album_${f.key}", share = f.items) {
                    vm.push(Route.AlbumDetail(AlbumRef.Folder(f.key)))
                }
            }

            // ---- Smart Categories (the same ones as in Organise), A to Z, only those with photos
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle("Smart categories", pro = ProFeature.SMART_CATEGORIES.isPro) {
                    TextButton(onClick = { vm.push(Route.SmartCategories) }, modifier = Modifier.testTag("smartCatsAll")) {
                        Text(if (cats.size > cols * 3) "View all ${cats.size}" else "Open")
                    }
                }
            }
            if (notScanned) item(span = { GridItemSpan(maxLineSpan) }) {
                Banner("Scan photos to fill smart categories.", Brand.Blue)
            } else if (cats.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Categories fill in after the photo scan.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(cats.take(cols * 3), key = { "cat_" + it.key }) { c ->
                val list = smart.groups[c.key]?.items.orEmpty()
                // Locked categories (ID, Medical...) show no photo until unlocked.
                val hidden = !vm.idUnlocked && vm.lockedCategories.any { c.key == it || c.key.startsWith("$it.") }
                CompactAlbumTile(c.name, plural(list.size, "photo"), if (hidden) null else list.firstOrNull(), "albumcat_${c.key}", share = if (hidden) emptyList() else list) {
                    vm.push(Route.SmartCategoryDetail(c.key))
                }
            }

            // ---- your own albums (only once you have made one; + at the top makes one)
            if (vm.albums.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("My Albums") }
            items(vm.albums, key = { "user_" + it.id }) { al ->
                val members = vm.albumLinks[al.id].orEmpty().mapNotNull { byUri[it] }
                val v = members.count { it.media.isVideo }
                CompactAlbumTile(al.name, countLabel(members.size - v, v), members.maxByOrNull { it.media.dateTaken }, "user_${al.id}", share = members) {
                    vm.push(Route.AlbumDetail(AlbumRef.User(al.id)))
                }
            }
            // Ad banner (only after consent).
            item(span = { GridItemSpan(maxLineSpan) }) { BannerAd() }
        }
      }
    }
    if (creating) NameDialog("New album", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        vm.newAlbum(name)
    }
}

/** "3 photos · 1 video" style count. */
fun countLabel(photos: Int, videos: Int): String = when {
    videos == 0 -> plural(photos, "photo")
    photos == 0 -> plural(videos, "video")
    else -> "${"%,d".format(photos)} · ${plural(videos, "video")}"
}

/** A compact link row (icon, title, one line) used at the top of the Albums screen. */
@Composable
private fun AlbumLink(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, sub: String, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, 36.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Compact album tile: square cover (or icon), name and photo/video counts. */
@Composable
fun CompactAlbumTile(name: String, detail: String, cover: Photo?, tag: String, share: List<Photo> = emptyList(), onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag(tag).semantics(mergeDescendants = true) { contentDescription = "$name, $detail" },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (cover != null) Thumb(cover, Modifier.fillMaxSize(), px = 240)
                else Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(28.dp))
                TileShareButton(name, share, "share_$tag", Modifier.align(Alignment.BottomEnd))
            }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(name, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Album card: cover thumbnail, name, item count and total size. */
@Composable
fun AlbumTile(name: String, count: Int, cover: Photo?, modifier: Modifier, bytes: Long = 0L, onClick: () -> Unit) {
    AppCard(modifier, onClick = onClick, padding = 0.dp) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (cover != null) Thumb(cover, Modifier.fillMaxSize(), px = 400)
            else Icon(
                Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.align(Alignment.Center).size(36.dp),
            )
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "%,d".format(count) + if (bytes > 0) " · ${formatBytes(bytes)}" else "",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
    }
}

/** Small dialog asking for an album name (create / rename). */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    // Standard Material dialog.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(60) }, singleLine = true,
                placeholder = { Text("Album name") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ Album detail

/**
 * Shows one album (smart, phone folder or your own) with sorting and the app-wide selection:
 * long-press to select, then Select all, Share, Delete, Add to album, and for your albums
 * Remove from album (the files stay). Your albums can also add photos, be renamed or deleted.
 */
@Composable
fun AlbumDetailScreen(vm: AppViewModel, ref: AlbumRef) {
    val natural = (ref as? AlbumRef.Smart)?.let { SmartAlbums.byKey(it.key)?.naturalOrder } == true
    // null = the album's own order (e.g. most recently viewed first); otherwise the user's choice.
    var sort by remember { mutableStateOf<AlbumSort?>(if (natural) null else AlbumSort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    var albumMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Chip picked inside a smart album that has sub-albums (Screenshots: Payments, Chats...); null = All.
    var sub by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = "album:" + when (ref) { is AlbumRef.Smart -> "s:${ref.key}"; is AlbumRef.User -> "u:${ref.id}"; is AlbumRef.Folder -> "f:${ref.key}" }

    val (title, _, raw) = when (ref) {
        is AlbumRef.Smart -> {
            val sa = SmartAlbums.byKey(ref.key)
            Triple(sa?.name ?: "Album", sa?.description ?: "", vm.smartItems(sub ?: ref.key))
        }
        is AlbumRef.User -> {
            val al = vm.albums.firstOrNull { it.id == ref.id }
            Triple(al?.name ?: "Album", "My album", remember(vm.albumLinks, vm.media) { vm.userItems(ref.id) })
        }
        is AlbumRef.Folder -> {
            val list = remember(vm.photos, ref.key) { DeviceAlbums.items(ref.key, vm.photos) }
            Triple(
                remember(vm.photos, ref.key) { DeviceAlbums.name(ref.key, vm.photos) },
                list.firstOrNull()?.media?.folderLabel?.let { "Folder on your phone: $it/" } ?: "Folder on your phone.",
                list,
            )
        }
    }
    val items = remember(raw, sort) { sort?.apply(raw) ?: raw }
    val user = ref as? AlbumRef.User
    val selecting = vm.isSelecting(scope)
    SelectionBackHandler(vm, scope)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title, sort menu, select, and for your albums: add, rename, delete.
        topBar = {
            if (selecting) SelectionTopBar(
                vm, items,
                more = buildList {
                    if (user != null) add(SelectionAction("Remove from album", "sel_removeFromAlbum") {
                        vm.removeFromAlbum(user.id, vm.selection); vm.showFeedback("Removed ${plural(vm.selection.size, "item")} from the album. The files stay on your phone."); vm.endSelection()
                    })
                    add(SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) })
                },
            ) else BackTopBar(title, { vm.pop() }, subtitle = plural(items.size, "item") + " · " + formatBytes(items.sumOf { it.media.size })) {
                Box {
                    IconButton(onClick = { sortMenu = true }, modifier = Modifier.testTag("sort")) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort: ${sort?.label ?: "album order"}")
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        if (natural) DropdownMenuItem(text = { Text("Album order") }, onClick = { sort = null; sortMenu = false })
                        AlbumSort.entries.forEach { o ->
                            DropdownMenuItem(text = { Text(o.label + if (o == sort) " ✓" else "") }, onClick = { sort = o; sortMenu = false })
                        }
                    }
                }
                ShareAllButton(items)
                IconButton(onClick = { vm.startSelection(scope) }, enabled = items.isNotEmpty(), modifier = Modifier.testTag("albumSelect")) {
                    Icon(Icons.Filled.Checklist, contentDescription = "Select")
                }
                if (user != null) {
                    IconButton(onClick = { vm.push(Route.PickPhotos(user.id)) }) { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Add photos") }
                    // Rename and delete sit in a menu to leave room for Settings.
                    Box {
                        IconButton(onClick = { albumMenu = true }, modifier = Modifier.testTag("albumMenu")) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = albumMenu, onDismissRequest = { albumMenu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { albumMenu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Delete album") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { albumMenu = false; confirmDelete = true })
                        }
                    }
                }
                SettingsAction(vm)
                Spacer(Modifier.width(8.dp))
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad).testTag("albumGrid"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = FloatingBarSpace + 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val subs = (ref as? AlbumRef.Smart)?.let { r -> SmartAlbums.children(r.key).filter { vm.smartItems(it.key).isNotEmpty() } }.orEmpty()
            if (subs.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    item { FilterChip(selected = sub == null, onClick = { sub = null }, label = { Text("All") }, modifier = Modifier.testTag("sub_all")) }
                    items(subs, key = { it.key }) { c ->
                        FilterChip(
                            selected = sub == c.key, onClick = { sub = if (sub == c.key) null else c.key },
                            label = { Text("${c.chip} ${vm.smartItems(c.key).size}") }, modifier = Modifier.testTag("sub_${c.key}"),
                        )
                    }
                }
            }
            sort?.let { s ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Sorted: ${s.label.lowercase()}",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        Icons.Filled.PhotoLibrary, "Nothing here yet",
                        if (user != null) "Tap + to add photos." else "Nothing here yet.",
                    )
                }
            }
            mediaItems(vm, scope, items) { p -> vm.push(openRoute(p, items)) }
        }
    }

    if (renaming && user != null) NameDialog("Rename album", title, "Save", onDismiss = { renaming = false }) {
        renaming = false
        vm.renameAlbum(user.id, it)
    }
    if (confirmDelete && user != null) {
        // Confirm deleting the album (photos stay).
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete album \"$title\"?") },
            text = { Text("Only the album is removed. The photos stay on your phone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteAlbum(user.id); vm.pop() }) { Text("Delete album") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Choose photos to add to one of your albums. */
@Composable
fun PickPhotosScreen(vm: AppViewModel, albumId: Long) {
    val already = remember(vm.albumLinks) { vm.albumLinks[albumId].orEmpty().toSet() }
    val all = remember(vm.photos) { vm.photos.sortedByDescending { it.media.dateTaken } }
    var picked by remember { mutableStateOf(setOf<String>()) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Shows how many photos are picked.
        topBar = { BackTopBar("Add photos", { vm.pop() }, subtitle = "${picked.size} selected") },
        // "Add N photos" button.
        bottomBar = {
            if (picked.isNotEmpty()) {
                Surface(shadowElevation = 8.dp) {
                    Button(
                        onClick = { vm.addToAlbumAsync(albumId, picked) { vm.pop() } },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                    ) { Text("Add ${plural(picked.size, "photo")}") }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(all, key = { it.media.uri }) { p ->
                val inAlbum = p.media.uri in already
                SelectableThumb(
                    p, inAlbum || p.media.uri in picked, Modifier.aspectRatio(1f),
                    badge = if (inAlbum) "Added" else null,
                    onToggle = { if (!inAlbum) picked = if (p.media.uri in picked) picked - p.media.uri else picked + p.media.uri },
                    onOpen = { vm.push(Route.PhotoDetail(p.media.uri, vm.photosOnly(all.map { it.media.uri }))) },
                )
            }
        }
    }
}

/** Add one or more photos to an album, or a new one. */
@Composable
fun AddToAlbumScreen(vm: AppViewModel, uris: Set<String>) {
    var creating by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Pick an existing album or create a new one.
        topBar = { BackTopBar("Add to album", { vm.pop() }, subtitle = plural(uris.size, "photo")) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AppCard(onClick = { creating = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.Add, Brand.Blue)
                        Text("New album", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
            items(vm.albums, key = { it.id }) { al ->
                AppCard(onClick = { vm.addToAlbumAsync(al.id, uris) { vm.pop() } }) {
                    Text(al.name, fontWeight = FontWeight.Bold)
                    Text(plural(vm.albumLinks[al.id].orEmpty().size, "item"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (creating) NameDialog("New album", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        vm.newAlbum(name, uris, open = false)
        vm.message = "Added ${plural(uris.size, "photo")} to $name"
        vm.pop()
    }
}

// ------------------------------------------------------------------ Organise with a prompt

/** Example prompts offered as chips. */
private val PRESETS = listOf(
    "Group by trip or event",
    "Separate screenshots, documents and real photos",
    "People, food, nature, pets and other",
    "Find receipts and bills",
    "Group by month",
    "Show photos of my pets",
)

/** "Organise with a prompt": text box, presets, saved views and the resulting albums. */
@Composable
fun OrganiseScreen(vm: AppViewModel) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Shows how many items will be organised.
        topBar = { BackTopBar("Organise with a prompt", { vm.pop() }, subtitle = "${vm.photos.size} items · files never move", pro = ProFeature.PROMPT_ORGANISE.isPro) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("How should I organise them?", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = vm.prompt,
                        onValueChange = { vm.prompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("e.g. Group by trip, keep screenshots separate") },
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        shape = RoundedCornerShape(16.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PRESETS.forEach { p -> SuggestionChip(onClick = { vm.prompt = p }, label = { Text(p) }) }
                    }
                    Button(
                        onClick = { vm.organize() },
                        enabled = !vm.organizing && vm.prompt.isNotBlank() && vm.photos.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                    ) {
                        if (vm.organizing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("Organise", fontSize = 16.sp)
                    }
                    Text(
                        "Runs on your phone.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            if (vm.savedViews.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saved views", fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            vm.savedViews.forEach { v ->
                                AssistChip(
                                    onClick = { vm.openSaved(v) },
                                    label = { Text(v.prompt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Filled.Close, contentDescription = "Delete saved view",
                                            modifier = Modifier.size(18.dp).clickable { vm.deleteSaved(v) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            vm.result?.let { r ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                if (r.summary.isNotBlank()) Text(r.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { vm.saveCurrent() }) { Text("Save view") }
                        }
                        if (r.note.isNotBlank()) Text(r.note, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                        if (r.albums.isEmpty()) Text("No matches.")
                    }
                }
                items(r.albums) { a -> ResultAlbumCard(a) { vm.push(Route.OrganiseAlbum(a)) } }
            }
        }
    }
}

/** One result album: name, count and a strip of thumbnails. */
@Composable
private fun ResultAlbumCard(a: Album, onOpen: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onOpen, padding = 14.dp) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(a.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${a.items.size}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(a.items.take(12), key = { it.media.uri }) { p -> Thumb(p, Modifier.size(80.dp).clip(RoundedCornerShape(10.dp))) { onOpen() } }
        }
    }
}

/** All photos of one prompt result, with "Save as album". */
@Composable
fun OrganiseAlbumScreen(vm: AppViewModel, a: Album) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar(a.name, { vm.pop() }, subtitle = plural(a.items.size, "item")) {
                TextButton(onClick = { vm.keepAsAlbum(a); vm.message = "Saved as an album"; vm.pop() }) { Text("Save as album") }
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
            items(a.items, key = { it.media.uri }) { p -> Thumb(p, Modifier.aspectRatio(1f)) { vm.push(Route.PhotoDetail(p.media.uri, vm.photosOnly(a.items.map { it.media.uri }))) } }
        }
    }
}
