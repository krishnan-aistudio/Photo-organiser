/*
  FILE OVERVIEW
  Document Organiser screens: the Docs tab (access: the photo permission on Android 10, picked folders and files on Android 11+; the "Scan documents" button and its own progress,
  search, category tiles), a category's file list, and one file (open, share, move to another
  category, "Why this category?", the text read from it). ID and Medical are behind the fingerprint lock.
*/

package com.promptphotos.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.Folder
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.docs.DocAccess
import com.promptphotos.app.docs.DocCategory
import com.promptphotos.app.docs.DocFile
import com.promptphotos.app.docs.DocFinder
import com.promptphotos.app.docs.DocText
import com.promptphotos.app.docs.DocsModel
import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.IdUnlock
import com.promptphotos.app.security.SecureWindow
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.CategoryTile
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SettingsAction
import java.io.File

/** The one Docs model for all these screens (scoped to the Activity). */
@Composable
internal fun docsModel(): DocsModel = viewModel()

/** Plain monochrome icon per category. */
fun docIcon(c: DocCategory): ImageVector = when (c) {
    DocCategory.FINANCE -> Icons.Filled.AccountBalance
    DocCategory.BILLS -> Icons.Filled.Receipt
    DocCategory.TAX -> Icons.Filled.Calculate
    DocCategory.INSURANCE -> Icons.Filled.VerifiedUser
    DocCategory.EDUCATION -> Icons.Filled.School
    DocCategory.WORK -> Icons.Filled.Work
    DocCategory.MEDICAL -> Icons.Filled.MedicalServices
    DocCategory.ID -> Icons.Filled.Badge
    DocCategory.LEGAL -> Icons.Filled.Gavel
    DocCategory.TRAVEL -> Icons.Filled.Flight
    DocCategory.MANUALS -> Icons.Filled.Build
    DocCategory.OTHER -> Icons.Filled.Description
}

/** The Docs tab. */
@Composable
fun DocsTab(vm: AppViewModel, access: AccessActions) {
    val m = docsModel()
    // Coming back from a permission dialog or the picker.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { m.recheck() }
    // Android's folder and file pickers (kept here, outside the list, so a result is never lost).
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { m.addSource(it, true) } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> uris.forEach { m.addSource(it, false) } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTitleHeader("Docs", subtitle = if (m.access) plural(m.files.size, "file") else null, subtitleTag = "docsCount") { SettingsAction(vm) }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).testTag("docsTab"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = pad.calculateBottomPadding() + FloatingBarSpace + 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (DocAccess.usesStoragePermission()) {
                // Android 10: the same permission dialog as photos and videos.
                if (!m.access) {
                    item {
                        AppCard(Modifier.fillMaxWidth().testTag("docsAccess")) {
                            Text("Allow access to files", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("Needed to find PDF, Word, Excel and text files. Files stay on your phone.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { access.request() }, modifier = Modifier.testTag("docsAllow")) { Text("Allow") }
                        }
                    }
                    return@LazyColumn
                }
            } else {
                // Android 11+: the user picks folders or files in Android's own picker.
                item { DocSourcesCard(m, { folder.launch(null) }, { files.launch(DocAccess.PICK_TYPES) }) }
                if (!m.access) return@LazyColumn
            }
            item { DocScanCard(m) }
            item {
                OutlinedTextField(
                    value = m.query, onValueChange = { m.query = it.take(80) }, singleLine = true,
                    placeholder = { Text("Search documents") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (m.query.isNotEmpty()) IconButton(onClick = { m.query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear") }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("docsSearch"),
                )
            }
            if (m.query.isNotBlank()) {
                val hits = m.search(m.query)
                if (hits.isEmpty()) item { EmptyState(Icons.Filled.Search, "No matches", "Try another word.") }
                items(hits, key = { "s" + it.path }) { f -> DocRow(f) { vm.push(Route.DocFile(f.path)) } }
                return@LazyColumn
            }
            if (m.loaded && m.files.isEmpty() && !m.scanning) {
                item { EmptyState(Icons.Filled.Description, "No documents yet", "Tap Scan documents.") }
                return@LazyColumn
            }
            // Two category tiles per row; empty categories are left out.
            val shown = DocCategory.entries.filter { m.groups[it].orEmpty().isNotEmpty() }
            items(shown.chunked(2), key = { row -> row.joinToString { it.key } }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (c in row) {
                        val n = m.groups[c].orEmpty().size
                        CategoryTile(
                            docIcon(c), MaterialTheme.colorScheme.primary, c.title, plural(n, "file"),
                            if (c.locked) "Locked" else null,
                            modifier = Modifier.weight(1f).testTag("docCat_${c.key}"),
                        ) { vm.push(Route.DocCategory(c.key)) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Picked folders and files, with Add folder, Add files and remove (Android 11+). */
@Composable
private fun DocSourcesCard(m: DocsModel, addFolder: () -> Unit, addFiles: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("docsAccess")) {
        Text(if (m.sources.isEmpty()) "Choose folders" else "Folders", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        if (m.sources.isEmpty()) Text(
            "Pick the folders with your documents, like Documents or WhatsApp Documents. Files stay on your phone.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (src in m.sources) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("docSource")) {
                Icon(if (src.isFolder) Icons.Outlined.Folder else Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(src.label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                IconButton(onClick = { m.removeSource(src) }) { Icon(Icons.Filled.Close, contentDescription = "Remove ${src.label}") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = addFolder, modifier = Modifier.testTag("docsAddFolder")) { Text("Add folder") }
            OutlinedButton(onClick = addFiles, modifier = Modifier.testTag("docsAddFiles")) { Text("Add files") }
        }
    }
}

/** The "Scan documents" button, or the document scan's own progress and Stop. */
@Composable
private fun DocScanCard(m: DocsModel) {
    AppCard(Modifier.fillMaxWidth().testTag("docsScanCard")) {
        if (m.scanning) {
            // Status line and Stop; the bar is exact once the number of files is known, moving before that.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (m.total < 0) "Finding files…" else "Reading ${m.done} of ${m.total}",
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).testTag("docsScanStatus"),
                )
                TextButton(onClick = { m.stop() }, modifier = Modifier.testTag("docsScanStop")) { Text("Stop") }
            }
            Spacer(Modifier.height(8.dp))
            if (m.total > 0) LinearProgressIndicator(progress = { m.done.toFloat() / m.total }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            Button(onClick = { m.scan() }, modifier = Modifier.fillMaxWidth().testTag("docsScan")) { Text("Scan documents") }
        }
    }
}

/** One file in a list: icon, name, and type · date · size. */
@Composable
private fun DocRow(f: DocFile, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().testTag("docRow"), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (f.locked) Icons.Filled.Lock else Icons.Filled.Description, MaterialTheme.colorScheme.primary, 40.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(f.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${f.kind.label} · ${DocumentIntel.formatDate(f.row.modified)} · ${formatBytes(f.row.size)}",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
    }
}

/** The files of one category, newest first. */
@Composable
fun DocCategoryScreen(vm: AppViewModel, key: String) {
    val m = docsModel()
    val c = DocCategory.of(key) ?: DocCategory.OTHER
    // ID and Medical: show only the lock until unlocked, then block screenshots while open.
    if (c.locked && !vm.idUnlocked) { IdLockedScreen(vm, c.title) { vm.pop() }; return }
    if (c.locked) SecureWindow()
    val list = m.groups[c].orEmpty()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(c.title, { vm.pop() }, subtitle = plural(list.size, "file")) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).testTag("docCategory"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (list.isEmpty()) item { EmptyState(docIcon(c), "Empty", "No files here.") }
            items(list, key = { it.path }) { f -> DocRow(f) { vm.push(Route.DocFile(f.path)) } }
        }
    }
}

/** One document: details, Open, Share, category, why, and its text. */
@Composable
fun DocFileScreen(vm: AppViewModel, path: String) {
    val m = docsModel()
    val ctx = LocalContext.current
    val f = m.byPath(path)
    if (f == null) {
        Scaffold(topBar = { BackTopBar("Document", { vm.pop() }) }) { pad ->
            EmptyState(Icons.Filled.Description, "Not found", "The file was moved or deleted.", Modifier.padding(pad))
        }
        return
    }
    // A locked file shows only the lock until unlocked; then screenshots are blocked.
    if (f.locked && !vm.idUnlocked) { IdLockedScreen(vm, f.categories.first { it.locked }.title) { vm.pop() }; return }
    if (f.locked) SecureWindow()
    /** True while the Move dialog is open. */
    var moving by remember { mutableStateOf(false) }
    /** True while "Why this category?" is expanded. */
    var why by remember { mutableStateOf(false) }
    // Decrypted once per text change, not on every recomposition.
    val text = remember(f.row.text) { m.textOf(f) }
    val isId = DocCategory.ID in f.categories
    // ID numbers stay masked on screen and when copied, even after unlock.
    val shownText = if (isId) IdText.mask(text) else text
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(f.name, { vm.pop() }, subtitle = f.categories.joinToString(" · ") { it.title }) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp).testTag("docFile"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard(Modifier.fillMaxWidth()) {
                DetailLine("Type", f.kind.label)
                DetailLine("Size", formatBytes(f.row.size))
                DetailLine("Changed", DocumentIntel.formatDate(f.row.modified))
                DetailLine("Folder", f.row.folder.ifEmpty { "Phone storage" })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { openDoc(ctx, f) }, modifier = Modifier.weight(1f).testTag("docOpen")) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Open")
                }
                OutlinedButton(onClick = { shareDoc(ctx, f) }, modifier = Modifier.weight(1f).testTag("docShare")) {
                    Icon(Icons.Filled.Share, contentDescription = null); Spacer(Modifier.width(6.dp)); Text("Share")
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                SectionTitle("Category") {
                    TextButton(onClick = { moving = true }, modifier = Modifier.testTag("docMove")) { Text("Move") }
                }
                Text(f.categories.joinToString(", ") { it.title }, fontSize = 15.sp)
                if (f.row.manual != null) Text("Chosen by you", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { why = !why }, modifier = Modifier.testTag("docWhy")) { Text(if (why) "Hide why" else "Why this category?") }
                if (why) Text(
                    f.row.reasons.ifEmpty { "No matching words." }, fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("docReasons"),
                )
            }
            AppCard(Modifier.fillMaxWidth()) {
                SectionTitle("Text") {
                    if (shownText.isNotEmpty()) IconButton(onClick = {
                        IdUnlock.copy(ctx, shownText, sensitive = f.locked)
                        Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.testTag("docCopy")) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy text") }
                }
                if (shownText.isEmpty()) Text("No text read.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else SelectionContainer { Text(shownText, fontSize = 13.sp, modifier = Modifier.testTag("docText")) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (moving) MoveDialog(f, onDismiss = { moving = false }) { c -> m.move(f, c); moving = false }
}

/** "Label   value" line in the details card. */
@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(90.dp))
        Text(value, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Pick one category for a file, or Automatic. */
@Composable
private fun MoveDialog(f: DocFile, onDismiss: () -> Unit, onPick: (DocCategory?) -> Unit) {
    val current = DocCategory.of(f.row.manual)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MoveOption("Automatic", current == null) { onPick(null) }
                HorizontalDivider()
                for (c in DocCategory.entries) MoveOption(c.title, current == c) { onPick(c) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One radio row in the Move dialog. */
@Composable
private fun MoveOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp).testTag("move_$label"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** A content:// link other apps can read, for this file: the picked document itself, or via FileProvider (Android 10). */
private fun docUri(ctx: Context, f: DocFile): Uri =
    if (DocFinder.isUri(f.path)) Uri.parse(f.path) else FileProvider.getUriForFile(ctx, ctx.packageName + ".docs", File(f.path))

/** Opens the file in the phone's own viewer for its type. */
private fun openDoc(ctx: Context, f: DocFile) {
    try {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(docUri(ctx, f), DocText.mimeOf(f.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "No app to open this file", Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        Toast.makeText(ctx, "Can't open this file", Toast.LENGTH_SHORT).show()
    }
}

/** Shares the file with any app. */
private fun shareDoc(ctx: Context, f: DocFile) {
    try {
        val send = Intent(Intent.ACTION_SEND).setType(DocText.mimeOf(f.name))
            .putExtra(Intent.EXTRA_STREAM, docUri(ctx, f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(ctx, "Can't share this file", Toast.LENGTH_SHORT).show()
    }
}
