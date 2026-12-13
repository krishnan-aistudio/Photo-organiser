/*
  FILE OVERVIEW
  The Home tab: storage summary, organisation progress, smart album cards, the "Clean Up Now" hero,
  recent photos, clean-up recommendations, scan status and a banner ad. Also the access banner and
  the scan card used elsewhere.
*/

@file:OptIn(ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AlbumRef
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Tabs
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.Route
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
import com.promptphotos.app.ui.components.StorageRing
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Home tab content (a scrolling list of cards). */
@Composable
fun HomeTab(vm: AppViewModel, access: AccessActions) {
    /** Clean-up results. */
    val a = vm.analysis
    /** The 15 newest photos. */
    val recent = remember(vm.photos) { vm.photos.sortedByDescending { it.media.dateTaken }.take(15) }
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
                actions = { IconButton(onClick = { vm.push(Route.Insights) }) { Icon(Icons.Filled.PieChart, contentDescription = "Storage insights") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Warns when photo access is missing or limited.
            item { AccessBanner(vm, access) }

            // Storage
            // Storage card: ring with used/total/free.
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val d = vm.device
                        if (d != null) {
                            StorageRing(d.usedFraction, "${(d.usedFraction * 100).toInt()}%", "Storage used")
                            Column(Modifier.padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Used ${formatBytes(d.usedBytes)}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                Text("Total ${formatBytes(d.totalBytes)}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Free ${formatBytes(d.freeBytes)}", fontSize = 15.sp, color = Brand.Green, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Text("Phone storage information isn't available on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val b = a.breakdown
                        StatPill("${b.photoCount + b.screenshotCount}", "Photos", Modifier.weight(1f))
                        StatPill("${b.videoCount}", "Videos", Modifier.weight(1f))
                        StatPill(formatBytes(b.totalBytes), "Media size", Modifier.weight(1f))
                    }
                    if (!vm.allFolders && vm.selectedFolders.isNotEmpty()) {
                        Text(
                            "Counting ${plural(vm.selectedFolders.size, "chosen folder")}.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    TextButton(onClick = { vm.push(Route.Insights) }, modifier = Modifier.padding(top = 2.dp)) { Text("Storage insights") }
                }
            }

            // Smart organisation
            // Smart organisation progress.
            item { OrganisationCard(vm) }

            // Smart albums
            // Smart albums preview.
            item {
                SectionTitle("Smart Albums") {
                    TextButton(onClick = { vm.tab = Tabs.ALBUMS }) { Text("See all") }
                }
            }
            item {
                val shown = remember(vm.smartAlbums) {
                    HOME_ALBUMS.mapNotNull { k -> SmartAlbums.byKey(k)?.let { it to vm.smartItems(k) } }.filter { it.second.isNotEmpty() }
                }
                if (shown.isEmpty()) {
                    Text(
                        if (vm.loading) "Reading your library…" else "Albums appear here as photos are organised.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(shown, key = { it.first.key }) { (sa, list) ->
                            AlbumTile(sa.name, list.size, list.firstOrNull(), Modifier.width(150.dp), list.sumOf { it.media.size }) {
                                vm.push(Route.AlbumDetail(AlbumRef.Smart(sa.key)))
                            }
                        }
                    }
                }
            }

            // Clean Up Now
            // "Clean Up Now" hero card.
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.heroGradient)
                        .clickable { vm.tab = Tabs.CLEAN }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Clean Up Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text(
                            if (a.exactBytes > 0) "${formatBytes(a.exactBytes)} in identical copies, plus similar photos and large files."
                            else "Find duplicates, similar photos and large files.",
                            color = Color.White.copy(alpha = .9f), fontSize = 14.sp,
                        )
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open Clean Up", tint = Color.White)
                    }
                }
            }

            // Recent photos
            // Recent photos strip.
            item {
                SectionTitle("Recent photos") {
                    TextButton(onClick = { vm.push(Route.AlbumDetail(AlbumRef.Smart("recent"))) }) { Text("Recently added") }
                }
            }
            item {
                if (recent.isEmpty()) {
                    Text(
                        if (vm.loading) "Reading your library…" else "No photos to show yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recent, key = { it.media.uri }) { p ->
                            Thumb(p, Modifier.size(92.dp)) { vm.push(Route.PhotoDetail(p.media.uri)) }
                        }
                    }
                }
            }
            // Cleanup recommendations, then the scan status.
            // Clean-up suggestions with the space they can free.
            item { RecommendationsCard(vm, vm.storage) }
            item { SectionTitle("Scan status") }
            item { ScanCard(vm) }
            // Ad banner (only after consent).
            item { BannerAd(Modifier.padding(top = 4.dp)) }
        }
    }
}

/** Smart albums shown on Home, in this order, when they have something in them. */
/** Smart albums shown on Home, in this order (empty ones are hidden). */
private val HOME_ALBUMS = listOf("recent", "screenshots", "documents", "receipts", "family", "travel", "food", "favourites", "best", "videos")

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
