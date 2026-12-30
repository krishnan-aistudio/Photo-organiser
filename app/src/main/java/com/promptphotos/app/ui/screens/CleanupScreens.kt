/*
  FILE OVERVIEW
  The Clean up tab and its tools: exact duplicates, similar photos (with a side-by-side Compare screen),
  large files, blurred photos, screenshots and the recycle bin. Every tool lets the user select files
  and then goes to the review screen; nothing is deleted automatically.
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import com.promptphotos.app.ui.components.SearchAction
import com.promptphotos.app.ui.components.IconBadge
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.VideoLibrary
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Confidence
import com.promptphotos.app.domain.DeleteGuard
import com.promptphotos.app.domain.Detection
import com.promptphotos.app.domain.DupGroup
import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.ui.components.ProBadge
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.SettingsAction
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.DeleteBar
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SelectableThumb
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Short date format for group headers. */
private val shortDate: DateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)

/** Total size of the current selection. */
private fun selectedBytes(vm: AppViewModel) = vm.selectedItems().sumOf { it.size }

// ------------------------------------------------------------------ Clean Up tab

/** The Clean up tab: storage overview, the clean-up tools as tiles, and suggestions (the scan lives on Organise). */
@Composable
fun CleanUpTab(vm: AppViewModel, access: AccessActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { LargeTitleHeader("Clean up") { SearchAction(vm); SettingsAction(vm) } },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = pad.calculateBottomPadding() + FloatingBarSpace + 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AccessBanner(vm, access) }
            // Tap for storage insights.
            item { StorageOverview(vm) }
            // Every tool in view without scrolling, two to a row.
            items(cleanupTools(vm).chunked(2), key = { it.first().tag }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { ToolTile(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            // Clean-up suggestions with the space they can free (from the old Home screen).
            item { RecommendationsCard(vm, vm.storage, Modifier.fillMaxWidth()) }
        }
    }
}

/** One clean-up tool: what it finds and how much, and where it opens. */
private class CleanupTool(val icon: ImageVector, val tint: Color, val title: String, val detail: String, val tag: String, val pro: Boolean = false, val open: () -> Unit)

/** The clean-up tools, most useful first. */
private fun cleanupTools(vm: AppViewModel): List<CleanupTool> {
    val a = vm.analysis
    /** "12 · 340 MB", or "None". */
    fun found(n: Int, bytes: Long) = if (n == 0) "None" else "${"%,d".format(n)} · ${formatBytes(bytes)}"
    return buildList {
        add(CleanupTool(Icons.Filled.ContentCopy, Brand.Purple, "Duplicates", found(a.exactFiles, a.exactBytes), "clean_duplicates") { vm.openCleanup(Route.Duplicates) })
        add(CleanupTool(Icons.Filled.Collections, Brand.Blue, "Similar", found(a.similarFiles, a.similarBytes), "clean_similar", ProFeature.SIMILAR_PHOTOS.isPro) { vm.openCleanup(Route.Similar) })
        add(CleanupTool(Icons.Filled.InsertDriveFile, Brand.Amber, "Large files", found(a.large.size, a.largeBytes), "clean_large") { vm.openCleanup(Route.LargeFiles) })
        add(CleanupTool(Icons.Filled.BlurOn, Brand.ChartVideos, "Blurred", found(a.blurred.size, a.blurredBytes), "clean_blurred", ProFeature.BLURRED_PHOTOS.isPro) { vm.openCleanup(Route.Blurred) })
        add(CleanupTool(Icons.Filled.Screenshot, Brand.Cyan, "Screenshots", found(a.screenshots.size, a.breakdown.screenshotBytes), "clean_screenshots") { vm.openCleanup(Route.Screenshots) })
        if (vm.includeVideos) add(CleanupTool(Icons.Filled.VideoLibrary, Brand.Purple, "Video review", found(a.breakdown.videoCount, a.breakdown.videoBytes), "clean_videos", ProFeature.VIDEO_REVIEW.isPro) { vm.push(Route.VideoReview) })
        if (Build.VERSION.SDK_INT >= 30) add(
            CleanupTool(Icons.Filled.DeleteSweep, Brand.Muted, "Recycle bin", if (vm.trashed.isEmpty()) "Restore" else "Restore ${"%,d".format(vm.trashed.size)}", "clean_bin") { vm.loadTrash(); vm.push(Route.RecycleBin) },
        )
        add(CleanupTool(Icons.Filled.PieChart, Brand.Green, "Storage", "What uses space", "clean_insights", ProFeature.STORAGE_INSIGHTS.isPro) { vm.push(Route.Insights) })
    }
}

/** A clean-up tool as a tile: icon, short name, and what it found. */
@Composable
private fun ToolTile(t: CleanupTool, modifier: Modifier) {
    AppCard(modifier.testTag(t.tag), onClick = t.open, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The PRO badge sits on the icon's lower edge, so the short names keep their room.
            Box(contentAlignment = Alignment.BottomCenter) {
                IconBadge(t.icon, t.tint, 36.dp)
                if (t.pro) ProBadge(Modifier.offset(y = 7.dp))
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(t.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------ Duplicates & similar

/** Exact copies: groups of byte-identical files. */
@Composable
fun DuplicatesScreen(vm: AppViewModel) {
    val a = vm.analysis
    GroupsScreen(
        vm, "Duplicate Photos", a.exact,
        headline = "${plural(a.exactFiles, "extra copy", "extra copies")}",
        sub = "${formatBytes(a.exactBytes)} can be freed",
        pendingNote = if (a.pendingHash > 0) "${plural(a.pendingHash, "file")} of the same size still to check. Run a scan to finish." else null,
        emptyTitle = "No identical copies found",
        emptyBody = "No exact copies found.",
    )
}

/** Look-alike photos grouped by similarity. */
@Composable
fun SimilarScreen(vm: AppViewModel) {
    val a = vm.analysis
    GroupsScreen(
        vm, "Similar Photos", a.similar,
        headline = "${plural(a.similarFiles, "similar photo")}",
        sub = "Up to ${formatBytes(a.similarBytes)} if you keep one per group",
        pendingNote = if (a.pendingScan > 0) "${plural(a.pendingScan, "photo")} not analysed yet. Run a scan to include them." else null,
        emptyTitle = "No similar photos found",
        emptyBody = "No similar photos found.",
        pro = ProFeature.SIMILAR_PHOTOS.isPro,
    )
}

/** Shared screen for duplicate and similar groups. */
@Composable
private fun GroupsScreen(
    vm: AppViewModel, title: String, groups: List<DupGroup>, headline: String, sub: String,
    pendingNote: String?, emptyTitle: String, emptyBody: String, pro: Boolean = false,
) {
    val exact = groups.firstOrNull()?.exact ?: title.startsWith("Dup")
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title with the number of groups.
        topBar = { BackTopBar(title, { vm.pop() }, subtitle = plural(groups.size, "group"), pro = pro) },
        // "Review & delete" bar with the selection size.
        bottomBar = { DeleteBar(vm.selection.size, selectedBytes(vm), onCancel = { vm.clearSelection() }) { vm.reviewSelection() } },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(headline, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(sub, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            if (pendingNote != null) item { Banner(pendingNote, Brand.Amber) }
            if (!exact && groups.isNotEmpty()) {
                item { Banner("Compare before deleting." + if (groups.any { it.confidence == Confidence.SCENE }) " \"Same scene\" groups are different shots of one moment, so \"Select all except best\" leaves them out." else "", Brand.Blue) }
            }
            if (groups.isEmpty()) {
                item { EmptyState(Icons.Filled.TaskAlt, emptyTitle, emptyBody) }
            } else {
                item {
                    // "Same scene" shots differ, so they are never picked for deletion in one go.
                    val extras = { groups.filter { it.confidence != Confidence.SCENE }.flatMap { DeleteGuard.allButBest(it) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Identical copies: straight to the review page with the best of each group kept. It still asks before deleting.
                        if (exact) Button(onClick = { vm.clearSelection(); vm.select(extras()); vm.reviewSelection() }, modifier = Modifier.testTag("reviewExtras")) {
                            Text("Review all extra copies")
                        }
                        if (exact) OutlinedButton(onClick = { vm.select(extras()) }) { Text("Select them") }
                        else if (groups.any { it.confidence != Confidence.SCENE }) Button(onClick = { vm.select(extras()) }) { Text("Select all except best") }
                        if (vm.selection.isNotEmpty()) OutlinedButton(onClick = { vm.clearSelection() }) { Text("Clear") }
                    }
                }
                itemsIndexed(groups, key = { _, g -> g.id }) { i, g -> GroupCard(vm, i + 1, g) }
            }
        }
    }
}

/** One group: thumbnails, sizes, the suggested keeper and its reason, and select buttons. */
@Composable
private fun GroupCard(vm: AppViewModel, number: Int, g: DupGroup) {
    val allSelected = g.items.all { it.media.uri in vm.selection }
    AppCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Group $number (${g.items.size} ${if (g.exact) "copies" else "photos"})", fontWeight = FontWeight.Bold)
                Text(
                    "${g.confidence.label} · ${formatBytes(g.totalBytes)}",
                    fontSize = 13.sp,
                    color = if (g.confidence == Confidence.POSSIBLE || g.confidence == Confidence.SCENE) Brand.Amber else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!g.exact) TextButton(onClick = { vm.push(Route.Compare(g.id)) }) { Text("Compare") }
            TextButton(onClick = {
                vm.deselect(g.items.map { it.media.uri })
                vm.select(DeleteGuard.allButBest(g))
            }) { Text("Keep best") }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(g.items, key = { it.media.uri }) { p ->
                Column(Modifier.width(104.dp)) {
                    SelectableThumb(
                        p, p.media.uri in vm.selection, Modifier.size(104.dp),
                        badge = if (p === g.keep) "Keep" else null,
                        onToggle = { vm.toggle(p.media.uri) },
                        onOpen = { vm.push(Route.PhotoDetail(p.media.uri, vm.photosOnly(g.items.map { it.media.uri }))) },
                        onView = { vm.viewOrPlay(p, g.items.map { it.media.uri }) },
                    )
                    Text(formatBytes(p.media.size), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(shortDate.format(Date(p.media.dateTaken)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(p.media.folderLabel, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(if (g.exact) "Suggested keep: ${g.keepReason.lowercase()}" else g.keepReason, fontSize = 12.sp, color = Brand.Green)
        if (allSelected) {
            Text("Every item in this group is selected — none would be kept.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        Text("Tap to select · eye to view", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Swipe through a look-alike group at full size with sharpness and similarity, and "Keep this one". */
@Composable
fun CompareScreen(vm: AppViewModel, groupId: String) {
    val g = vm.group(groupId)
    if (g == null) {
        // The group no longer exists (files deleted): go back.
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    val ctx = LocalContext.current
    val pager = rememberPagerState { g.items.size }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title shows which photo of the group is shown.
        topBar = { BackTopBar("Compare", { vm.pop() }, subtitle = "${pager.currentPage + 1} of ${g.items.size} · ${g.confidence.label}") },
        // "Review & delete" bar.
        bottomBar = { DeleteBar(vm.selection.size, selectedBytes(vm), onCancel = { vm.clearSelection() }) { vm.reviewSelection() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            HorizontalPager(pager, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp), pageSpacing = 12.dp) { i ->
                val p = g.items[i]
                val selected = p.media.uri in vm.selection
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(1600).build(),
                        contentDescription = p.media.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(16.dp))
                            .clickable { vm.viewOrPlay(p, g.items.map { it.media.uri }) },
                    )
                    if (p === g.keep) Text("Suggested keep · ${g.keepReason}", color = Brand.Green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("${p.media.width} × ${p.media.height} · ${formatBytes(p.media.size)}", fontWeight = FontWeight.Bold)
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(p.media.dateTaken)), fontSize = 13.sp)
                    val sharp = ImageQuality.classify(p.info?.sharpness)
                    val sim = if (g.confidence != Confidence.SCENE && p.info?.dhash != null && g.keep.info?.dhash != null)
                        " · ${(Detection.similarity(p.info.dhash, g.keep.info.dhash) * 100).toInt()}% like the suggested keep" else ""
                    Text("Sharpness: ${sharp?.label ?: "not measured"}$sim", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    p.quality?.let { q ->
                        Text(
                            "Quality ${q.score}/100" + (q.exposure?.let { " · ${it.label.lowercase()}" } ?: ""),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            vm.deselect(listOf(p.media.uri))
                            vm.select(g.items.filter { it !== p }.map { it.media.uri })
                        }) { Text("Keep this one") }
                        OutlinedButton(onClick = { vm.toggle(p.media.uri) }) { Text(if (selected) "Unselect" else "Select") }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ------------------------------------------------------------------ Grids: large, blurred, screenshots

/** A selectable grid of photos with a header area and the delete bar. */
@Composable
private fun SelectGrid(
    vm: AppViewModel, title: String, subtitle: String, items: List<Photo>, pro: Boolean = false,
    empty: @Composable () -> Unit,
    header: LazyGridScope.() -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title and subtitle.
        topBar = { BackTopBar(title, { vm.pop() }, subtitle = subtitle, pro = pro) },
        // "Review & delete" bar.
        bottomBar = { DeleteBar(vm.selection.size, selectedBytes(vm), onCancel = { vm.clearSelection() }) { vm.reviewSelection() } },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            header()
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { empty() }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.select(items.map { it.media.uri }) }) { Text("Select all ${items.size}") }
                        if (vm.selection.isNotEmpty()) TextButton(onClick = { vm.clearSelection() }) { Text("Clear") }
                    }
                }
                items(items, key = { it.media.uri }) { p ->
                    Column {
                        SelectableThumb(
                            p, p.media.uri in vm.selection, Modifier.aspectRatio(1f),
                            onToggle = { vm.toggle(p.media.uri) },
                            onOpen = { vm.push(Route.PhotoDetail(p.media.uri, vm.photosOnly(items.map { it.media.uri }))) },
                            onView = { vm.viewOrPlay(p, items.map { it.media.uri }) },
                        )
                        Text(
                            formatBytes(p.media.size) + if (p.media.isVideo && p.media.durationMs > 0) " · ${formatDuration(p.media.durationMs)}" else "",
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                        if (p.media.width > 0) {
                            Text("${p.media.width}×${p.media.height}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Large files with sort, photo/video filter and size threshold. */
@Composable
fun LargeFilesScreen(vm: AppViewModel) {
    var type by remember { mutableIntStateOf(0) } // 0 all, 1 photos, 2 videos
    var sortBySize by remember { mutableStateOf(true) }
    val base = vm.analysis.large
    val items = remember(base, type, sortBySize) {
        base.filter { type == 0 || (type == 1 && !it.media.isVideo) || (type == 2 && it.media.isVideo) }
            .let { l -> if (sortBySize) l.sortedByDescending { it.media.size } else l.sortedByDescending { it.media.dateTaken } }
    }
    SelectGrid(
        vm, "Large Files", "${plural(items.size, "file")} · ${formatBytes(items.sumOf { it.media.size })}", items,
        empty = { EmptyState(Icons.Filled.TaskAlt, "No large files", "Nothing over ${vm.largeThresholdMb} MB.") },
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Photos", "Videos").forEachIndexed { i, t -> FilterChip(type == i, { type = i }, { Text(t) }) }
                    FilterChip(sortBySize, { sortBySize = true }, { Text("Biggest first") })
                    FilterChip(!sortBySize, { sortBySize = false }, { Text("Newest first") })
                }
                Text("Show files of at least", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 25, 50, 100).forEach { mb ->
                        FilterChip(vm.largeThresholdMb == mb, { vm.setLargeThreshold(mb) }, { Text("$mb MB") })
                    }
                }
            }
        }
    }
}

/** Photos the sharpness estimate flags as blurred or low sharpness. */
@Composable
fun BlurredScreen(vm: AppViewModel) {
    var low by remember { mutableStateOf(false) }
    val a = vm.analysis
    val items = if (low) a.lowSharpness else a.blurred
    SelectGrid(
        vm, "Blurred Photos", "${a.blurred.size} potentially blurred · ${a.lowSharpness.size} low · ${a.clearCount} clear", items, pro = ProFeature.BLURRED_PHOTOS.isPro,
        empty = {
            EmptyState(
                Icons.Filled.TaskAlt, "Nothing flagged",
                if (a.pendingScan > 0) "${plural(a.pendingScan, "photo")} not analysed yet. Run a scan from Clean Up."
                else "No photos in this group.",
            )
        },
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Banner(
                    "Estimates. Check before deleting.",
                    Brand.Amber,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!low, { low = false }, { Text("Potentially blurred (${a.blurred.size})") })
                    FilterChip(low, { low = true }, { Text("Low sharpness (${a.lowSharpness.size})") })
                }
            }
        }
    }
}

/** Screenshots, ready to select for clean-up. */
@Composable
fun ScreenshotsScreen(vm: AppViewModel) {
    val items = vm.analysis.screenshots
    SelectGrid(
        vm, "Screenshots", "${plural(items.size, "screenshot")} · ${formatBytes(items.sumOf { it.media.size })}", items,
        empty = { EmptyState(Icons.Filled.TaskAlt, "No screenshots", "No screenshots found.") },
    ) {}
}

// ------------------------------------------------------------------ Recycle bin

/** System recycle bin (Android 11+): restore all or empty it. */
@Composable
fun RecycleBinScreen(vm: AppViewModel) {
    val items = vm.trashed
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title with item count and size.
        topBar = { BackTopBar("Recycle bin", { vm.pop() }, subtitle = "${items.size} items · ${formatBytes(items.sumOf { it.size })}") },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Kept for about 30 days.",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                    if (items.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.restoreAll() }) { Text("Restore all") }
                            OutlinedButton(onClick = { vm.emptyBin() }) { Text("Delete permanently") }
                        }
                    }
                }
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyState(Icons.Filled.DeleteSweep, "The bin is empty", "Nothing to restore.") }
            }
            items(items, key = { it.uri }) { m -> Thumb(Photo(m, null), Modifier.aspectRatio(1f)) }
        }
    }
}
