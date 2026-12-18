@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

/*
  FILE OVERVIEW
  The Photos and Videos tabs (a large title with round Search, Video review on Videos, and Settings
  buttons; photos grouped under day headers in an edge-to-edge grid; sort and filters in a bottom
  sheet opened from the round filter button; long-press a tile to select): every photo (or video) in the chosen folders with
  search, sorting (date, size, name; length for videos), a Smart Category filter, an album filter
  (your albums and phone folders), a Large videos filter, file size and length on video tiles, the
  built-in player, and the app-wide selection: long-press to select, Select all of the filtered
  result, Share, Add to album, Delete. Deleting goes through the shared dialog and
  MediaDeletionManager like everywhere else.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.InputChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.promptphotos.app.Tabs
import com.promptphotos.app.domain.DayGroups
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.RoundButton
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
    /** Day headers when sorted by date, like a phone gallery. */
    val byDate = sort == GallerySort.NEWEST || sort == GallerySort.OLDEST
    val days = remember(items, byDate) { if (byDate) DayGroups.group(items, System.currentTimeMillis()) else emptyList() }
    val categoryName = category?.let { k -> cm.categories.firstOrNull { it.key == k }?.name }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) SelectionTopBar(
                vm, items,
                more = listOf(
                    SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) },
                    SelectionAction("Change categories…", "sel_categories") { vm.push(Route.SmartCategoryAssign(vm.selection)) },
                    SelectionAction("Read text (OCR)", "sel_readText") { vm.readText(vm.selection); vm.endSelection() },
                ),
            ) else LargeTitleHeader(
                if (video) "Videos" else "Photos",
                plural(items.size, if (video) "video" else "photo") + " · " + formatBytes(items.sumOf { it.media.size }),
                subtitleTag = "${scope}Count",
            ) {
                // Photos opens the smart search screen; Videos filters this grid in place.
                // (Selecting starts with a long press on any tile.)
                RoundButton(
                    if (searching) Icons.Filled.Close else Icons.Filled.Search,
                    if (searching) "Close search" else "Search", "${scope}Search",
                ) { if (video) { searching = !searching; if (!searching) query = "" } else vm.push(Route.Search) }
                if (video) RoundButton(Icons.Filled.VideoSettings, "Video Review Centre", "videosReview") { vm.push(Route.VideoReview) }
                RoundButton(Icons.AutoMirrored.Filled.Sort, "Sort and filter", "filterButton") { vm.filterSheet = true }
                SettingsAction(vm)
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            // Edge-to-edge squares with thin gaps: about 5 across on a phone, more on tablets.
            columns = GridCells.Adaptive(if (video) 96.dp else 74.dp),
            modifier = Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).testTag("${scope}Grid"),
            contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + FloatingBarSpace),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (searching) OutlinedTextField(
                        value = query, onValueChange = { query = it.take(120) }, singleLine = true,
                        placeholder = { Text("Search names, folders, dates…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth().testTag("${scope}SearchField"),
                    )
                    // Active filters, each with a tap to clear (the filter button opens the full list).
                    if (category != null || album != null || largeOnly || !byDate) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!byDate) item { InputChip(true, { sort = GallerySort.NEWEST }, { Text(sort.label) }, trailingIcon = { Icon(Icons.Filled.Close, "Reset sort", Modifier.size(16.dp)) }) }
                            if (largeOnly) item { InputChip(true, { largeOnly = false }, { Text("Large (${vm.largeThresholdMb} MB+)") }, trailingIcon = { Icon(Icons.Filled.Close, "Clear", Modifier.size(16.dp)) }) }
                            if (category != null) item { InputChip(true, { category = null }, { Text(categoryName ?: "Category") }, trailingIcon = { Icon(Icons.Filled.Close, "Clear category", Modifier.size(16.dp)) }) }
                            if (album != null) item { InputChip(true, { album = null }, { Text(albumName ?: "Album") }, trailingIcon = { Icon(Icons.Filled.Close, "Clear album", Modifier.size(16.dp)) }) }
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
            val open: (Photo) -> Unit = { p -> vm.push(openRoute(p, items)) }
            if (byDate) days.forEach { d ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "day_${d.key}", contentType = "day") {
                    Text(
                        d.label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp).semantics { heading() }.testTag("dayHeader"),
                    )
                }
                mediaItems(vm, scope, d.items, showSize = video, durationOf = g::durationOf, corner = 0.dp, open = open)
            } else mediaItems(vm, scope, items, showSize = video, durationOf = g::durationOf, corner = 0.dp, open = open)
        }
    }

    // Sort and filters, opened from the round filter button beside the bottom bar.
    if (vm.filterSheet && vm.tab == (if (video) Tabs.VIDEOS else Tabs.PHOTOS)) {
        ModalBottomSheet(onDismissRequest = { vm.filterSheet = false }, modifier = Modifier.testTag("filterSheet")) {
          // The list scrolls; Done floats over its bottom-right corner and is always in reach.
          Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Sort", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GallerySort.entries.filter { video || (it != GallerySort.LONGEST && it != GallerySort.SHORTEST) }.forEach { o ->
                        FilterChip(sort == o, { sort = o }, { Text(o.label) }, modifier = Modifier.testTag("sort_${o.name}"))
                    }
                }
                if (video) {
                    Text("Size", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    FilterChip(largeOnly, { largeOnly = !largeOnly }, { Text("Large (${vm.largeThresholdMb} MB+)") }, modifier = Modifier.testTag("videosLarge"))
                }
                Text("Category", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(category == null, { category = null }, { Text("All") })
                    if (cats.isEmpty()) Text("No categories yet", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                    cats.forEach { c ->
                        FilterChip(category == c.key, { category = c.key }, { Text("${c.name} (${cm.groups[c.key]?.items?.size ?: 0})") })
                    }
                }
                Text("Album", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(album == null, { album = null }, { Text("All") })
                    vm.albums.forEach { a -> FilterChip(album == userAlbumKey(a.id), { album = userAlbumKey(a.id) }, { Text(a.name) }) }
                    folders.forEach { f -> FilterChip(album == f.key, { album = f.key }, { Text("${f.name} (${f.items.size})") }) }
                }
            }
            ExtendedFloatingActionButton(
                onClick = { vm.filterSheet = false },
                icon = { Icon(Icons.Filled.Check, contentDescription = null) },
                text = { Text("Done") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 20.dp).testTag("filterDone"),
            )
          }
        }
    }
}
