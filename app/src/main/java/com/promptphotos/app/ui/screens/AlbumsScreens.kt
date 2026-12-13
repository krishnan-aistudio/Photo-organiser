/*
  FILE OVERVIEW
  Album screens: the Albums tab (prompt organiser card, Smart Categories card, smart albums, category
  and document albums, your own albums), one album's photos, picking photos for an album, adding
  photos to an album, and "Organise with a prompt" with its results.
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import com.promptphotos.app.domain.AlbumGroup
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

// ------------------------------------------------------------------ Albums tab

/** The Albums tab. */
@Composable
fun AlbumsTab(vm: AppViewModel) {
    var creating by remember { mutableStateOf(false) }
    val notScanned = vm.photos.isNotEmpty() && vm.photos.none { it.info != null }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar with a "New album" button.
        topBar = {
            TopAppBar(
                title = { Text("Albums", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, contentDescription = "New album") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard(onClick = { vm.push(Route.Organise) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.AutoAwesome, Brand.Blue, 44.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Organise with a prompt", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("\"Group by trip\", \"Find receipts\", \"Photos of my dog\"…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { SmartCategoriesEntryCard(vm) }
            item { GalleryEntryCard(vm) }
            // Automatic albums kept up to date from the scan.
            item { SectionTitle("Smart Albums") }
            if (notScanned) {
                item { Banner("Smart albums fill in as photos are analysed. Start a scan from Home or Clean.", Brand.Blue) }
            }
            smartGroup(vm, AlbumGroup.SMART, hideEmpty = false)
            item { SectionTitle("Categories") }
            smartGroup(vm, AlbumGroup.CATEGORY, hideEmpty = true)
            item { SectionTitle("Documents & screenshots") }
            smartGroup(vm, AlbumGroup.DOCUMENTS, hideEmpty = true)
            item {
                Text(
                    "Smart albums are kept up to date automatically from on-device labels, text and file details. Nothing is moved or copied. " +
                        "There is no face recognition or location lookup, and categories are estimates you can correct on any photo.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                // Albums the user created.
                SectionTitle("My Albums") {
                    IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, contentDescription = "New album", tint = MaterialTheme.colorScheme.primary) }
                }
            }
            if (vm.albums.isEmpty()) {
                item {
                    AppCard(onClick = { creating = true }) {
                        Text("No albums yet", fontWeight = FontWeight.Bold)
                        Text(
                            "Create an album and add photos to it. Albums are lists inside the app; your files stay where they are.",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(vm.albums.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { al ->
                            val list = vm.userItems(al.id)
                            AlbumTile(al.name, list.size, list.maxByOrNull { it.media.dateTaken }, Modifier.weight(1f), list.sumOf { it.media.size }) {
                                vm.push(Route.AlbumDetail(AlbumRef.User(al.id)))
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            // Ad banner (only after consent).
            item { BannerAd() }
        }
    }
    if (creating) NameDialog("New album", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        vm.newAlbum(name)
    }
}

/** Rows of smart album cards for one group. Empty category albums are hidden to keep the list short. */
private fun androidx.compose.foundation.lazy.LazyListScope.smartGroup(vm: AppViewModel, group: AlbumGroup, hideEmpty: Boolean) {
    val albums = SmartAlbums.ALL.filter { it.group == group }.filter { !hideEmpty || vm.smartItems(it.key).isNotEmpty() }
    if (albums.isEmpty()) {
        item { Text("Nothing here yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    items(albums.chunked(2), key = { row -> "${group.name}:" + row.joinToString { it.key } }) { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { sa ->
                val list = vm.smartItems(sa.key)
                AlbumTile(sa.name, list.size, list.firstOrNull(), Modifier.weight(1f), list.sumOf { it.media.size }) {
                    vm.push(Route.AlbumDetail(AlbumRef.Smart(sa.key)))
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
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

/** Shows one album (smart or user) with sorting; user albums can add, remove, rename and delete. */
@Composable
fun AlbumDetailScreen(vm: AppViewModel, ref: AlbumRef) {
    val natural = (ref as? AlbumRef.Smart)?.let { SmartAlbums.byKey(it.key)?.naturalOrder } == true
    // null = the album's own order (e.g. most recently viewed first); otherwise the user's choice.
    var sort by remember { mutableStateOf<AlbumSort?>(if (natural) null else AlbumSort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val (title, description, raw) = when (ref) {
        is AlbumRef.Smart -> {
            val sa = SmartAlbums.byKey(ref.key)
            Triple(sa?.name ?: "Album", sa?.description ?: "", vm.smartItems(ref.key))
        }
        is AlbumRef.User -> {
            val al = vm.albums.firstOrNull { it.id == ref.id }
            Triple(al?.name ?: "Album", "Your album. Removing a photo here doesn't delete the file.", remember(vm.albumLinks, vm.media) { vm.userItems(ref.id) })
        }
    }
    val items = remember(raw, sort) { sort?.apply(raw) ?: raw }
    val user = ref as? AlbumRef.User

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title, sort menu, and for user albums: add, select, rename, delete.
        topBar = {
            BackTopBar(title, { vm.pop() }, subtitle = plural(items.size, "item") + " · " + formatBytes(items.sumOf { it.media.size })) {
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
                if (user != null) {
                    IconButton(onClick = { vm.push(Route.PickPhotos(user.id)) }) { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Add photos") }
                    IconButton(onClick = { selecting = !selecting; picked = emptySet() }) {
                        Icon(if (selecting) Icons.Filled.Close else Icons.Filled.Checklist, contentDescription = "Select to remove")
                    }
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, contentDescription = "Rename") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete album") }
                }
            }
        },
        // "Remove from album" bar while selecting (files are never deleted here).
        bottomBar = {
            if (user != null && selecting && picked.isNotEmpty()) {
                Surface(shadowElevation = 8.dp) {
                    Button(
                        onClick = { vm.removeFromAlbum(user.id, picked); picked = emptySet(); selecting = false },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                    ) { Text("Remove ${plural(picked.size, "photo")} from album") }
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
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    description + (sort?.let { " Sorted: ${it.label.lowercase()}." } ?: ""),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        Icons.Filled.PhotoLibrary, "Nothing here yet",
                        if (user != null) "Tap the add-photo button to choose photos." else "Photos appear here once they are analysed.",
                    )
                }
            }
            items(items, key = { it.media.uri }) { p ->
                if (selecting) {
                    SelectableThumb(
                        p, p.media.uri in picked, Modifier.aspectRatio(1f),
                        onToggle = { picked = if (p.media.uri in picked) picked - p.media.uri else picked + p.media.uri },
                        onOpen = { vm.push(Route.PhotoDetail(p.media.uri)) },
                    )
                } else {
                    Thumb(p, Modifier.aspectRatio(1f)) { vm.push(Route.PhotoDetail(p.media.uri)) }
                }
            }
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
                    onOpen = { vm.push(Route.PhotoDetail(p.media.uri)) },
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
        topBar = { BackTopBar("Organise with a prompt", { vm.pop() }, subtitle = "${vm.photos.size} items · files never move") },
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
                        if (vm.apiKey.isBlank()) "No Claude API key set, so prompts are matched by simple keywords. Add a key in Settings for smarter results."
                        else "Only your prompt and a text summary of labels, folders and dates are sent to Claude — never your photos.",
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
                        if (r.albums.isEmpty()) Text("No photos matched. Try different words, or scan more photos.")
                    }
                }
                items(r.albums) { a -> ResultAlbumCard(a) { vm.push(Route.OrganiseAlbum(a)) } }
            }
        }
    }
}

/** One result album: name, count, description and a strip of thumbnails. */
@Composable
private fun ResultAlbumCard(a: Album, onOpen: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onOpen, padding = 14.dp) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(a.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${a.items.size}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        if (a.description.isNotBlank()) Text(a.description, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            items(a.items, key = { it.media.uri }) { p -> Thumb(p, Modifier.aspectRatio(1f)) { vm.push(Route.PhotoDetail(p.media.uri)) } }
        }
    }
}
