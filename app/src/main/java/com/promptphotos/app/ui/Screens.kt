@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.Album
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.DupGroup
import com.promptphotos.app.Photo
import com.promptphotos.app.formatBytes
import java.text.DateFormat
import java.util.Date

private sealed interface Screen {
    data object Home : Screen
    data object Folders : Screen
    data object Settings : Screen
    data class AlbumView(val album: Album) : Screen
    data class PhotoView(val photo: Photo) : Screen
}

private val PRESETS = listOf(
    "Group by trip or event",
    "Separate screenshots, documents and real photos",
    "People, food, nature, pets and other",
    "Find receipts and bills",
    "Group by month",
    "Show photos of my pets",
)

/** Notification permission lets the background scan show its progress. Asked together, not required. */
private fun extraPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.POST_NOTIFICATIONS)
    Build.VERSION.SDK_INT <= 28 -> arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    else -> emptyArray()
}

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val ctx = LocalContext.current
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    fun push(s: Screen) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    BackHandler(enabled = stack.size > 1) { pop() }

    val perms = remember { mediaPermissions() }
    val askFor = remember { perms + extraPermissions() }
    fun granted() = perms.any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermission(granted())
    }
    LaunchedEffect(Unit) {
        if (granted()) vm.onPermission(true) else permLauncher.launch(askFor)
    }

    // Android's own "Allow this app to delete / move to bin?" dialog.
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onConsentResult(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(vm.consentRequest) {
        vm.consentRequest?.let { consentLauncher.launch(IntentSenderRequest.Builder(it).build()) }
    }

    var tab by remember { mutableStateOf(0) }

    when (val s = stack.last()) {
        Screen.Home -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf("Organise" to Icons.Default.Search, "Clean up" to Icons.Default.Delete, "Settings" to Icons.Default.Settings)
                        .forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(
                                selected = tab == i, onClick = { tab = i },
                                icon = { Icon(icon, contentDescription = null) }, label = { Text(label) },
                            )
                        }
                }
            },
        ) { outer ->
            Box(Modifier.padding(bottom = outer.calculateBottomPadding()).consumeWindowInsets(outer)) {
                when (tab) {
                    0 -> HomeScreen(
                        vm,
                        onAskPermission = { permLauncher.launch(askFor) },
                        onFolders = { push(Screen.Folders) },
                        onBrowseAll = { push(Screen.AlbumView(it)) },
                        onAlbum = { push(Screen.AlbumView(it)) },
                    )
                    1 -> CleanupScreen(vm, onPhoto = { push(Screen.PhotoView(it)) })
                    else -> SettingsScreen(vm, onBack = null)
                }
            }
        }
        Screen.Folders -> FoldersScreen(vm, onBack = { pop() })
        Screen.Settings -> SettingsScreen(vm, onBack = { pop() })
        is Screen.AlbumView -> AlbumScreen(s.album, onBack = { pop() }, onPhoto = { push(Screen.PhotoView(it)) })
        is Screen.PhotoView -> PhotoScreen(s.photo, onBack = { pop() })
    }
}

// ------------------------------------------------------------------ Home

@Composable
private fun HomeScreen(
    vm: AppViewModel,
    onAskPermission: () -> Unit,
    onFolders: () -> Unit,
    onBrowseAll: (Album) -> Unit,
    onAlbum: (Album) -> Unit,
) {
    val photos = remember(vm.media, vm.indexVersion, vm.allFolders, vm.selectedFolders) { vm.photosInScope() }
    val scanned = remember(photos) { vm.scannedCount(photos) }
    val needScan = remember(photos) { photos.count { it.info == null || (it.info.dhash == null && !it.media.isVideo) } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Photo Organiser", fontWeight = FontWeight.Bold) })
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!vm.hasPermission) {
                item {
                    InfoCard(
                        "Allow access to your photos",
                        "The app only reads your photos and videos to organise them. It never moves, renames or deletes files.",
                        "Allow access", onAskPermission,
                    )
                }
            }

            // Library card
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val scope = if (vm.allFolders || vm.selectedFolders.isEmpty()) "All folders"
                        else "${vm.selectedFolders.size} folder${if (vm.selectedFolders.size == 1) "" else "s"} selected"
                        Text(
                            if (vm.loading) "Reading your library…"
                            else "${photos.size} items · ${formatBytes(photos.sumOf { it.media.size })} · $scope",
                            color = MaterialTheme.colorScheme.onSecondary, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        )
                        Text(
                            "$scanned of ${photos.size} scanned on this phone",
                            color = MaterialTheme.colorScheme.onSecondary.copy(alpha = .75f), fontSize = 14.sp,
                        )
                        if (vm.scanning) {
                            LinearProgressIndicator(
                                progress = { if (vm.scanTotal == 0) 0f else vm.scanDone / vm.scanTotal.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                if (vm.scanTotal == 0) "Starting scan…"
                                else "Scanning ${vm.scanDone} of ${vm.scanTotal}. It keeps going if you leave the app.",
                                color = MaterialTheme.colorScheme.onSecondary, fontSize = 14.sp,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onFolders) {
                                Text("Choose folders", color = MaterialTheme.colorScheme.onSecondary)
                            }
                            OutlinedButton(onClick = {
                                onBrowseAll(Album("All items", "", photos.sortedByDescending { it.media.dateTaken }))
                            }, enabled = photos.isNotEmpty()) {
                                Text("Browse all", color = MaterialTheme.colorScheme.onSecondary)
                            }
                            if (vm.scanning) Button(onClick = { vm.stopScan() }) { Text("Stop") }
                            else Button(onClick = { vm.startScan() }, enabled = needScan > 0) {
                                Text(if (scanned == 0) "Scan photos" else "Scan new")
                            }
                        }
                    }
                }
            }

            // Prompt
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("How should I organise them?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = vm.prompt,
                        onValueChange = { vm.prompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("e.g. Group by trip, keep screenshots separate") },
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PRESETS.forEach { p -> SuggestionChip(onClick = { vm.prompt = p }, label = { Text(p) }) }
                    }
                    Button(
                        onClick = { vm.organize() },
                        enabled = !vm.organizing && vm.prompt.isNotBlank() && photos.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        if (vm.organizing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("Organise", fontSize = 17.sp)
                    }
                    if (vm.apiKey.isBlank()) {
                        Text(
                            "No Claude API key set, so prompts are matched by simple keywords. Add a key in Settings for smarter results.",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (scanned == 0 && photos.isNotEmpty()) {
                        Text(
                            "Tip: tap Scan photos first so the app knows what's in each picture.",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }

            // Saved views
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
                                            Icons.Default.Close, contentDescription = "Delete saved view",
                                            modifier = Modifier.size(18.dp).clickable { vm.deleteSaved(v) },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Results
            vm.result?.let { r ->
                item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            if (r.summary.isNotBlank()) Text(r.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { vm.saveCurrent() }) { Text("Save view") }
                    }
                    if (r.note.isNotBlank()) Text(r.note, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    if (r.albums.isEmpty()) Text("No photos matched. Try different words, or scan more photos.")
                } }
                items(r.albums) { a -> AlbumCard(a) { onAlbum(a) } }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, action: String, onAction: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(body)
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun AlbumCard(a: Album, onOpen: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(a.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${a.items.size}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            if (a.description.isNotBlank()) Text(a.description, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(a.items.take(12), key = { it.media.uri }) { p -> Thumb(p, Modifier.size(84.dp)) { onOpen() } }
            }
        }
    }
}

@Composable
internal fun Thumb(p: Photo, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(320).build(),
            contentDescription = p.media.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (p.media.isVideo) {
            Text(
                "▶", color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                    .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ Album

@Composable
private fun BackBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        },
    )
}

@Composable
private fun AlbumScreen(a: Album, onBack: () -> Unit, onPhoto: (Photo) -> Unit) {
    Scaffold(topBar = { BackBar("${a.name} · ${a.items.size}", onBack) }) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(a.items, key = { it.media.uri }) { p -> Thumb(p, Modifier.aspectRatio(1f)) { onPhoto(p) } }
        }
    }
}

// ------------------------------------------------------------------ Photo

@Composable
private fun PhotoScreen(p: Photo, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val uri = Uri.parse(p.media.uri)
    Scaffold(topBar = { BackBar(p.media.name, onBack) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(uri).size(1600).build(),
                contentDescription = p.media.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(8.dp)),
            )
            Text("Stored in: ${p.media.folderLabel}/", fontWeight = FontWeight.Bold)
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.media.dateTaken)) +
                    " · ${p.kind}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val labels = p.info?.labels.orEmpty()
            if (labels.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEach { (l, c) -> SuggestionChip(onClick = {}, label = { Text("$l ${(c * 100).toInt()}%") }) }
                }
            } else if (p.info == null) {
                Text("Not scanned yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.info?.text?.takeIf { it.isNotBlank() }?.let {
                Text("Text in photo", fontWeight = FontWeight.Bold)
                Text(it, fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, p.media.mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) {
                        Toast.makeText(ctx, "No gallery app found", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Open in Gallery") }
                OutlinedButton(onClick = {
                    val i = Intent(Intent.ACTION_SEND).setType(p.media.mime).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(i, "Share"))
                }) { Text("Share") }
            }
        }
    }
}

// ------------------------------------------------------------------ Folders

@Composable
private fun FoldersScreen(vm: AppViewModel, onBack: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addPickedFolder(DocumentsContract.getTreeDocumentId(uri))
    }
    val known = vm.allFolderCounts.map { it.first }.toSet()
    val picked = vm.selectedFolders.filter { it !in known }

    Scaffold(topBar = { BackBar("Choose folders", onBack) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Whole phone", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Organise every photo and video on the phone", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = vm.allFolders, onCheckedChange = { vm.useWholePhone(it) })
                }
                OutlinedButton(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Pick a folder path…")
                }
                Text(
                    "Or tick folders below. Subfolders are included. Files stay where they are.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            items(picked) { f -> FolderRow(f.ifEmpty { "Phone storage (all)" }, null, true, !vm.allFolders) { vm.toggleFolder(f) } }
            items(vm.allFolderCounts, key = { it.first }) { (f, n) ->
                FolderRow(f.trimEnd('/').ifEmpty { "Phone storage" }, n, f in vm.selectedFolders, !vm.allFolders) { vm.toggleFolder(f) }
            }
        }
    }
}

@Composable
private fun FolderRow(label: String, count: Int?, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked && enabled, onCheckedChange = { onToggle() })
        Text(label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count != null) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
    }
}

// ------------------------------------------------------------------ Settings

@Composable
private fun SettingsScreen(vm: AppViewModel, onBack: (() -> Unit)?) {
    var key by remember { mutableStateOf(vm.apiKey) }
    var model by remember { mutableStateOf(vm.model) }
    var videos by remember { mutableStateOf(vm.includeVideos) }
    var theme by remember { mutableStateOf(vm.theme) }
    val ctx = LocalContext.current

    Scaffold(topBar = {
        if (onBack != null) BackBar("Settings", onBack) else TopAppBar(title = { Text("Settings", fontWeight = FontWeight.Bold) })
    }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Claude API key", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("sk-ant-…") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
            )
            Text(
                "Get a key at console.anthropic.com. Only your prompt and a text summary of labels, folders and dates are sent to Claude — never your photos. One prompt costs well under ₹1.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Model", fontWeight = FontWeight.Bold)
            OutlinedTextField(value = model, onValueChange = { model = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Include videos", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Switch(checked = videos, onCheckedChange = { videos = it })
            }
            Text("Theme", fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Follow phone", "Light", "Dark").forEachIndexed { i, t ->
                    FilterChip(selected = theme == i, onClick = { theme = i }, label = { Text(t) })
                }
            }
            Button(onClick = {
                vm.saveSettings(key, model, videos, theme)
                Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
                onBack?.invoke()
            }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            HorizontalDivider()
            OutlinedButton(onClick = {
                vm.clearIndex()
                Toast.makeText(ctx, "Scan data cleared. Your photos were not touched.", Toast.LENGTH_SHORT).show()
            }) { Text("Clear scan data") }
            Text(
                "Organising never moves, renames or copies your files; albums are views inside the app. Files are only removed when you choose Delete in Clean up and confirm in Android's own dialog. On Android 11 and newer they go to the recycle bin first.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
