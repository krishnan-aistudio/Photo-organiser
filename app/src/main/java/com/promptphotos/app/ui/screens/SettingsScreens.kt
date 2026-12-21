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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.BuildConfig
import com.promptphotos.app.Route
import com.promptphotos.app.ads.Ads
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.VisualSort
import com.promptphotos.app.ui.components.ProBadge
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.pro.ProState
import com.promptphotos.app.domain.plural
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.WorkspacePremium
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.findActivity
import com.promptphotos.app.ui.openAppSettings

/** Google Drive backup is hidden from Settings until it is ready to offer. */
const val SHOW_DRIVE_BACKUP = false

private const val SUPPORT_URL = "https://github.com/krishnan-aistudio/photo-organiser/issues"

// ------------------------------------------------------------------ Settings

/** One row of the Settings list. [keywords] make it findable by search. */
private class SettingRow(
    val icon: ImageVector,
    val title: String,
    val tag: String,
    val keywords: String = "",
    val value: String? = null,
    val checked: Boolean? = null,
    val pro: Boolean = false,
    /** Pro feature after the free trial: the row shows a lock and only opens the Upgrade dialog. */
    val proLocked: Boolean = false,
    val onClick: () -> Unit,
)

/** A rounded white card holding rows, separated by thin dividers that start after the icon. */
@Composable
private fun SettingsGroup(rows: List<SettingRow>) {
    if (rows.isEmpty()) return
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            rows.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 60.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsRowView(r)
            }
        }
    }
}

/** Icon, label, optional value, then a switch or a chevron. */
@Composable
private fun SettingsRowView(r: SettingRow) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = r.onClick).padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp).testTag(r.tag),
    ) {
        Icon(r.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(r.title, fontSize = 17.sp, modifier = Modifier.weight(1f, fill = false))
            if (r.pro) ProBadge(Modifier.padding(start = 8.dp))
        }
        if (r.value != null) Text(
            r.value, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp).widthIn(max = 140.dp),
        )
        if (r.proLocked) {
            Icon(Icons.Outlined.Lock, contentDescription = "Pro", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 8.dp).size(20.dp))
        } else if (r.checked != null) {
            Spacer(Modifier.width(8.dp))
            Switch(checked = r.checked, onCheckedChange = { r.onClick() })
        } else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/** A pick-one dialog (theme, large-file size). */
@Composable
private fun ChoiceDialog(title: String, options: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (v, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(v); onDismiss() }.padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = v == selected, onClick = { onPick(v); onDismiss() })
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private val THEMES = listOf(3 to "Glass", 0 to "Follow phone", 1 to "Light", 2 to "Dark")
private val LARGE_SIZES = listOf(5, 10, 25, 50, 100).map { it to "$it MB" }

/** Settings: a search bar, then rows grouped into rounded cards. Details open on their own pages. */
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val b = vm.backup

    val pro = vm.proStatus
    /** After the trial a Pro row only opens the Upgrade dialog. */
    fun locked(f: ProFeature) = f.isPro && !vm.proUnlocked
    fun proTap(f: ProFeature, open: () -> Unit): () -> Unit = { if (locked(f)) vm.askUpgrade(f) else open() }
    val groups: List<List<SettingRow>> = listOf(
        // Pro status; tapping explains Upgrade. The test switches show only while PRO_TEST_MENU is on.
        buildList {
            add(SettingRow(Icons.Outlined.WorkspacePremium, "Gallery Organiser Pro", "set_pro", "pro upgrade trial subscription buy",
                when (pro.state) {
                    ProState.PAID -> "On"
                    ProState.TRIAL -> "Trial · ${plural(pro.daysLeft, "day")} left"
                    ProState.EXPIRED -> "Trial ended"
                }, pro = true) { vm.askUpgrade(ProFeature.SMART_CATEGORIES) })
            if (BuildConfig.PRO_TEST_MENU) add(
                SettingRow(Icons.Outlined.Science, "Pro test switches", "set_proTest", "pro trial testing developer") { vm.push(Route.SettingsPage(SettingsPages.PRO_TEST)) },
            )
        },
        listOf(
            SettingRow(Icons.Outlined.Folder, "Folders", "set_folders", "scan library storage",
                if (vm.allFolders || vm.selectedFolders.isEmpty()) "Whole phone" else "${vm.selectedFolders.size} chosen") { vm.push(Route.Folders) },
            SettingRow(Icons.Outlined.VideoLibrary, "Videos", "set_videos", "include scan", checked = vm.includeVideos) { vm.setVideos(!vm.includeVideos) },
            SettingRow(Icons.AutoMirrored.Outlined.InsertDriveFile, "Large file size", "set_large", "clean up big", "${vm.largeThresholdMb} MB") { picking = "large" },
        ),
        listOf(
            SettingRow(Icons.Outlined.Autorenew, "Auto-scan", "set_autoScan", "daily charging new photos", checked = vm.autoScan) { vm.setAuto(!vm.autoScan) },
            SettingRow(Icons.Outlined.AutoAwesome, "Auto-organise", "set_autoOrganise", "smart categories new photos", checked = vm.autoOrganise) { vm.updateAutoOrganise(!vm.autoOrganise) },
            SettingRow(Icons.Outlined.Insights, "Organisation status", "set_orgStatus", "smart categories redo clear") { vm.push(Route.Organisation) },
            SettingRow(Icons.Outlined.TextFields, "Read text in photos", "set_readText", "ocr receipts",
                if (vm.readingText) (if (vm.readTotal > 0) "${vm.readDone}/${vm.readTotal}" else "Reading…") else null,
                pro = ProFeature.READ_TEXT.isPro, proLocked = locked(ProFeature.READ_TEXT),
                onClick = proTap(ProFeature.READ_TEXT) { vm.push(Route.SettingsPage(SettingsPages.TEXT)) }),
            // Optional picture model (a download), so food, scenery, sports, places and events are found from the photo itself.
            SettingRow(Icons.Outlined.ImageSearch, "Better photo sorting", "set_visualSort", "picture model ai recognise food scenery sports download",
                vm.visualProgress?.let { "${(it * 100).toInt()}%" } ?: if (vm.visualSort) null else IndicText.sizeLabel(VisualSort.MODEL.bytes),
                checked = vm.visualSort, pro = ProFeature.VISUAL_SORT.isPro, proLocked = locked(ProFeature.VISUAL_SORT),
                onClick = proTap(ProFeature.VISUAL_SORT) { vm.updateVisualSort(!vm.visualSort) }),
            // ML Kit label rules (the older way of sorting by what is in the picture).
            SettingRow(Icons.AutoMirrored.Outlined.Label, "Natural sorting", "set_labelSorting", "ml kit labels smart categories sorting",
                checked = vm.labelSorting) { vm.updateLabelSorting(!vm.labelSorting) },
        ),
        // Hidden for now (SHOW_DRIVE_BACKUP); the backup code stays in place.
        if (!SHOW_DRIVE_BACKUP) emptyList() else listOf(
            SettingRow(Icons.Outlined.CloudUpload, "Google Drive backup", "set_backup", "accounts backup sign in google",
                if (b.account.isEmpty()) "Off" else b.account) { vm.push(Route.SettingsPage(SettingsPages.BACKUP)) },
        ),
        buildList {
            add(SettingRow(Icons.Outlined.Palette, "Theme", "set_theme", "dark light appearance", THEMES.firstOrNull { it.first == vm.theme }?.second) { picking = "theme" })
            if (Build.VERSION.SDK_INT >= 30) add(
                SettingRow(Icons.Outlined.Delete, "Recycle bin", "set_recycleBin", "delete restore trash", checked = vm.useRecycleBin) { vm.setRecycleBin(!vm.useRecycleBin) },
            )
        },
        buildList {
            add(SettingRow(Icons.Outlined.Policy, "Privacy policy", "set_privacy", "data") { vm.push(Route.Privacy) })
            add(SettingRow(Icons.Outlined.Lock, "Locked categories", "set_locked", "lock private fingerprint pattern password pin hide",
                if (vm.lockedCategories.isEmpty()) "Off" else "${vm.lockedCategories.size} · ${vm.lockMethod.title}", pro = ProFeature.LOCKED_CATEGORIES.isPro,
                proLocked = locked(ProFeature.LOCKED_CATEGORIES),
                onClick = proTap(ProFeature.LOCKED_CATEGORIES) { vm.push(Route.SettingsPage(SettingsPages.LOCK)) }))
            add(SettingRow(Icons.Outlined.PhotoLibrary, "Photo access", "set_access", "permission privacy") { ctx.openAppSettings() })
            if (BuildConfig.ADS_ENABLED && Ads.privacyOptionsRequired.value) add(
                SettingRow(Icons.Outlined.Campaign, "Ad choices", "set_ads", "privacy consent") { ctx.findActivity()?.let { Ads.showPrivacyOptions(it) } },
            )
            add(SettingRow(Icons.Outlined.DeleteSweep, "Clear scan data", "set_clear", "reset privacy") { confirmClear = true })
        },
        listOf(
            SettingRow(Icons.AutoMirrored.Outlined.HelpOutline, "Help & feedback", "set_help", "support report problem") {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL))) } catch (_: Exception) { }
            },
            SettingRow(Icons.Outlined.Info, "About", "set_about", "version app", BuildConfig.VERSION_NAME) { vm.push(Route.SettingsPage(SettingsPages.ABOUT)) },
        ),
    )
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) groups else groups.map { g -> g.filter { (it.title + " " + it.keywords).lowercase().contains(q) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar("Settings", { vm.pop() }) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Search bar.
            TextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear") } },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("settingsSearch"),
            )
            shown.forEach { SettingsGroup(it) }
            if (shown.all { it.isEmpty() }) Text("No results", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
        }
    }

    when (picking) {
        "theme" -> ChoiceDialog("Theme", THEMES, vm.theme, { vm.setThemeMode(it) }) { picking = null }
        "large" -> ChoiceDialog("Large file size", LARGE_SIZES, vm.largeThresholdMb, { vm.setLargeThreshold(it) }) { picking = null }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear scan data?") },
        text = { Text("Your photos are not touched.") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                vm.clearIndex()
                Toast.makeText(ctx, "Scan data cleared", Toast.LENGTH_SHORT).show()
            }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

/** Pages opened from Settings rows. */
object SettingsPages {
    const val TEXT = "text"
    const val BACKUP = "backup"
    const val ABOUT = "about"
    const val LOCK = "lock"
    const val PRO_TEST = "proTest"
}

/** A Settings detail page: text reading, Drive backup or About. */
@Composable
fun SettingsPageScreen(vm: AppViewModel, page: String) {
    if (page == SettingsPages.LOCK) { LockSettingsScreen(vm); return }
    val title = when (page) {
        SettingsPages.TEXT -> "Read text in photos"
        SettingsPages.BACKUP -> "Google Drive backup"
        SettingsPages.PRO_TEST -> "Pro test switches"
        else -> "About"
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(title, { vm.pop() }, pro = page == SettingsPages.TEXT && ProFeature.READ_TEXT.isPro) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (page) {
                        SettingsPages.TEXT -> {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("Read text while scanning", fontSize = 17.sp, modifier = Modifier.weight(1f))
                                Switch(checked = vm.scanReadsText, onCheckedChange = { vm.updateScanReadsText(it) }, modifier = Modifier.testTag("scanReadsText"))
                            }
                            Text("Screenshots, bills, tickets, IDs and saved images.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (vm.readingText) {
                                Text(if (vm.readTotal > 0) "Reading ${vm.readDone} of ${vm.readTotal}" else "Reading…", fontWeight = FontWeight.SemiBold)
                                if (vm.readTotal > 0) LinearProgressIndicator(progress = { vm.readDone / vm.readTotal.toFloat() }, modifier = Modifier.fillMaxWidth())
                                OutlinedButton(onClick = { vm.stopReadingText() }, modifier = Modifier.testTag("stopReadText")) { Text("Stop") }
                            } else {
                                Text("Runs on your phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick = { vm.readAllText() }, modifier = Modifier.testTag("readAllText")) { Text("Read text in all photos") }
                            }
                        }
                        SettingsPages.BACKUP -> BackupSettings(vm)
                        SettingsPages.PRO_TEST -> ProTestSwitches(vm)
                        else -> {
                            Text("Gallery Organiser", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (BuildConfig.ADS_ENABLED && vm.proStatus.state != ProState.PAID) Text(
                                "Ads: ${Ads.status.value}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("adStatus"),
                            )
                            Text(TAGLINE, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (page == SettingsPages.TEXT) {
                Spacer(Modifier.height(16.dp))
                TextLanguages(vm)
            }
        }
    }
}

/** Languages text is read in: English built in; Indian languages as downloads the user turns on. */
@Composable
private fun TextLanguages(vm: AppViewModel) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Text languages", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(4.dp))
            LangRow("English") { Text("Built in", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            for (lang in IndicText.PACKS) {
                val progress = vm.textLangProgress[lang.code]
                LangRow(lang.title, if (progress != null) null else IndicText.sizeLabel(lang.bytes)) {
                    when {
                        progress != null -> Text("${(progress * 100).toInt()}%", color = MaterialTheme.colorScheme.primary)
                        else -> Switch(
                            checked = lang.code in vm.textLangs,
                            onCheckedChange = { vm.setTextLang(lang.code, it) },
                            modifier = Modifier.testTag("textLang_${lang.code}"),
                        )
                    }
                }
            }
        }
    }
}

/** One language: name, optional download size, and a trailing switch or label. */
@Composable
private fun LangRow(title: String, size: String? = null, trailing: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (size != null) Text(size, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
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
    "Last updated" to "16 December 2026.",
    "In short" to "All analysis runs on the device and there is no server of ours. Your photos stay on your phone unless you turn on Google Drive backup, which copies only the categories and albums you choose to your own Google Drive. " +
        "Text is read on the phone in screenshots and pictures likely to carry it (you can turn this off), and in any other photo when you ask. Nothing is deleted without your confirmation in Android's own dialog. " +
        "Google components that use the internet: AdMob for ads, ML Kit diagnostics (no images or text), and Drive backup if you turn it on. " +
        "Text languages and Better photo sorting, if you turn them on, are downloaded from GitHub; nothing is sent.",
    "What the app reads" to "Only the photos and videos you allow (all, or selected ones on Android 14+): file name, folder, size, type, dimensions, dates, video length, " +
        "Android's small thumbnails, a larger copy (about 1600 px) to read text, and file bytes for duplicate checks (never kept). " +
        "For the Docs tab: PDF, Word, Excel, PowerPoint and text files in the folders and files you pick. " +
        "Not read: location, contacts, accounts on the phone, microphone or camera.",
    "Scan" to "On the phone: image labels (Google ML Kit, offline), a look-alike fingerprint, sharpness and brightness estimates, and categories. " +
        "Files with the same size get a SHA-256 checksum to confirm identical copies.",
    "Read text (OCR)" to "During scans, in screenshots and in pictures likely to carry text (labelled as paper, receipts, posters or newspapers, or saved in chat, download or scan folders); " +
        "Settings → Read text in photos → Read text while scanning turns this off. Other photos only when you tap Read text. ML Kit reads English on the phone; " +
        "Indian languages are read on the phone by Tesseract once you turn them on in Settings → Read text in photos, which downloads that language's file from GitHub (nothing is sent). " +
        "It is used for search, receipts, screenshot types and Smart Categories. ID numbers are kept encrypted. Locked categories (ID & Personal Documents and Medical unless you change them) open only after fingerprint, screen lock, or the pattern or password you set in the app.",
    "Scan documents" to "On the Docs tab. Finds PDF, Word, Excel and text files in the folders and files you pick (on Android 10, on the phone's storage), reads their text (first 2 pages of PDFs) on the phone and sorts them by keywords. Files are never copied, moved or uploaded. ID and Medical text is encrypted and opens only after fingerprint, face or screen lock.",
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
        "Text reading: during scans for text-like pictures (can be turned off), otherwise on request, with Stop. Automatic organising: Settings. Erase data: Settings → Clear scan data, Organisation → Clear derived data, or uninstall. " +
        "Ads: Settings → Ad privacy choices. Drive backup: Settings → Google Drive backup; Sign out stops it and removes the app's Drive access (copies in Drive stay until you delete them there).",
    "Deleting photos" to "Nothing is deleted by the app on its own. You review the selection and confirm in Android's dialog. On Android 11+ items go to the recycle bin for about 30 days first.",
    "Permissions" to "Photos and videos: to organise them. Notifications and foreground service: to show progress during scans, text reads and Drive backups. Internet: for ads and consent, text language downloads you turn on, and Drive backup if you turn it on.",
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

/** Test switches for the free trial and Pro, so every state can be tried without paying. */
@Composable
private fun ProTestSwitches(vm: AppViewModel) {
    val s = vm.proStatus
    Text(
        when (s.state) {
            ProState.PAID -> "Now: Pro (paid)"
            ProState.TRIAL -> "Now: trial, ${plural(s.daysLeft, "day")} left"
            ProState.EXPIRED -> "Now: trial ended, not paid"
        },
        fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("proTestState"),
    )
    Button(onClick = { vm.proTestStartTrial() }, modifier = Modifier.fillMaxWidth().testTag("proTestTrial")) { Text("Start trial") }
    OutlinedButton(onClick = { vm.proTestExpire() }, modifier = Modifier.fillMaxWidth().testTag("proTestExpire")) { Text("Skip to day 8 (trial ended)") }
    OutlinedButton(onClick = { vm.proTestPaid() }, modifier = Modifier.fillMaxWidth().testTag("proTestPaid")) { Text("Pretend I paid") }
}
