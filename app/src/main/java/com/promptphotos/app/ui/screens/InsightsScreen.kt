/*
  FILE OVERVIEW
  Storage insights: donut chart of storage use, photo insights, storage by type, recommendations,
  scan history and clean-up history.
*/

@file:OptIn(ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.Tabs
import com.promptphotos.app.ui.components.ProFeature
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ads.BannerAd
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.work.ScanTimingReport
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.CategoryTile
import com.promptphotos.app.ui.components.DonutChart
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.LegendRow
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.Segment
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Insights content; shown as a tab or as a full screen ([asScreen]). */
@Composable
fun InsightsTab(vm: AppViewModel, asScreen: Boolean = false) {
    val a = vm.analysis
    val b = a.breakdown
    val d = vm.device
    val segments = buildList {
        add(Segment("Photos", b.photoBytes, Brand.ChartPhotos))
        add(Segment("Videos", b.videoBytes, Brand.ChartVideos))
        add(Segment("Screenshots", b.screenshotBytes, Brand.ChartShots))
        if (d != null) {
            add(Segment("Apps & other files", d.otherUsed(b), Brand.ChartOther))
            add(Segment("Free", d.freeBytes, Brand.ChartFree))
        }
    }
    val when_ = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar (with Back when shown as a screen).
        topBar = {
            if (asScreen) BackTopBar("Storage Insights", { vm.pop() }, pro = ProFeature.STORAGE_INSIGHTS.isPro)
            else TopAppBar(
                title = { Text("Storage Insights", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DonutChart(
                            segments,
                            center = formatBytes(d?.totalBytes ?: b.totalBytes),
                            centerSub = if (d != null) "Total storage" else "Your media",
                        )
                        Column(Modifier.padding(start = 14.dp).weight(1f)) {
                            segments.forEach { LegendRow(it.color, it.label, formatBytes(it.bytes)) }
                        }
                    }
                    Text(
                        "Photos, videos and screenshots count only what this app can see" +
                            (if (!vm.allFolders && vm.selectedFolders.isNotEmpty()) " in your chosen folders" else "") +
                            ". \"Apps & other files\" is everything else on the phone; other apps' private files can't be read. " +
                            "Gallery Organiser itself uses ${formatBytes(vm.appDataBytes)}.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }

            // Counts and sizes of photos, videos and screenshots.
            item { SectionTitle("Photo Insights") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CategoryTile(Icons.Filled.ContentCopy, Brand.Purple, "Duplicates", formatBytes(a.exactBytes), plural(a.exactFiles, "extra copy", "extra copies"), Modifier.weight(1f)) {
                            vm.openCleanup(Route.Duplicates)
                        }
                        CategoryTile(Icons.Filled.Collections, Brand.Blue, "Similar photos", formatBytes(a.similarBytes), plural(a.similar.size, "group"), Modifier.weight(1f)) {
                            vm.openCleanup(Route.Similar)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CategoryTile(Icons.Filled.InsertDriveFile, Brand.Amber, "Large files", formatBytes(a.largeBytes), plural(a.large.size, "file"), Modifier.weight(1f)) {
                            vm.openCleanup(Route.LargeFiles)
                        }
                        CategoryTile(Icons.Filled.BlurOn, Brand.ChartVideos, "Blurred photos", formatBytes(a.blurredBytes), plural(a.blurred.size, "photo"), Modifier.weight(1f)) {
                            vm.openCleanup(Route.Blurred)
                        }
                    }
                }
            }

            // Storage by type. These overlap (a screenshot can also be a document), so they are not added up.
            vm.storage?.let { r ->
                // Duplicates, similar photos, large files and documents by size.
                item { SectionTitle("Storage by type") }
                item {
                    AppCard {
                        LegendRow(Brand.ChartPhotos, "Photos", formatBytes(r.photoBytes))
                        LegendRow(Brand.ChartVideos, "Videos", formatBytes(r.videoBytes))
                        LegendRow(Brand.ChartShots, "Screenshots", formatBytes(r.screenshotBytes))
                        LegendRow(Brand.Purple, "Duplicate copies (extra)", formatBytes(r.duplicateBytes))
                        LegendRow(Brand.Blue, "Similar photos (not recommended)", formatBytes(r.similarBytes))
                        LegendRow(Brand.Amber, "Large files", formatBytes(r.largeBytes))
                        LegendRow(Brand.Cyan, "Documents & receipts", formatBytes(r.documentBytes))
                        Text(
                            "These groups overlap, so they don't add up to a total.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            item { RecommendationsCard(vm, vm.storage) }

            // Recent scans.
            item { SectionTitle("Scan history") }
            if (vm.scanHistory.isEmpty()) {
                item { Text("No scans yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(vm.scanHistory.take(5), key = { "s${it.id}" }) { s ->
                AppCard(padding = 12.dp) {
                    Row {
                        Text(when_.format(Date(s.startTime)), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            s.status.lowercase().replaceFirstChar { it.uppercase() },
                            color = when (s.status) { "COMPLETED" -> Brand.Green; "RUNNING" -> Brand.Blue; else -> Brand.Amber },
                            fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        )
                    }
                    Text(
                        "${s.filesScanned} analysed · ${s.filesHashed} checked for copies · ${plural(s.groupsFound, "group")} · ${formatBytes(s.bytesIdentified)}" +
                            if (s.errors > 0) " · ${s.errors} unreadable" else "",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ScanSpeedDetails(s.id, s.status)
                }
            }
            if (vm.cleanupHistory.isNotEmpty()) {
                // Recent deletions.
                item { SectionTitle("Clean-up history") }
                items(vm.cleanupHistory.take(5), key = { "c${it.id}" }) { c ->
                    AppCard(padding = 12.dp) {
                        Text(when_.format(Date(c.createdAt)), fontWeight = FontWeight.SemiBold)
                        Text(
                            "${c.deletedCount} of ${c.requestedCount} ${if (c.toRecycleBin) "moved to bin" else "deleted"} · ${formatBytes(c.bytesFreed)}" +
                                if (c.failedCount > 0) " · ${c.failedCount} not deleted" else "",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // Ad banner (only after consent).
            item { BannerAd() }
        }
    }
}

/**
 * Speed details of one scan: time per photo, and how long each step took (slowest first), so a slow
 * scan shows which step is slow. Tap to open or close. Shows nothing for scans recorded before this.
 */
@Composable
private fun ScanSpeedDetails(scanId: Long, status: String) {
    val ctx = LocalContext.current
    /** Read again when the scan finishes (or Smart Categories add their steps). */
    val report = remember(scanId, status) { ScanTimingReport.load(ctx, scanId) } ?: return
    var open by remember(scanId) { mutableStateOf(false) }
    val summary = buildString {
        if (report.analysed > 0) append("${report.perItemMs} ms per photo · ")
        append("took ${formatDuration(report.totalMs)}")
        append(" · ${report.workers} at a time on ${report.cores} cores")
        if (report.visual) append(" · Better photo sorting on")
    }
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(top = 6.dp)) {
        Text(
            (if (open) "Speed details ▲  " else "Speed details ▼  ") + summary,
            fontSize = 12.sp, color = Brand.Blue, fontWeight = FontWeight.SemiBold,
        )
        if (open) {
            report.lines().forEach { line ->
                Text(line, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "Steps run side by side, so their times add up to more than the scan took.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
