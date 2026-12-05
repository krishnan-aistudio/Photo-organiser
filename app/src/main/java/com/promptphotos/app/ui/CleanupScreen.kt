@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.promptphotos.app.ui

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.DupGroup
import com.promptphotos.app.Photo
import com.promptphotos.app.formatBytes

@Composable
internal fun CleanupScreen(vm: AppViewModel, onPhoto: (Photo) -> Unit) {
    val photos = remember(vm.media, vm.indexVersion, vm.allFolders, vm.selectedFolders, vm.includeVideos) { vm.photosInScope() }
    val markedItems = remember(vm.marked, vm.media) { vm.markedItems() }
    val markedSize = markedItems.sumOf { it.size }
    LaunchedEffect(vm.hasPermission) { if (vm.hasPermission && Build.VERSION.SDK_INT >= 30) vm.loadTrash() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Clean up", fontWeight = FontWeight.Bold) }) },
        bottomBar = {
            if (markedItems.isNotEmpty()) {
                Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                    Button(
                        onClick = { vm.deleteMarked() },
                        modifier = Modifier.fillMaxWidth().padding(12.dp).height(52.dp),
                    ) {
                        Text("Delete ${markedItems.size} selected · ${formatBytes(markedSize)}", fontSize = 16.sp)
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { StorageCard(photos) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.findDuplicates() },
                        enabled = !vm.cleanupRunning && photos.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        if (vm.cleanupRunning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text(if (vm.cleanupDone) "Check again" else "Find duplicates & similar shots", fontSize = 16.sp)
                    }
                    if (vm.cleanupStatus.isNotBlank()) {
                        Text(vm.cleanupStatus, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                    Text(
                        "Nothing is deleted until you confirm in Android's own dialog. Organising never touches your files.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (vm.cleanupDone) {
                item {
                    val freeable = vm.exactGroups.sumOf { g -> g.items.sumOf { it.media.size } - g.keep.media.size }
                    SectionHeader(
                        "Exact copies · ${vm.exactGroups.size} groups",
                        if (vm.exactGroups.isEmpty()) "No identical files found."
                        else "${formatBytes(freeable)} can be freed. Extra copies are selected for you; the best copy is kept.",
                    )
                }
                items(vm.exactGroups, key = { it.id }) { g -> GroupCard(g, vm, onPhoto) }

                item {
                    SectionHeader(
                        "Similar shots · ${vm.similarGroups.size} groups",
                        if (vm.similarGroups.isEmpty()) "No look-alike photos found."
                        else "Bursts and retakes. Tap the ones you don't need — nothing is selected for you.",
                    )
                }
                items(vm.similarGroups, key = { it.id }) { g -> GroupCard(g, vm, onPhoto) }
            }

            if (Build.VERSION.SDK_INT >= 30) item { RecycleBinCard(vm) }
        }
    }
}

@Composable
private fun SectionHeader(title: String, sub: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(sub, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StorageCard(photos: List<Photo>) {
    val total = photos.sumOf { it.media.size }
    val rows = listOf(
        "Photos" to photos.filter { !it.media.isVideo && !it.media.isScreenshot },
        "Videos" to photos.filter { it.media.isVideo },
        "Screenshots" to photos.filter { it.media.isScreenshot },
    )
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(formatBytes(total), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondary)
            Text("${photos.size} items in the chosen folders", color = MaterialTheme.colorScheme.onSecondary.copy(alpha = .75f), fontSize = 14.sp)
            rows.forEach { (label, list) ->
                val size = list.sumOf { it.media.size }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text("$label · ${list.size}", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondary, fontSize = 14.sp)
                        Text(formatBytes(size), color = MaterialTheme.colorScheme.onSecondary, fontSize = 14.sp)
                    }
                    LinearProgressIndicator(
                        progress = { if (total == 0L) 0f else size / total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupCard(g: DupGroup, vm: AppViewModel, onPhoto: (Photo) -> Unit) {
    val allMarked = g.items.all { it.media.uri in vm.marked }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (g.exact) "${g.items.size} identical copies · ${formatBytes(g.items.sumOf { it.media.size })}"
                    else "${g.items.size} similar shots",
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.keepBestOnly(g) }) { Text("Keep best only") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(g.items, key = { it.media.uri }) { p -> PickTile(p, p === g.keep, p.media.uri in vm.marked, { vm.toggleMark(p.media.uri) }, { onPhoto(p) }) }
            }
            if (allMarked) {
                Text("Every copy is selected — none will be kept.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
            Text("Tap to select · press and hold to view", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PickTile(p: Photo, best: Boolean, marked: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val red = MaterialTheme.colorScheme.primary
    Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.size(112.dp).clip(RoundedCornerShape(8.dp))
                .border(if (marked) 3.dp else 0.dp, if (marked) red else Color.Transparent, RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .combinedClickable(onClick = onToggle, onLongClick = onOpen),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(320).build(),
                contentDescription = p.media.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val badge = when {
                marked -> "Delete"
                best -> "Best"
                else -> null
            }
            if (badge != null) {
                Text(
                    badge, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                        .background(if (marked) red else Color(0xCC1B7F3B), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (p.media.isVideo) {
                Text(
                    "▶", color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                        .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                )
            }
        }
        Text(formatBytes(p.media.size), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(p.media.folderLabel, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecycleBinCard(vm: AppViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Recycle bin", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (vm.trashed.isEmpty()) {
                Text("Empty. Items you delete here can be restored for about 30 days.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    "${vm.trashed.size} items · ${formatBytes(vm.trashed.sumOf { it.size })}. Android deletes them for good after about 30 days.",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.restoreAll() }) { Text("Restore all") }
                    OutlinedButton(onClick = { vm.emptyBin() }) { Text("Delete now") }
                }
            }
        }
    }
}
