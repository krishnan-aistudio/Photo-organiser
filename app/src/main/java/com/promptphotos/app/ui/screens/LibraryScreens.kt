@file:OptIn(ExperimentalMaterial3Api::class)

/*
  FILE OVERVIEW
  The Photos and Videos tabs (the top bar holds Search, Albums on Photos, Video review on Videos,
  Select and Settings): a responsive grid of every photo (or video) in the chosen folders with
  search, sorting (date, size, name; length for videos), a Smart Category filter, an album filter
  (your albums and phone folders), a Large videos filter, file size and length on video tiles, the
  built-in player, and the app-wide selection: long-press to select, Select all of the filtered
  result, Share, Add to album, Delete. Deleting goes through the shared dialog and
  MediaDeletionManager like everywhere else.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.DeviceAlbums
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.SettingsAction
import com.promptphotos.app.ui.components.mediaItems
import com.promptphotos.app.video.GalleryRules
import com.promptphotos.app.video.GallerySort

/** The Photos tab. */
@Composable
fun PhotosTab(vm: AppViewModel) = LibraryGrid(vm, video = false)

/** The Videos tab. */
@Composable
fun VideosTab(vm: AppViewModel) = LibraryGrid(vm, video = true)

/** Album filter key for one of your albums. */
private fun userAlbumKey(id: Long) = "user:$id"

/** Shared Photos / Videos grid. */
@Composable
private fun LibraryGrid(vm: AppViewModel, video: Boolean) {
    val scope = if (video) "videos" else "photos"
    val g = galleryModel(vm)
    val cm = categoriesModel(vm)
    var query by rememberSaveable(scope) { mutableStateOf("") }
    var searching by rememberSaveable(scope) { mutableStateOf(false) }
    var sort by rememberSaveable(scope) { mutableStateOf(GallerySort.NEWEST) }
    var category by rememberSaveable(scope) { mutableStateOf<String?>(null) }
    var album by rememberSaveable(scope) { mutableStateOf<String?>(null) }
    var largeOnly by rememberSaveable(scope) { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var catMenu by remember { mutableStateOf(false) }
    var albumMenu by remember { mutableStateOf(false) }
    val threshold = vm.largeThresholdMb * 1024L * 1024L

    /** Categories that fit this tab (video categories on Videos) and have items. */
    val cats = cm.categories.filter { it.isTop && it.enabled && it.isVideo == video && (cm.groups[it.key]?.items?.isNotEmpty() == true) }
    /** Phone folders that hold this kind of media. */
    val folders = remember(vm.photos, video) { DeviceAlbums.build(vm.photos.filter { it.media.isVideo == video }) }
    val albumName = album?.let { k ->
        if (k.startsWith("user:")) vm.albums.firstOrNull { userAlbumKey(it.id) == k }?.name else folders.firstOrNull { it.key == k }?.name
    }
    val catUris = category?.let { k -> cm.groups[k]?.items?.mapTo(HashSet()) { it.media.uri } }
    val albumUris = remember(album, vm.albumLinks, folders) {
        album?.let { k ->
            if (k.startsWith("user:")) k.removePrefix("user:").toLongOrNull()?.let { vm.albumLinks[it] }.orEmpty().toHashSet()
            else folders.firstOrNull { it.key == k }?.items?.mapTo(HashSet()) { it.media.uri } ?: emptySet()
        }
    }
    val inSet: Set<String>? = when {
        catUris != null && albumUris != null -> catUris intersect albumUris
        else -> catUris ?: albumUris
    }
    val items = remember(vm.photos, video, inSet, query, sort, largeOnly, threshold, g.factsVersion) {
        GalleryRules.apply(vm.photos, if (video) MediaFilter.VIDEOS else MediaFilter.PHOTOS, DateFilter.ANY, inSet, query, sort, threshold, durationOf = g::durationOf)
            .let { list -> if (largeOnly) list.filter { it.media.size >= threshold } else list }
    }
    val filtered = query.isNotBlank() || category != null || album != null || largeOnly
    val selecting = vm.isSelecting(scope)
    SelectionBackHandler(vm, scope)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) SelectionTopBar(
                vm, items,
                more = listOf(
                    SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) },
                    SelectionAction("Change categories…", "sel_categories") { vm.push(Route.SmartCategoryAssign(vm.selection)) },
                ),
            ) else TopAppBar(
                title = {
                    Column {
                        Text(if (video) "Videos" else "Photos", fontWeight = FontWeight.Bold)
                        Text(
                            plural(items.size, if (video) "video" else "photo") + " · " + formatBytes(items.sumOf { it.media.size }),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("${scope}Count"),
                        )
                    }
                },
                actions = {
                    // Photos opens the smart search screen; Videos filters this grid in place.
                    IconButton(
                        onClick = { if (video) { searching = !searching; if (!searching) query = "" } else vm.push(Route.Search) },
                        modifier = Modifier.testTag("${scope}Search"),
                    ) {
                        Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, contentDescription = if (searching) "Close search" else "Search")
                    }
                    if (!video) IconButton(onClick = { vm.push(Route.Albums) }, modifier = Modifier.testTag("photosAlbums")) {
                        Icon(Icons.Filled.Collections, contentDescription = "Albums")
                    }
                    if (video) IconButton(onClick = { vm.push(Route.VideoReview) }, modifier = Modifier.testTag("videosReview")) {
                        Icon(Icons.Filled.VideoSettings, contentDescription = "Video Review Centre")
                    }
                    IconButton(onClick = { vm.startSelection(scope) }, enabled = items.isNotEmpty(), modifier = Modifier.testTag("${scope}Select")) {
                        Icon(Icons.Filled.Checklist, contentDescription = "Select")
                    }
                    SettingsAction(vm)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (video) 116.dp else 100.dp),
            modifier = Modifier.fillMaxSize().padding(pad).testTag("${scope}Grid"),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (searching) OutlinedTextField(
                        value = query, onValueChange = { query = it.take(120) }, singleLine = true,
                        placeholder = { Text(if (video) "Search names, folders, dates…" else "Search names, labels, text, dates…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth().testTag("${scope}SearchField"),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Sort
                        item {
                            Box {
                                AssistChip(
                                    onClick = { sortMenu = true }, label = { Text(sort.label) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("${scope}Sort"),
                                )
                                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    GallerySort.entries.filter { video || (it != GallerySort.LONGEST && it != GallerySort.SHORTEST) }.forEach { s ->
                                        DropdownMenuItem(text = { Text(s.label + if (s == sort) "  ✓" else "") }, onClick = { sort = s; sortMenu = false })
                                    }
                                }
                            }
                        }
                        // Large videos
                        if (video) item {
                            FilterChip(
                                selected = largeOnly, onClick = { largeOnly = !largeOnly },
                                label = { Text("Large (${vm.largeThresholdMb} MB+)") },
                                leadingIcon = { Icon(Icons.Filled.SdStorage, null, Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("videosLarge"),
                            )
                        }
                        // Category
                        item {
                            Box {
                                FilterChip(
                                    selected = category != null, onClick = { catMenu = true },
                                    label = { Text(category?.let { k -> cm.categories.firstOrNull { it.key == k }?.name } ?: "Category") },
                                    leadingIcon = { Icon(Icons.Filled.ViewModule, null, Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("${scope}Category"),
                                )
                                DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                                    DropdownMenuItem(text = { Text("All categories") }, onClick = { category = null; catMenu = false })
                                    if (cats.isEmpty()) DropdownMenuItem(text = { Text("No categories yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = { catMenu = false }, enabled = false)
                                    cats.forEach { c ->
                                        DropdownMenuItem(text = { Text("${c.name} (${cm.groups[c.key]?.items?.size ?: 0})") }, onClick = { category = c.key; catMenu = false })
                                    }
                                }
                            }
                        }
                        // Album
                        item {
                            Box {
                                FilterChip(
                                    selected = album != null, onClick = { albumMenu = true },
                                    label = { Text(albumName ?: "Album") },
                                    leadingIcon = { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("${scope}Album"),
                                )
                                DropdownMenu(expanded = albumMenu, onDismissRequest = { albumMenu = false }) {
                                    DropdownMenuItem(text = { Text("All albums") }, onClick = { album = null; albumMenu = false })
                                    if (vm.albums.isNotEmpty()) {
                                        HorizontalDivider()
                                        Text("My albums", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                        vm.albums.forEach { a ->
                                            DropdownMenuItem(text = { Text(a.name) }, onClick = { album = userAlbumKey(a.id); albumMenu = false })
                                        }
                                    }
                                    if (folders.isNotEmpty()) {
                                        HorizontalDivider()
                                        Text("On this phone", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                        folders.forEach { f ->
                                            DropdownMenuItem(text = { Text("${f.name} (${f.items.size})") }, onClick = { album = f.key; albumMenu = false })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (video && g.running) VideoProgress(g)
                }
            }
            if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                when {
                    video && !vm.includeVideos -> EmptyState(Icons.Filled.VideoLibrary, "Videos are turned off", "Turn on videos to see, play and clean them up here.") {
                        Button(onClick = { vm.setVideos(true) }, modifier = Modifier.testTag("enableVideos")) { Text("Show videos") }
                    }
                    filtered -> EmptyState(Icons.Filled.Collections, "Nothing matches", "Try other filters or another search.")
                    vm.loading -> EmptyState(Icons.Filled.Collections, "Reading your library…", "This takes a moment the first time.")
                    else -> EmptyState(
                        if (video) Icons.Filled.VideoLibrary else Icons.Filled.Collections,
                        if (video) "No videos" else "No photos", "Nothing in the chosen folders yet.",
                    )
                }
            }
            mediaItems(vm, scope, items, showSize = video, durationOf = g::durationOf) { p -> vm.push(openRoute(p, items)) }
        }
    }
}
