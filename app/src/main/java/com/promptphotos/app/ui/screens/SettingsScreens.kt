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
                    null,
                    vm.autoOrganise,
                ) { vm.updateAutoOrganise(it) }
                LinkRow("Organisation status", null) { vm.push(Route.Organisation) }
            }

            // Text in pictures (OCR) is read only when the user asks.
            SettingsSection("Text in photos (OCR)") {
                if (vm.readingText) {
                    Text(if (vm.readTotal > 0) "Reading text: ${vm.readDone} of ${vm.readTotal}" else "Reading text…", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { vm.stopReadingText() }, modifier = Modifier.testTag("stopReadText")) { Text("Stop") }
                } else {
                    Button(onClick = { vm.readAllText() }, modifier = Modifier.testTag("readAllText")) { Text("Read text in all photos") }
                }
            }

            // Copies of chosen categories and albums in the user's own Google Drive.
            SettingsSection("Google Drive backup") { BackupSettings(vm) }

            // Videos, folders, large-file size, auto-scan, scan now, clear scan data.
            SettingsSection("Scan preferences") {
                SwitchRow("Include videos", null, vm.includeVideos) { vm.setVideos(it) }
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
                    "Daily, while charging",
                    vm.autoScan,
                ) { vm.setAuto(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.startScan(); Toast.makeText(ctx, "Scan started", Toast.LENGTH_SHORT).show() }) { Text("Scan now") }
                    OutlinedButton(onClick = {
                        vm.clearIndex()
                        Toast.makeText(ctx, "Scan data cleared", Toast.LENGTH_LONG).show()
                    }) { Text("Clear scan data") }
                }
            }

            if (Build.VERSION.SDK_INT >= 30) {
                // Recycle bin choice (Android 11+ only).
                SettingsSection("Deleting") {
                    SwitchRow(
                        "Use the recycle bin",
                        "Keep deleted items for 30 days",
                        vm.useRecycleBin,
                    ) { vm.setRecycleBin(it) }
                }
            }

            // Privacy policy, ad choices and photo access.
            SettingsSection("Privacy") {
                LinkRow("Clear or redo smart data", null) { vm.push(Route.Organisation) }
                LinkRow("Privacy policy", null) { vm.push(Route.Privacy) }
                LinkRow("Photo access", null) { ctx.openAppSettings() }
                if (BuildConfig.ADS_ENABLED && Ads.privacyOptionsRequired.value) {
                    LinkRow("Ad privacy choices", null) { ctx.findActivity()?.let { Ads.showPrivacyOptions(it) } }
                }
            }

            // Help and support.
            SettingsSection("Help & support") {
                LinkRow("Report a problem") {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL))) } catch (_: Exception) { }
                }
            }

            // Version.
            SettingsSection("About") {
                Text("Gallery Organiser – Photo & Video Cleaner", fontWeight = FontWeight.SemiBold)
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
                        Text("Whole phone", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = vm.allFolders, onCheckedChange = { vm.useWholePhone(it) })
                }
                OutlinedButton(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Pick a folder path…") }
                Text(
                    "Or pick folders below.",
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
    "Last updated" to "14 December 2026.",
    "In short" to "All analysis runs on the device and there is no server of ours. Your photos stay on your phone unless you turn on Google Drive backup, which copies only the categories and albums you choose to your own Google Drive. " +
        "Text in pictures is read only when you ask. Nothing is deleted without your confirmation in Android's own dialog. " +
        "Google components that use the internet: AdMob for ads, ML Kit diagnostics (no images or text), and Drive backup if you turn it on.",
    "What the app reads" to "Only the photos and videos you allow (all, or selected ones on Android 14+): file name, folder, size, type, dimensions, dates, video length, " +
        "Android's small thumbnails, a larger copy (about 1600 px) when you ask to read text, and file bytes for duplicate checks (never kept). " +
        "Not read: location, contacts, accounts on the phone, microphone or camera.",
    "Scan" to "On the phone: image labels (Google ML Kit, offline), a look-alike fingerprint, sharpness and brightness estimates, and categories. " +
        "Files with the same size get a SHA-256 checksum to confirm identical copies.",
    "Read text (OCR)" to "Only when you tap Read text for a photo, a selection or all photos. ML Kit reads the text on the phone. " +
        "It is used for search, receipts, screenshot types and Smart Categories. No numbers are read from identity documents.",
    "Smart Categories" to "Reads each image's own metadata (EXIF camera and software tags, XMP, C2PA, PNG text), not its pixels, to sort it and to tell whether the file says it was made or edited with AI.",
    "Videos" to "Length, resolution, bitrate, frame rate, sound, encoder and metadata, plus a fingerprint of three tiny frames to suggest duplicates. The player remembers where you stopped.",
    "Search, albums, history" to "Search and Organise with a prompt run on the phone. The app keeps your last 10 searches, albums you save, photos you opened (Recently viewed), favourites you mark, and a history of scans and clean-ups.",
    "Google Drive backup" to "Off until you sign in with Google. Google asks you to allow access only to files this app creates in your Drive; the app can't see anything else there. " +
        "The original photos in the categories and albums you choose (with file names, without GPS location) are uploaded over HTTPS straight to a \"Gallery Organiser\" folder in your Drive, " +
        "daily and when you tap Back up now, on Wi-Fi only unless you allow mobile data. We never receive your photos or sign-in. " +
        "The app keeps your account email, your choices and a list of uploaded photos on the phone. Category lists are not uploaded.",
    "Storage" to "Everything stays in the app's private storage on your phone; other apps can't read it and it holds no copies of your photos. " +
        "Android backup is off for this app. Data is kept until you clear it or uninstall the app.",
    "What leaves your phone" to "Never: thumbnails, fingerprints, labels, text, categories or searches. Photos and their file names only with Drive backup, only to your own Drive. " +
        "Google AdMob and its consent form may collect device identifiers (such as the advertising ID), IP address and ad interactions to show and measure ads; banners appear only on Albums and Insights. " +
        "Google ML Kit sends diagnostics to Google over HTTPS: device model and OS, app version, a per-installation ID, performance and error data, and input sizes, but not your images or text. " +
        "We use no analytics or crash reporting and receive none of this data.",
    "What we don't do" to "We don't sell or share data, build profiles, or use your photos to train any model. Signing in with Google is only for Drive backup and is optional.",
    "Your controls" to "Photo access: Android Settings → Apps → Gallery Organiser → Permissions. Folders and videos: Settings. " +
        "Text reading: only on request, with Stop. Automatic organising: Settings. Erase data: Settings → Clear scan data, Organisation → Clear derived data, or uninstall. " +
        "Ads: Settings → Ad privacy choices. Drive backup: Settings → Google Drive backup; Sign out stops it and removes the app's Drive access (copies in Drive stay until you delete them there).",
    "Deleting photos" to "Nothing is deleted by the app on its own. You review the selection and confirm in Android's dialog. On Android 11+ items go to the recycle bin for about 30 days first.",
    "Permissions" to "Photos and videos: to organise them. Notifications and foreground service: to show progress during scans, text reads and Drive backups. Internet: for ads and consent, and Drive backup if you turn it on.",
    "Security" to "Analysis is local, Drive uploads use HTTPS, data is in Android's app sandbox and protected by your phone's encryption and lock. No passwords are stored; Google Play services keeps the Drive sign-in.",
    "Children" to "The app is not directed at children under 13.",
    "Your rights and contact" to "Your data is on your phone (and, with backup, in your own Drive) and under your control. For Google's processing see policies.google.com/privacy. " +
        "Depending on where you live (for example GDPR or India's DPDP Act), you may have rights to access, correct or erase data; contact us and we'll help. " +
        "This policy may change with new versions. Contact: $SUPPORT_URL",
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
