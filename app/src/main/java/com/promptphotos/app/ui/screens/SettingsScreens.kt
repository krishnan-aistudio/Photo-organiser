/*
  FILE OVERVIEW
  Settings (as a tab or a screen), the folder picker and the in-app privacy policy.
*/

@file:OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.BuildConfig
import com.promptphotos.app.Route
import com.promptphotos.app.ads.Ads
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.findActivity
import com.promptphotos.app.ui.openAppSettings

private const val SUPPORT_URL = "https://github.com/krishnan-aistudio/photo-organiser/issues"

/** A titled card grouping settings. */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
    AppCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
}

/** A setting with a switch. */
@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** A tappable setting row. */
@Composable
private fun LinkRow(title: String, sub: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** All settings; shown as a tab or as a full screen ([asTab]). */
@Composable
fun SettingsScreen(vm: AppViewModel, asTab: Boolean = false) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(vm.apiKey) }
    var model by remember { mutableStateOf(vm.model) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = {
            if (asTab) TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            ) else BackTopBar("Settings", { vm.pop() })
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Light / dark / follow the phone.
            SettingsSection("Theme") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "Light", 2 to "Dark", 0 to "Follow phone").forEach { (v, t) ->
                        FilterChip(vm.theme == v, { vm.setThemeMode(v) }, { Text(t) })
                    }
                }
            }

            // Auto-organise new photos and the organisation status.
            SettingsSection("Smart organisation") {
                SwitchRow(
                    "Organise new photos automatically",
                    "When a photo is taken or saved, sort it in the background (after your first scan). Runs on this phone only.",
                    vm.autoOrganise,
                ) { vm.updateAutoOrganise(it) }
                LinkRow("Organisation status", "Scanned, categorised and pending photos; clear or redo the results") { vm.push(Route.Organisation) }
            }

            // Text in pictures (OCR) is read only when the user asks.
            SettingsSection("Text in photos (OCR)") {
                Text(
                    "Scans don't read text, to save time and battery. Read it when you need receipts, payment screenshots or text search. " +
                        "You can also read one photo from its details, or a selection from the Photos tab.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (vm.readingText) {
                    Text(if (vm.readTotal > 0) "Reading text: ${vm.readDone} of ${vm.readTotal}" else "Reading text…", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { vm.stopReadingText() }, modifier = Modifier.testTag("stopReadText")) { Text("Stop") }
                } else {
                    Button(onClick = { vm.readAllText() }, modifier = Modifier.testTag("readAllText")) { Text("Read text in all photos") }
                }
            }

            // Videos, folders, large-file size, auto-scan, scan now, clear scan data.
            SettingsSection("Scan preferences") {
                SwitchRow("Include videos", "Count, check and organise videos too.", vm.includeVideos) { vm.setVideos(it) }
                LinkRow(
                    "Folders",
                    if (vm.allFolders || vm.selectedFolders.isEmpty()) "Whole phone" else "${vm.selectedFolders.size} chosen",
                ) { vm.push(Route.Folders) }
                Text("Large files start at", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 25, 50, 100).forEach { mb -> FilterChip(vm.largeThresholdMb == mb, { vm.setLargeThreshold(mb) }, { Text("$mb MB") }) }
                }
                HorizontalDivider()
                SwitchRow(
                    "Auto-scan",
                    "Check for new photos once a day while the phone is charging. Never deletes anything.",
                    vm.autoScan,
                ) { vm.setAuto(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.startScan(); Toast.makeText(ctx, "Scan started", Toast.LENGTH_SHORT).show() }) { Text("Scan now") }
                    OutlinedButton(onClick = {
                        vm.clearIndex()
                        Toast.makeText(ctx, "Scan data cleared. Your photos were not touched.", Toast.LENGTH_LONG).show()
                    }) { Text("Clear scan data") }
                }
            }

            if (Build.VERSION.SDK_INT >= 30) {
                // Recycle bin choice (Android 11+ only).
                SettingsSection("Deleting") {
                    SwitchRow(
                        "Use the recycle bin",
                        "Recommended. Deleted items can be restored for about 30 days. Turn off to delete immediately.",
                        vm.useRecycleBin,
                    ) { vm.setRecycleBin(it) }
                }
            }

            // Optional Claude API key and model.
            SettingsSection("Smart prompts (optional)") {
                Text(
                    "With a Claude API key, \"Organise with a prompt\" understands free-form requests. Only your prompt and a " +
                        "text summary (labels, folder names, dates, counts) are sent — never photos. Without a key, simple keyword matching is used.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Claude API key") }, placeholder = { Text("sk-ant-…") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { vm.saveClaude(key, model); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show() }) { Text("Save") }
            }

            // Privacy policy, ad choices and photo access.
            SettingsSection("Privacy") {
                Text(
                    "Labels, text in pictures (OCR), categories and document details are worked out on this phone with Google ML Kit " +
                        "and kept in the app's private storage. Photos are never uploaded.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinkRow("Clear or redo smart data", "Remove labels, text and categories, or sort photos again") { vm.push(Route.Organisation) }
                LinkRow("Privacy policy", "What the app reads, what stays on your phone, and ads") { vm.push(Route.Privacy) }
                LinkRow("Photo access", "Change or revoke access in Android settings") { ctx.openAppSettings() }
                if (BuildConfig.ADS_ENABLED && Ads.privacyOptionsRequired.value) {
                    LinkRow("Ad privacy choices", "Change your advertising consent") { ctx.findActivity()?.let { Ads.showPrivacyOptions(it) } }
                }
            }

            // Help and support.
            SettingsSection("Help & support") {
                Text(
                    "Scan finds identical copies (by content), similar shots and blurred photos. Nothing is deleted until you review and confirm in Android's dialog. " +
                        "Albums never move your files.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinkRow("Report a problem or ask a question", SUPPORT_URL) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL))) } catch (_: Exception) { }
                }
            }

            // Version.
            SettingsSection("About") {
                Text("Photo-Organiser – Photo Organiser & Cleaner", fontWeight = FontWeight.SemiBold)
                Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(TAGLINE, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(1.dp))
        }
    }
}

// ------------------------------------------------------------------ Folders

/** Choose the whole phone or specific folders to scan and organise. */
@Composable
fun FoldersScreen(vm: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addPickedFolder(DocumentsContract.getTreeDocumentId(uri))
    }
    val known = vm.allFolderCounts.map { it.first }.toSet()
    val picked = vm.selectedFolders.filter { it !in known }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { BackTopBar("Choose folders", { vm.pop() }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Whole phone", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Include every photo and video the app can see", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = vm.allFolders, onCheckedChange = { vm.useWholePhone(it) })
                }
                OutlinedButton(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Pick a folder path…") }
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

/** One folder with its item count and a checkbox. */
@Composable
private fun FolderRow(label: String, count: Int?, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked && enabled, onCheckedChange = { onToggle() })
        Text(label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count != null) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
    }
}

// ------------------------------------------------------------------ Privacy policy

/** The privacy policy text shown in the app (keep in step with PRIVACY_POLICY.md). */
val PRIVACY_POLICY: List<Pair<String, String>> = listOf(
    "Summary" to "Photo-Organiser analyses your photos and videos on your phone. Your photos are never uploaded to any server, and the app has no account or cloud storage.",
    "What the app reads" to "With your permission, the app reads the photos and videos Android lets it see (all of them, or only those you select on Android 14 and newer). " +
        "It uses: file name, size, date taken and modified, width and height, folder, video length, and small thumbnails made by Android.",
    "What it works out, on the phone" to "From each thumbnail: a 64-bit look-alike fingerprint, a sharpness estimate, descriptive labels (Google ML Kit, running offline on the phone) and any readable text. " +
        "For files that share a size with another file, a SHA-256 fingerprint of the file contents to confirm identical copies. " +
        "For Smart Categories it also reads each image's own metadata (camera and software EXIF tags, XMP and C2PA Content Credentials) to tell whether the file says it was made or edited with AI. Pixels are not used for that. " +
        "For videos: length, resolution, bitrate, frame rate, sound, encoder, the same metadata, and a fingerprint of three tiny frames to suggest possible duplicates; the player remembers where you stopped.",
    "Where it is stored" to "In the app's private database on your phone. It never contains copies of your photos. Clear it any time in Settings → Clear scan data, or by uninstalling the app.",
    "Deleting" to "The app deletes nothing by itself. Files are only removed after you review them and confirm in Android's own dialog. On Android 11 and newer they go to the recycle bin first by default.",
    "Optional Claude prompts" to "Only if you add your own Claude API key: when you organise with a prompt, your prompt and a text summary of labels, folder names, dates and counts are sent to Anthropic's API over an encrypted connection. Photos, thumbnails and fingerprints are never sent.",
    "Advertising" to "The free app shows banner ads from Google AdMob on the Albums and Insights screens only. Google may collect device identifiers and usage data for ads; where the law requires it (EEA, UK) you are asked for consent first and can change it in Settings → Ad privacy choices. Ads never see your photos.",
    "What is not collected" to "No account, name, email, contacts or location. The app does not log file names or photo details to any analytics or crash service.",
    "Children" to "The app is not directed at children under 13.",
    "Changes and contact" to "This policy may be updated with new versions of the app. Questions: $SUPPORT_URL",
)

/** Shows the privacy policy. */
@Composable
fun PrivacyPolicyScreen(vm: AppViewModel) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { BackTopBar("Privacy policy", { vm.pop() }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(PRIVACY_POLICY) { (h, body) ->
                Column {
                    Text(h, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(body, fontSize = 14.sp)
                }
            }
            item { TextButton(onClick = { vm.pop() }) { Text("Done") } }
        }
    }
}
