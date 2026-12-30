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
import androidx.compose.material.icons.outlined.CreateNewFolder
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
import com.promptphotos.app.ui.components.ProBadge
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.pro.ProState
import com.promptphotos.app.domain.plural
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.WorkspacePremium
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.findActivity
import com.promptphotos.app.ui.openAppSettings

/** Google Drive backup is hidden from Settings until it is ready to offer. Update the privacy policy before turning it on. */
const val SHOW_DRIVE_BACKUP = false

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
        // Pro status; tapping opens the plans, or the running subscription. The test switches show only while PRO_TEST_MENU is on.
        buildList {
            add(SettingRow(Icons.Outlined.WorkspacePremium, "FrameSort Pro", "set_pro", "pro upgrade trial subscription buy manage cancel restore",
                when (pro.state) {
                    ProState.PAID -> "On"
                    ProState.TRIAL -> "Trial · ${plural(pro.daysLeft, "day")} left"
                    ProState.EXPIRED -> "Trial ended"
                }) { vm.askUpgrade(ProFeature.SMART_CATEGORIES) })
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
        listOfNotNull(
            SettingRow(Icons.Outlined.Autorenew, "Auto-scan", "set_autoScan", "daily charging new photos", checked = vm.autoScan) { vm.setAuto(!vm.autoScan) },
            SettingRow(Icons.Outlined.AutoAwesome, "Auto-organise", "set_autoOrganise", "smart categories new photos", checked = vm.autoOrganise) { vm.updateAutoOrganise(!vm.autoOrganise) },
            SettingRow(Icons.Outlined.Insights, "Organisation status", "set_orgStatus", "smart categories redo clear") { vm.push(Route.Organisation) },
            SettingRow(Icons.Outlined.TextFields, "Read text in photos", "set_readText", "ocr receipts",
                if (vm.readingText) (if (vm.readTotal > 0) "${vm.readDone}/${vm.readTotal}" else "Reading…") else null,
                pro = ProFeature.READ_TEXT.isPro, proLocked = locked(ProFeature.READ_TEXT),
                onClick = proTap(ProFeature.READ_TEXT) { vm.push(Route.SettingsPage(SettingsPages.TEXT)) }),
            // Picture model (packed in the app), so food, scenery, sports, places and events are found from the photo itself.
            SettingRow(Icons.Outlined.ImageSearch, "Smart sorting", "set_visualSort", "better photo picture model ai recognise food scenery sports",
                checked = vm.visualSort, pro = ProFeature.VISUAL_SORT.isPro, proLocked = locked(ProFeature.VISUAL_SORT),
                onClick = proTap(ProFeature.VISUAL_SORT) { vm.updateVisualSort(!vm.visualSort) }),
            // Categories the scan makes by itself (dogs, cars, jewellery...; they come from the picture model above) and homes for photos that fit none (those need no model).
            SettingRow(Icons.Outlined.CreateNewFolder, "New categories", "set_newCategories", "create automatic scan smart categories dogs cars",
                checked = vm.newCategories) { vm.updateNewCategories(!vm.newCategories) },
            // ML Kit label rules (the older way of sorting by what is in the picture).
            SettingRow(Icons.AutoMirrored.Outlined.Label, "Basic sorting", "set_labelSorting", "natural sorting ml kit labels smart categories",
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
                // Opens the email app with the version filled in; without one, shows the address instead.
                val subject = Uri.encode("FrameSort ${BuildConfig.VERSION_NAME} feedback")
                try { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$PRIVACY_EMAIL?subject=$subject"))) }
                catch (_: Exception) { vm.showFeedback("Email us at $PRIVACY_EMAIL") }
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
                            Text("FrameSort – Gallery Organizer", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (BuildConfig.ADS_ENABLED) Text(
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

/** Public contact for support and privacy questions; the same address is in PRIVACY_POLICY.md. */
private const val PRIVACY_EMAIL = "krishnan.aistudio@gmail.com"

/**
 * The privacy policy text shown in the app (keep in step with PRIVACY_POLICY.md and the website page made from it).
 * It describes only what the app offers now: before turning on [SHOW_DRIVE_BACKUP] or Tabs.SHOW_DOCS,
 * add Drive backup or documents to both copies.
 */
val PRIVACY_POLICY: List<Pair<String, String>> = listOf(
    "Last updated" to "30 December 2026. This policy covers FrameSort – Gallery Organizer, published by its developer (\"we\"). Privacy contact: $PRIVACY_EMAIL",
    "In short" to "Your photos and videos stay on your phone. The app sorts them on the phone, has no upload feature, and we have no server. A photo leaves the app only when you share or open it in another app yourself. " +
        "Nothing is deleted without your confirmation in Android's own dialog. " +
        "The app shows ads: Google AdMob collects data such as your advertising ID and IP address to show them. Google ML Kit sends Google technical diagnostics, without your images or text. " +
        "FrameSort Pro is optional and paid through Google Play; we never see your card or bank details. " +
        "We receive none of the ad or diagnostic data ourselves, and there is no account to create.",
    "What the app reads" to "Only the photos and videos you allow (all, or selected ones on Android 14+): file name, folder, size, type, dimensions, dates and video length; " +
        "a small copy of the picture (about 720 px) for sorting and a larger one (about 1600 px) when text is read; " +
        "information inside the image file, such as camera model, editing software and marks that say it was made or edited with AI; " +
        "file bytes to confirm identical copies (not kept); and, for videos, technical details and three small frames to suggest duplicates. " +
        "Not read: the location saved in photos, contacts, accounts, microphone or camera. The app does not recognise or identify faces.",
    "Scan" to "Runs on the phone when you start it, for new photos after your first scan, or daily if you turn on Auto-scan. It finds what a picture shows, how sharp and bright it is, and which files are copies or look alike. " +
        "Kept on the phone: labels, categories, quality estimates and fingerprints (short codes that can't be turned back into the photo). With Smart sorting on, also a summary in numbers of what each photo shows, used for search and to find photos that look alike.",
    "Read text in photos" to "Runs on the phone. During scans, text is read in screenshots and pictures likely to contain it, such as bills, tickets, IDs and saved images; you can turn this off. Other photos are read only when you ask. " +
        "The text is kept, with details found in it such as shop, date, total and reference number. " +
        "Text in which the app finds an identity number (Aadhaar, PAN, passport, voter ID or driving licence) is stored encrypted.",
    "Locked categories" to "ID & Personal Documents and Medical are locked unless you change this. They open with your fingerprint, face or screen lock, or a pattern or password you set in the app. " +
        "Only a salted hash of that pattern or password is kept.",
    "Search, albums, history" to "These run and stay on the phone: your last 10 searches, prompt results you save, albums you create, your own category changes, recently viewed, favourites, where you stopped a video, and a history of scans and clean-ups.",
    "Storage and deletion" to "Data is kept in the app's private storage, which other apps can't read, until you delete it. It holds no full copies of your photos, only temporary small previews. Android backup is off for this app. " +
        "Settings → Clear scan data removes scan results, text, fingerprints, picture summaries, automatic categories and scan history; albums, favourites and your own changes stay. " +
        "Settings → Organisation status → Clear derived data removes labels, text, picture summaries and automatic categories; Clear history there removes recently viewed. Search → Recent → Clear removes recent searches. " +
        "Uninstalling the app removes everything it stored, except the day the free trial started (see Payments). Clear storage in Android's settings clears only temporary files. " +
        "When you delete a photo, the scan results kept for it are removed too.",
    "What leaves your phone" to "The app never sends your photos, videos, file names, text, labels, categories or searches to us or to the services below.",
    "Ads (Google AdMob)" to "A banner ad can appear at the bottom of the app's screens. Google's ad software automatically collects and shares, for advertising, analytics and fraud prevention: " +
        "your IP address, which may be used to estimate your general location; device identifiers, such as the advertising ID and app set ID; how you interact with the app and its ads, such as app launches and taps; and diagnostics, such as crash logs and performance. " +
        "Ads may be personalised where you allow it. Where the law requires consent, such as in the EEA and the UK, you are asked before ads load. " +
        "See policies.google.com/technologies/partner-sites",
    "Diagnostics (Google ML Kit)" to "Picture and text recognition runs on the phone. ML Kit sends Google device model and Android version, the app's name and version, an identifier for this installation, performance, error codes, and the size of inputs and outputs, but not your images or the text in them. " +
        "See developers.google.com/ml-kit/android-data-disclosure",
    "Optional downloads (GitHub)" to "Extra text languages each need a file, which the app downloads from GitHub only if you choose them in the setup shown before your first scan or later in Settings. Smart sorting needs no download. Nothing about you or your photos is sent, but GitHub sees your IP address, as with any download.",
    "Payments (Google Play)" to "If you buy FrameSort Pro, Google Play takes the payment under your Google account. The app asks Google Play for the prices and whether your subscription is running; the Google Play software it uses may also send Google technical diagnostics. " +
        "Google shows us order records, such as the order number, plan, price, country and date, so we can handle refunds and taxes. We never receive your card or bank details. " +
        "The phone keeps the day the free trial started and whether Pro is on. Google Play services keeps the start day on the phone after an uninstall while Android's Backup is on, so a reinstall continues the same trial. To cancel: Settings → FrameSort Pro → Manage subscription. See policies.google.com/privacy",
    "Sharing and email" to "When you tap Share or Open in Gallery, the items you chose are passed to the app you pick, and that app's own privacy policy applies. " +
        "If you email us, we receive your email address and what you write. We use it only to answer you, and delete it if you ask.",
    "What we don't do" to "We don't sell your photos or anything the app reads from them, share your data with anyone apart from what the Google services above collect, use your photos to train any model, or use analytics or crash-reporting services of our own.",
    "Your choices" to "Photo access: Settings → Photo access. What is scanned: Settings → Folders, Videos, Auto-scan and Auto-organise. " +
        "Text reading: Settings → Read text in photos → Read text while scanning. " +
        "Ads: Settings → Ad choices changes your consent, and appears where the law requires that choice. Anywhere, you can reset or delete your advertising ID in Android's settings, under Privacy → Ads (the name can differ between phones).",
    "Deleting photos" to "The app never deletes a photo or video by itself. You review the selection and confirm in Android's dialog. On Android 11+ items go to the recycle bin first, unless you turn that off, and can be restored for about 30 days.",
    "Permissions" to "Photos and videos: to find, sort and show them. Notifications and background work: to show progress during scans and text reads. " +
        "Internet and network state: for ads and consent, ML Kit diagnostics, the optional downloads, and Google Play payments. Google Play billing: to sell FrameSort Pro and check that it is running. Advertising ID and Android's ad services: used by Google AdMob. " +
        "Fingerprint and face unlock: to open locked categories; Android does the check and the app never receives your fingerprint or face.",
    "Security" to "Data is in the app's private storage, protected by Android's app sandbox and your phone's encryption and screen lock. Text containing identity numbers is also encrypted by the app. Internet connections are encrypted in transit.",
    "Children" to "The app is not directed at children under 13, and we do not knowingly collect data from them.",
    "Your rights and contact" to "We hold no copy of the data on your phone, so you control it directly. For data Google collects, see policies.google.com/privacy. " +
        "Depending on where you live (for example under the GDPR or India's DPDP Act), you may have the right to access, correct or erase your data, or to object to its use; write to us and we will help. " +
        "We may update this policy when the app changes. Contact: $PRIVACY_EMAIL",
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
