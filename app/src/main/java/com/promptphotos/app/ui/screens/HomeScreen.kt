/*
  FILE OVERVIEW
  The Home tab, a compact dashboard: app name with Search, Settings and a More menu (Smart
  Categories, storage analysis, duplicate and similar media, Video Review Centre, recycle bin,
  organise with a prompt, smart organisation), a storage overview (photos, videos, media size,
  phone storage), quick actions, a compact three-column Smart Categories grid that can expand,
  Recently Added and Recent Videos strips, and the scan status when there is something to do.
  Also the access banner and the scan card used elsewhere.
*/

@file:OptIn(ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AlbumRef
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.Tabs
import com.promptphotos.app.ads.BannerAd
import com.promptphotos.app.data.db.ScanHistoryEntity
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.AppLogo
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.StatPill
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Home tab: a compact dashboard. */
@Composable
fun HomeTab(vm: AppViewModel, access: AccessActions) {
    val a = vm.analysis
    val m = smartModel(vm)
    /** Newest photos (Recently Added) and newest videos. */
    val recent = remember(vm.photos) { vm.photos.filter { !it.media.isVideo }.sortedByDescending { maxOf(it.media.dateAdded, it.media.dateTaken) }.take(15) }
    val videos = remember(vm.photos) { vm.photos.filter { it.media.isVideo }.sortedByDescending { it.media.dateTaken } }
    var menu by remember { mutableStateOf(false) }
    var catsOpen by rememberSaveable { mutableStateOf(true) }
    var catsAll by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(30.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Photo-", fontWeight = FontWeight.ExtraBold, color = Brand.BlueDeep)
                        Text("Organiser", fontWeight = FontWeight.ExtraBold, color = Brand.Blue)
                    }
                },
                actions = {
                    IconButton(onClick = { vm.push(Route.Search) }, modifier = Modifier.testTag("homeSearch")) { Icon(Icons.Filled.Search, contentDescription = "Search") }
                    IconButton(onClick = { vm.push(Route.Settings) }, modifier = Modifier.testTag("homeSettings")) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                    androidx.compose.foundation.layout.Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.testTag("homeMore")) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            MoreItem("Smart Categories", "more_smart") { menu = false; vm.push(Route.SmartCategories) }
                            MoreItem("Storage analysis", "more_storage") { menu = false; vm.push(Route.Insights) }
                            MoreItem("Duplicate photos", "more_dups") { menu = false; vm.openCleanup(Route.Duplicates) }
                            MoreItem("Similar photos", "more_similar") { menu = false; vm.openCleanup(Route.Similar) }
                            MoreItem("Video Review Centre", "more_videos") { menu = false; vm.push(Route.VideoReview) }
                            if (Build.VERSION.SDK_INT >= 30) MoreItem("Recycle bin", "more_bin") { menu = false; vm.loadTrash(); vm.push(Route.RecycleBin) }
                            HorizontalDivider()
                            MoreItem("Organise with a prompt", "more_prompt") { menu = false; vm.push(Route.Organise) }
                            MoreItem("Smart organisation", "more_org") { menu = false; vm.push(Route.Organisation) }
                            MoreItem("All media (Gallery)", "more_gallery") { menu = false; vm.push(Route.Gallery(0)) }
                            MoreItem("Settings", "more_settings") { menu = false; vm.push(Route.Settings) }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).testTag("homeList"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Warns when photo access is missing or limited.
            item { AccessBanner(vm, access) }

            // ---- storage overview
            item { StorageOverview(vm) }

            // ---- quick actions
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickAction(Icons.Filled.CleaningServices, Brand.Green, "Clean up", Modifier.weight(1f), "qa_clean") { vm.push(Route.CleanUp) }
                    QuickAction(Icons.Filled.ContentCopy, Brand.Purple, "Duplicates", Modifier.weight(1f), "qa_dups") { vm.openCleanup(Route.Duplicates) }
                    QuickAction(Icons.Filled.InsertDriveFile, Brand.Amber, "Large files", Modifier.weight(1f), "qa_large") { vm.openCleanup(Route.LargeFiles) }
                    QuickAction(Icons.Filled.VideoLibrary, Brand.ChartVideos, "Video review", Modifier.weight(1f), "qa_videos") { vm.push(Route.VideoReview) }
                }
            }

            // ---- scan status, only when there is something to do
            val needsScan = vm.scanning || vm.scanHistory.isEmpty() || a.pendingScan + a.pendingHash > 0
            if (needsScan && vm.media.isNotEmpty()) item { ScanCard(vm) }

            // ---- Smart Categories: compact grid, 3 columns (2 on narrow screens)
            val top = m.categories.filter { it.isTop && it.enabled && (m.groups[it.key]?.items?.size ?: 0) > 0 }
            item {
                Row(Modifier.fillMaxWidth().testTag("homeCategories"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Smart Categories", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.semantics { heading() })
                        Text(if (top.isEmpty()) "Fill in after the photo scan" else "${top.size} with items", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.push(Route.SmartCategories) }, modifier = Modifier.testTag("homeCategoriesAll")) { Text("View all") }
                    IconButton(onClick = { catsOpen = !catsOpen }, modifier = Modifier.testTag("homeCategoriesToggle")) {
                        Icon(if (catsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (catsOpen) "Collapse Smart Categories" else "Expand Smart Categories")
                    }
                }
            }
            if (catsOpen && top.isNotEmpty()) item {
                BoxWithConstraints {
                    val cols = SmartGridLayout.columns(maxWidth.value)
                    val shown = if (catsAll) top else top.take(cols * 2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shown.chunked(cols).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { c ->
                                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                                        CompactCategoryTile(m, c) { vm.push(Route.SmartCategoryDetail(c.key)) }
                                    }
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (top.size > cols * 2) TextButton(onClick = { catsAll = !catsAll }, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("homeCategoriesMore")) {
                            Text(if (catsAll) "Show less" else "Show ${top.size - shown.size} more")
                        }
                    }
                }
            }

            // ---- Recently Added
            item {
                SectionTitle("Recently Added") {
                    TextButton(onClick = { vm.push(Route.AlbumDetail(AlbumRef.Smart("recent"))) }, modifier = Modifier.testTag("homeRecentAll")) { Text("View all") }
                }
            }
            item {
                if (recent.isEmpty()) EmptyLine(if (vm.loading) "Reading your library…" else "No photos to show yet.")
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(recent, key = { it.media.uri }) { p ->
                        Thumb(p, Modifier.size(84.dp), px = 240) { vm.push(Route.PhotoDetail(p.media.uri)) }
                    }
                }
            }

            // ---- Recent Videos (open the built-in player)
            if (vm.includeVideos) {
                item {
                    SectionTitle("Recent Videos") {
                        TextButton(onClick = { vm.selectTab(Tabs.VIDEOS) }, modifier = Modifier.testTag("homeVideosAll")) { Text("View all") }
                    }
                }
                item {
                    if (videos.isEmpty()) EmptyLine(if (vm.loading) "Reading your library…" else "No videos in the chosen folders.")
                    else {
                        val strip = videos.take(15)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(strip, key = { it.media.uri }) { p ->
                                Thumb(p, Modifier.width(132.dp).height(84.dp), px = 320) { vm.push(Route.VideoPlayer(p.media.uri, strip.map { it.media.uri })) }
                            }
                        }
                    }
                }
            }
            // Ad banner (only after consent).
            item { BannerAd(Modifier.padding(top = 4.dp)) }
        }
    }
}

/** One entry of Home's More menu. */
@Composable
private fun MoreItem(label: String, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, modifier = Modifier.testTag(tag))
}

/** Grey one-line note for empty strips. */
@Composable
private fun EmptyLine(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
}

/** Photos, videos, media size, and phone storage used/free, in one compact card. */
@Composable
private fun StorageOverview(vm: AppViewModel) {
    val b = vm.analysis.breakdown
    val d = vm.device
    AppCard(onClick = { vm.push(Route.Insights) }, padding = 14.dp, modifier = Modifier.testTag("storageOverview")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("%,d".format(b.photoCount + b.screenshotCount), "Photos", Modifier.weight(1f))
            StatPill("%,d".format(b.videoCount), "Videos", Modifier.weight(1f))
            StatPill(formatBytes(b.totalBytes), "Media", Modifier.weight(1f))
        }
        if (d != null) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { d.usedFraction },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            Spacer(Modifier.height(6.dp))
            Row {
                Text("Phone ${(d.usedFraction * 100).toInt()}% used · ${formatBytes(d.usedBytes)} of ${formatBytes(d.totalBytes)}", fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("${formatBytes(d.freeBytes)} free", fontSize = 13.sp, color = Brand.Green, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!vm.allFolders && vm.selectedFolders.isNotEmpty()) {
            Text(
                "Counting ${plural(vm.selectedFolders.size, "chosen folder")}.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** A small square action with an icon and a label (at least 48 dp tall). */
@Composable
private fun QuickAction(icon: ImageVector, tint: Color, label: String, modifier: Modifier, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 72.dp).testTag(tag),
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 14.sp)
        }
    }
}

/** Shown when access is missing or limited to selected photos. */
/** Banner shown when access is off or limited, with buttons to fix it. */
@Composable
fun AccessBanner(vm: AppViewModel, access: AccessActions) {
    when (vm.access) {
        Access.NONE -> Banner("Photo access is off, so there is nothing to show. Allow access to scan your photos.", Brand.Red) {
            Button(onClick = if (access.permanentlyDenied) access.openSettings else access.request) {
                Text(if (access.permanentlyDenied) "Open Settings" else "Allow access")
            }
        }
        Access.LIMITED -> Banner(
            "You've allowed only selected photos, so results cover just those ${vm.media.size} items, not your whole phone.",
            Brand.Amber,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = access.request) { Text("Select more") }
                Button(onClick = access.openSettings) { Text("Allow all") }
            }
        }
        Access.FULL -> {}
    }
}

/** Scan progress, or when the last scan ran, with Scan / Stop. */
@Composable
fun ScanCard(vm: AppViewModel) {
    /** Clean-up results. */
    val a = vm.analysis
    /** The most recent scan in history. */
    val last: ScanHistoryEntity? = vm.scanHistory.firstOrNull()
    AppCard {
        if (vm.scanning) {
            val stage = when (vm.scanStage) {
                1 -> "Checking for identical copies"
                2 -> "Analysing photos"
                3 -> "Organising: categories, screenshots and documents"
                else -> "Getting ready"
            }
            Text(stage, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (vm.scanTotal == 0) 0f else vm.scanDone / vm.scanTotal.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (vm.scanTotal > 0) "${vm.scanDone} of ${vm.scanTotal} · keeps going if you leave the app" else "Starting…",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.stopScan() }) { Text("Stop") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            last == null -> "Not scanned yet"
                            else -> "Last scan " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last.startTime))
                        },
                        fontWeight = FontWeight.Bold,
                    )
                    val note = when {
                        a.pendingHash > 0 || a.pendingScan > 0 ->
                            "${a.pendingScan + a.pendingHash} items still to check. Scan to finish."
                        last?.status == "INTERRUPTED" || last?.status == "CANCELLED" -> "The last scan stopped early. Scan again to resume."
                        last == null -> "Scan to organise your photos and find copies, similar and blurred photos."
                        else -> "Up to date."
                    }
                    Text(note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { vm.startScan() }, enabled = vm.media.isNotEmpty()) {
                    Text(if (last == null) "Scan" else "Scan now")
                }
            }
        }
    }
}
