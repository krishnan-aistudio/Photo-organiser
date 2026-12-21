@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

/*
  FILE OVERVIEW
  The unified Gallery (sections All / Photos / Videos / Albums with date, category and search
  filters and sorting by date, size, duration or name) and the Video Review Centre (large, old,
  very long, exact copies, possible duplicates, similar and unreadable videos, each previewable in
  the built-in player). Deletion goes through the app's existing review screen and Android's own
  confirmation dialog; nothing is selected or deleted automatically.
*/
package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.promptphotos.app.AlbumRef
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.domain.plural
import com.promptphotos.app.smartcat.SmartCategoriesModel
import com.promptphotos.app.ui.components.ProFeature
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.CategoryRow
import com.promptphotos.app.ui.components.DeleteBar
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SelectableThumb
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.mediaItems
import com.promptphotos.app.ui.theme.Brand
import com.promptphotos.app.video.GalleryModel
import com.promptphotos.app.video.GalleryRules
import com.promptphotos.app.video.GallerySort
import com.promptphotos.app.video.VideoGroup
import com.promptphotos.app.video.VideoReview

/** The Gallery model, fed with the main view model's photos and copy groups. */
@Composable
internal fun galleryModel(vm: AppViewModel): GalleryModel {
    val g: GalleryModel = viewModel()
    LaunchedEffect(vm.photos, vm.analysis) { g.setInput(vm.photos, vm.analysis.exact) }
    return g
}

/** The Smart Categories model (for the category filter), fed with the same photos. */
@Composable
internal fun categoriesModel(vm: AppViewModel): SmartCategoriesModel {
    val m: SmartCategoriesModel = viewModel()
    LaunchedEffect(vm.photos) { m.setPhotos(vm.photos) }
    return m
}

// ------------------------------------------------------------------ entry cards

/** Entry card on the Albums screen: the unified Gallery. */
@Composable
fun GalleryEntryCard(vm: AppViewModel) {
    AppCard(onClick = { vm.push(Route.Gallery(0)) }, modifier = Modifier.testTag("galleryEntry")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.PhotoLibrary, Brand.Blue, 44.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Gallery: photos & videos", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Browse, filter, search and sort everything, with a built-in video player.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Entry row on the Clean up screen: the Video Review Centre. */
@Composable
fun VideoReviewEntryRow(vm: AppViewModel) {
    val videos = remember(vm.photos) { vm.photos.filter { it.media.isVideo } }
    CategoryRow(
        Icons.Filled.VideoLibrary, Brand.Purple, "Video Review Centre",
        "Large, old, long, duplicate and similar videos · ${plural(videos.size, "video")}", formatBytes(videos.sumOf { it.media.size }), pro = ProFeature.VIDEO_REVIEW.isPro,
    ) { vm.push(Route.VideoReview) }
}

// ------------------------------------------------------------------ gallery

/** Sections of the Gallery. */
private val SECTIONS = listOf("All", "Photos", "Videos", "Albums")

/** The unified Gallery. [section]: 0 All, 1 Photos, 2 Videos, 3 Albums. */
@Composable
fun GalleryScreen(vm: AppViewModel, section: Int) {
    val g = galleryModel(vm)
    val cm = categoriesModel(vm)
    var tab by rememberSaveable { mutableStateOf(section.coerceIn(0, 3)) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var date by rememberSaveable { mutableStateOf(DateFilter.ANY) }
    var sort by rememberSaveable { mutableStateOf(GallerySort.NEWEST) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var catMenu by remember { mutableStateOf(false) }
    val media = when (tab) { 1 -> MediaFilter.PHOTOS; 2 -> MediaFilter.VIDEOS; else -> MediaFilter.ALL }
    /** Categories that fit the section (video categories in Videos, image ones in Photos). */
    val cats = cm.categories.filter { it.isTop && it.enabled && (cm.groups[it.key]?.items?.isNotEmpty() == true) && when (tab) {
        1 -> !it.isVideo; 2 -> it.isVideo; else -> true
    } }
    val catUris = category?.let { k -> cm.groups[k]?.items?.mapTo(HashSet()) { it.media.uri } }
    val items = remember(vm.photos, media, date, catUris, query, sort, g.factsVersion) {
        GalleryRules.apply(vm.photos, media, date, catUris, query, sort, vm.largeThresholdMb * 1024L * 1024L, durationOf = g::durationOf)
    }

    val scope = "gallery"
    SelectionBackHandler(vm, scope)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (vm.isSelecting(scope)) SelectionTopBar(
                vm, items, more = listOf(SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) }),
            ) else Column {
                BackTopBar("Gallery", { vm.pop() }, subtitle = if (tab == 3) plural(vm.albums.size, "album") else plural(items.size, "item")) {
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }, modifier = Modifier.testTag("gallerySearch")) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                }
                TabRow(selectedTabIndex = tab) {
                    SECTIONS.forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i; category = null; vm.endSelection() }, text = { Text(t) }, modifier = Modifier.testTag("galleryTab$i"))
                    }
                }
            }
        },
    ) { pad ->
        if (tab == 3) {
            GalleryAlbums(vm, Modifier.padding(pad))
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad).testTag("galleryGrid"),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (searching) OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Search names, folders, labels, text…") },
                        modifier = Modifier.fillMaxWidth().testTag("gallerySearchField"),
                    )
                    // Filters: date, category and sort.
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DateFilter.entries.toList()) { d ->
                            FilterChip(selected = date == d, onClick = { date = d }, label = { Text(d.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            AssistChip(
                                onClick = { catMenu = true },
                                label = { Text(category?.let { k -> cm.categories.firstOrNull { it.key == k }?.name } ?: "All categories") },
                                leadingIcon = { Icon(Icons.Filled.ViewModule, null, Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("galleryCategory"),
                            )
                            DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                                DropdownMenuItem(text = { Text("All categories") }, onClick = { category = null; catMenu = false })
                                cats.forEach { c ->
                                    DropdownMenuItem(text = { Text("${c.name} (${cm.groups[c.key]?.items?.size ?: 0})") }, onClick = { category = c.key; catMenu = false })
                                }
                            }
                        }
                        Box {
                            AssistChip(
                                onClick = { sortMenu = true }, label = { Text(sort.label) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("gallerySort"),
                            )
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                GallerySort.entries.filter { tab != 1 || (it != GallerySort.LONGEST && it != GallerySort.SHORTEST) }.forEach { s ->
                                    DropdownMenuItem(text = { Text(s.label + if (s == sort) "  ✓" else "") }, onClick = { sort = s; sortMenu = false })
                                }
                            }
                        }
                    }
                    if (tab == 2 && g.running) VideoProgress(g)
                }
            }
            if (items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Filled.Collections, "Nothing here", if (query.isNotBlank() || category != null || date != DateFilter.ANY) "Try other filters." else "No items in the chosen folders.")
            }
            mediaItems(vm, scope, items, durationOf = g::durationOf) { p -> vm.push(openRoute(p, items)) }
        }
    }
}

/** Albums section of the Gallery: your albums (photos and videos together) and the automatic ones. */
@Composable
private fun GalleryAlbums(vm: AppViewModel, modifier: Modifier) {
    val byUri = remember(vm.photos) { vm.photos.associateBy { it.media.uri } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SectionTitle("My Albums") }
        if (vm.albums.isEmpty()) item { Text("No albums yet. Create one in Albums (the albums button on the Photos tab).", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(vm.albums, key = { it.id }) { a ->
            val members = vm.albumLinks[a.id].orEmpty().mapNotNull { byUri[it] }
            val v = members.count { it.media.isVideo }
            AlbumRow(a.name, "${plural(members.size - v, "photo")} · ${plural(v, "video")}", members.firstOrNull()) { vm.push(Route.AlbumDetail(AlbumRef.User(a.id))) }
        }
        item { SectionTitle("Automatic") }
        listOf("videos" to "Videos", "recent" to "Recently Added", "favourites" to "Favourites", "large" to "Large Files").forEach { (key, name) ->
            item(key = "smart_$key") {
                val n = vm.smartAlbums[key]?.size ?: 0
                AlbumRow(name, plural(n, "item"), vm.smartAlbums[key]?.firstOrNull()) { vm.push(Route.AlbumDetail(AlbumRef.Smart(key))) }
            }
        }
    }
}

/** One album row with a small cover, name and counts. */
@Composable
private fun AlbumRow(name: String, detail: String, cover: Photo?, onClick: () -> Unit) {
    AppCard(onClick = onClick, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp)) { if (cover != null) Thumb(cover, Modifier.fillMaxSize(), px = 160) else Icon(Icons.Filled.Collections, null, Modifier.size(32.dp).align(Alignment.Center)) }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold)
                Text(detail, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Progress of the video job. */
@Composable
internal fun VideoProgress(g: GalleryModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (g.progressTotal > 0) "Analysing videos ${g.progressDone} of ${g.progressTotal}…" else "Analysing videos…", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        if (g.progressTotal > 0) LinearProgressIndicator(progress = { g.progressDone / g.progressTotal.toFloat() }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

// ------------------------------------------------------------------ video review centre

/** Keys of the review lists (used in Route.VideoReviewList). */
object ReviewKinds {
    const val LARGE = "large"
    const val OLD = "old"
    const val LONG = "long"
    const val EXACT = "exact"
    const val POSSIBLE = "possible"
    const val SIMILAR = "similar"
    const val UNREADABLE = "unreadable"
}

/** Video Review Centre overview: one row per kind of video worth reviewing. */
@Composable
fun VideoReviewScreen(vm: AppViewModel) {
    val g = galleryModel(vm)
    val r = g.report
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar("Video Review Centre", { vm.pop() }, subtitle = "${plural(r.videos, "video")} · ${formatBytes(r.totalBytes)}", pro = ProFeature.VIDEO_REVIEW.isPro) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).testTag("videoReview"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                if (g.running) VideoProgress(g)
                else if (g.analysed < r.videos) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${r.videos - g.analysed} videos not analysed yet (duplicate and similar checks need it).", fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { g.analyseNow() }) { Text("Analyse") }
                }
            }
            item { ReviewRow(Icons.Filled.SdStorage, Brand.Amber, "Large videos", "${plural(r.large.size, "video")} of ${VideoReview.LARGE_BYTES / (1024 * 1024)} MB or more", r.large.sumOf { it.media.size }, "rv_large") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.LARGE)) } }
            item { ReviewRow(Icons.Filled.History, Brand.Muted, "Old videos", "${plural(r.old.size, "video")} older than 2 years", r.old.sumOf { it.media.size }, "rv_old") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.OLD)) } }
            item { ReviewRow(Icons.Filled.Timer, Brand.Blue, "Very long videos", "${plural(r.veryLong.size, "video")} of ${VideoReview.VERY_LONG_MS / 60000} minutes or longer", r.veryLong.sumOf { it.media.size }, "rv_long") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.LONG)) } }
            item { ReviewRow(Icons.Filled.ContentCopy, Brand.Red, "Exact copies", "Byte-identical files · ${plural(r.exact.size, "group")}", r.exact.sumOf { it.reclaimable }, "rv_exact") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.EXACT)) } }
            item { ReviewRow(Icons.Filled.ContentCopy, Brand.ChartVideos, "Possible duplicates", "Same length and picture, different file (re-encoded or forwarded) · ${plural(r.possible.size, "group")}", r.possible.sumOf { it.reclaimable }, "rv_possible") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.POSSIBLE)) } }
            item { ReviewRow(Icons.Filled.Collections, Brand.Purple, "Similar videos", "Similar length and frames · ${plural(r.similar.size, "group")}", r.similar.sumOf { it.reclaimable }, "rv_similar") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.SIMILAR)) } }
            if (r.unreadable.isNotEmpty()) item { ReviewRow(Icons.Filled.ErrorOutline, Brand.Red, "Unreadable videos", "${plural(r.unreadable.size, "file")} Android couldn't read (damaged or unsupported)", r.unreadable.sumOf { it.media.size }, "rv_unreadable") { vm.openCleanup(Route.VideoReviewList(ReviewKinds.UNREADABLE)) } }
            item {
                Text(
                    "Nothing is selected for you and nothing is deleted until you review your choice and confirm in Android's own dialog. " +
                        "Duplicate and similar checks compare length, resolution and three small frames of each video; they are suggestions to review.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One review row (with a test tag). */
@Composable
private fun ReviewRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, sub: String, bytes: Long, tag: String, onClick: () -> Unit) {
    Box(Modifier.testTag(tag)) { CategoryRow(icon, tint, title, sub, if (bytes > 0) formatBytes(bytes) else "", onClick = onClick) }
}

/** One review list: a grid for single lists, or groups with a suggested keeper. Tap selects, long-press previews. */
@Composable
fun VideoReviewListScreen(vm: AppViewModel, kind: String) {
    val g = galleryModel(vm)
    val r = g.report
    val title = when (kind) {
        ReviewKinds.LARGE -> "Large videos"; ReviewKinds.OLD -> "Old videos"; ReviewKinds.LONG -> "Very long videos"
        ReviewKinds.EXACT -> "Exact copies"; ReviewKinds.POSSIBLE -> "Possible duplicates"; ReviewKinds.SIMILAR -> "Similar videos"
        else -> "Unreadable videos"
    }
    val groups: List<VideoGroup>? = when (kind) { ReviewKinds.EXACT -> r.exact; ReviewKinds.POSSIBLE -> r.possible; ReviewKinds.SIMILAR -> r.similar; else -> null }
    val list: List<Photo> = when (kind) { ReviewKinds.LARGE -> r.large; ReviewKinds.OLD -> r.old; ReviewKinds.LONG -> r.veryLong; ReviewKinds.UNREADABLE -> r.unreadable; else -> emptyList() }
    val selectedBytes = vm.selectedItems().sumOf { it.size }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(title, { vm.pop() }, subtitle = groups?.let { plural(it.size, "group") } ?: plural(list.size, "video")) },
        bottomBar = { DeleteBar(vm.selection.size, selectedBytes, onCancel = { vm.clearSelection() }) { vm.reviewSelection() } },
    ) { pad ->
        if (groups != null) {
            LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Tap to select · ▶ to play. The suggested video to keep is marked; nothing is selected for you.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (groups.isEmpty()) item { EmptyState(Icons.Filled.ContentCopy, "Nothing found", "No ${title.lowercase()} among your analysed videos.") }
                items(groups, key = { it.id }) { grp -> VideoGroupCard(vm, g, grp) }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp), modifier = Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tap to select · ▶ to play.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        if (list.isNotEmpty()) TextButton(onClick = { vm.select(list.map { it.media.uri }) }) { Text("Select all") }
                    }
                }
                if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.VideoLibrary, "Nothing found", "No ${title.lowercase()}.") }
                items(list, key = { it.media.uri }) { p ->
                    Column {
                        SelectableThumb(
                            p, p.media.uri in vm.selection, Modifier.aspectRatio(1f),
                            onToggle = { vm.toggle(p.media.uri) },
                            onOpen = { vm.push(Route.VideoPlayer(p.media.uri, list.map { it.media.uri })) },
                            onView = { vm.viewOrPlay(p, list.map { it.media.uri }) },
                        )
                        Text("${formatBytes(p.media.size)} · ${formatDuration(g.durationOf(p))}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** One group: thumbnails with size, length and resolution; the suggested keeper; select / preview buttons. */
@Composable
private fun VideoGroupCard(vm: AppViewModel, g: GalleryModel, grp: VideoGroup) {
    AppCard(padding = 12.dp) {
        Text("${grp.kind.title} · ${plural(grp.items.size, "video")} · ${formatBytes(grp.reclaimable)} can be freed", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            items(grp.items, key = { it.media.uri }) { p ->
                Column(Modifier.width(120.dp)) {
                    SelectableThumb(
                        p, p.media.uri in vm.selection, Modifier.size(120.dp),
                        onToggle = { vm.toggle(p.media.uri) },
                        onOpen = { vm.push(Route.VideoPlayer(p.media.uri, grp.items.map { it.media.uri })) },
                        onView = { vm.viewOrPlay(p, grp.items.map { it.media.uri }) },
                    )
                    val f = g.facts(p.media.uri)
                    Text(if (p === grp.keep) "Suggested to keep" else formatBytes(p.media.size), fontSize = 11.sp, color = if (p === grp.keep) Brand.Green else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (p === grp.keep) FontWeight.Bold else FontWeight.Normal)
                    Text(formatDuration(g.durationOf(p)) + (f?.takeIf { it.height > 0 }?.let { " · ${minOf(it.width, it.height)}p" } ?: ""), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(p.media.folderLabel, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.deselect(grp.items.map { it.media.uri }); vm.select(grp.items.filter { it !== grp.keep }.map { it.media.uri }) }) { Text("Select all except suggested") }
            TextButton(onClick = { vm.push(Route.VideoPlayer(grp.keep.media.uri, grp.items.map { it.media.uri })) }) { Text("Preview") }
        }
        Box(Modifier.height(2.dp))
    }
}
