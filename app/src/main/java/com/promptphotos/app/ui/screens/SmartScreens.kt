/*
  FILE OVERVIEW
  Smart organisation UI pieces: recommendations card, organisation status card and screen (with
  privacy controls), the categories section and editor on the photo screen, the document details
  section, and the screen to review and correct a document's details.
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AlbumRef
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.data.db.ScanHistoryEntity
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.CategorySource
import com.promptphotos.app.domain.DocInfo
import com.promptphotos.app.domain.DocType
import com.promptphotos.app.domain.DocumentIntel
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.Recommendation
import com.promptphotos.app.domain.StorageReport
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.StatPill
import com.promptphotos.app.ui.theme.Brand
import java.text.DateFormat
import java.time.ZoneId
import java.util.Date

// ------------------------------------------------------------------ clean-up recommendations

/** Which clean-up screen a recommendation opens. */
private fun routeFor(r: Recommendation): Route = when (r.key) {
    "duplicates" -> Route.Duplicates
    "large_videos" -> Route.LargeFiles
    "old_screenshots" -> Route.Screenshots
    "blurry" -> Route.Blurred
    else -> Route.Similar
}

/** Icon for a recommendation. */
private fun iconFor(r: Recommendation) = when (r.key) {
    "duplicates" -> Icons.Filled.ContentCopy to Brand.Purple
    "large_videos" -> Icons.Filled.VideoLibrary to Brand.Amber
    "old_screenshots" -> Icons.Filled.Screenshot to Brand.Cyan
    "blurry" -> Icons.Filled.BlurOn to Brand.ChartVideos
    else -> Icons.Filled.Collections to Brand.Blue
}

/**
 * Suggestions with sizes, and the space they could free together. Each file is counted once even
 * when it appears in several suggestions. Opening one never selects or deletes anything.
 */
@Composable
fun RecommendationsCard(vm: AppViewModel, report: StorageReport?, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        Text("Cleanup recommendations", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        if (report == null || report.recommendations.isEmpty()) {
            Text(
                if (vm.scanHistory.isEmpty()) "Scan your photos to get suggestions." else "Nothing to suggest right now.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@AppCard
        }
        Text(
            "Up to ${formatBytes(report.recoverableBytes)} in ${plural(report.recoverableCount, "file")} if you remove everything suggested " +
                "(estimate; files in several suggestions are counted once).",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("recoverable"),
        )
        Spacer(Modifier.height(6.dp))
        report.recommendations.forEach { r ->
            val (icon, tint) = iconFor(r)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(icon, tint, 36.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(r.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("${plural(r.count, "file")} · ${formatBytes(r.bytes)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { vm.openCleanup(routeFor(r)) }) { Text("Review") }
            }
        }
        Text("Nothing is selected for you; you choose and confirm every deletion.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ organisation

/** Date/time format for "last scan". */
private val when_: DateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

/** Short summary card for smart organisation. */
@Composable
fun OrganisationCard(vm: AppViewModel) {
    val s = vm.orgStats
    AppCard(onClick = { vm.push(Route.Organisation) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.AutoAwesome, Brand.Blue, 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Smart Organisation", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    when {
                        s.total == 0 -> "No photos yet."
                        vm.scanning -> "Organising… ${vm.scanDone} of ${vm.scanTotal}"
                        s.pending > 0 -> "${"%,d".format(s.categorised)} of ${"%,d".format(s.total)} organised · ${"%,d".format(s.pending)} waiting"
                        else -> "All ${"%,d".format(s.total)} items organised"
                    },
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open organisation details", tint = MaterialTheme.colorScheme.primary)
        }
        if (s.total > 0) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { s.categorised / s.total.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("%,d".format(s.screenshots), "Screens", Modifier.weight(1f))
                StatPill("%,d".format(s.documents), "Docs", Modifier.weight(1f))
                StatPill("%,d".format(s.byCategory[Category.PEOPLE] ?: 0), "People", Modifier.weight(1f))
            }
        }
    }
}

/** Scanned, categorised and pending counts, the scan status and the privacy controls. */
@Composable
fun OrganisationScreen(vm: AppViewModel) {
    val s = vm.orgStats
    var confirmClear by remember { mutableStateOf(false) }
    val last: ScanHistoryEntity? = vm.scanHistory.firstOrNull()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { BackTopBar("Organisation", { vm.pop() }) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatPill("%,d".format(s.analysed), "Scanned", Modifier.weight(1f))
                        StatPill("%,d".format(s.categorised), "Categorised", Modifier.weight(1f))
                        StatPill("%,d".format(s.pending), "Pending", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Status: " + when {
                        vm.scanning -> when (vm.scanStage) {
                            1 -> "checking for copies (${vm.scanDone} of ${vm.scanTotal})"
                            2 -> "analysing photos (${vm.scanDone} of ${vm.scanTotal})"
                            3 -> "organising (${vm.scanDone} of ${vm.scanTotal})"
                            else -> "starting"
                        }
                        s.pending > 0 -> "waiting to scan"
                        s.total == 0 -> "no photos"
                        else -> "up to date"
                    }, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("orgStatus"))
                    Text(
                        "Last scan: " + (last?.let { when_.format(Date(it.startTime)) + " · " + it.status.lowercase() } ?: "never"),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.scanning) OutlinedButton(onClick = { vm.stopScan() }) { Text("Stop") }
                        else Button(onClick = { vm.startScan() }, enabled = vm.media.isNotEmpty()) { Text(if (s.pending > 0) "Organise now" else "Scan again") }
                    }
                }
            }
            item {
                Banner(
                    "Everything happens on this phone: Google ML Kit labels and reads text offline, and the results stay in the app's " +
                        "private database. Photos are never uploaded. New photos are organised automatically after your first scan " +
                        "(change this in Settings).",
                    Brand.Blue,
                )
            }
            // Items per category.
            item { SectionTitle("Categories") }
            item {
                AppCard {
                    Category.entries.forEach { c ->
                        val n = s.byCategory[c] ?: 0
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.title, modifier = Modifier.weight(1f))
                            Text("%,d".format(n), fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "Counts include automatic guesses at ${(com.promptphotos.app.domain.Categoriser.SHOW_AT * 100).toInt()}% confidence or more and your own choices. " +
                            "A photo can be in several categories.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            // Privacy controls: re-sort, clear derived data, clear viewed history.
            item { SectionTitle("Your data") }
            item {
                AppCard {
                    Text("Re-sort all photos", fontWeight = FontWeight.SemiBold)
                    Text("Works out categories again with the current rules. Your own choices are kept.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { vm.recategoriseAll() }) { Text("Re-sort and scan") }
                    HorizontalDivider()
                    Text("Clear labels, text and categories", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Text(
                        "Removes what the scan read from your photos (labels, text, automatic categories and document details). " +
                            "Copy fingerprints, albums and your own corrections stay. Your photos are not touched.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { confirmClear = true }) { Text("Clear derived data", color = MaterialTheme.colorScheme.error) }
                    HorizontalDivider()
                    Text("Recently viewed history", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    TextButton(onClick = { vm.clearViewHistory() }) { Text("Clear history") }
                }
            }
        }
    }
    if (confirmClear) {
        // Confirmation before clearing data.
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear labels, text and categories?") },
            text = { Text("Smart albums and search will be empty until you scan again. Your photos are not touched.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearDerived() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

// ------------------------------------------------------------------ categories on a photo

/** The photo's categories, worded by confidence, with an edit button. */
@Composable
fun CategoriesSection(vm: AppViewModel, p: Photo) {
    var editing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Categories", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = { editing = true }, modifier = Modifier.testTag("editCategories")) { Text("Edit") }
    }
    if (p.categories.isEmpty()) {
        Text(if (p.info == null) "Not analysed yet." else "No category yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            p.categories.forEach { h ->
                androidx.compose.material3.AssistChip(
                    onClick = { vm.push(Route.AlbumDetail(AlbumRef.Smart(albumKeyFor(h.category)))) },
                    label = { Text("${h.category.title} · ${h.wording.lowercase()}") },
                )
            }
        }
    }
    if (editing) CategoryEditor(p, onDismiss = { editing = false }) { c, add -> vm.setCategory(p.media.uri, c, add) }
}

/** Album key that shows a category. */
fun albumKeyFor(c: Category): String = when (c) {
    Category.PEOPLE -> "family"
    else -> c.key
}

/** Dialog to add or remove categories on one photo. */
@Composable
private fun CategoryEditor(p: Photo, onDismiss: () -> Unit, onSet: (Category, Boolean) -> Unit) {
    val initial = remember(p) { p.categories.map { it.category }.toSet() }
    var chosen by remember(p) { mutableStateOf(initial) }
    // Standard Material dialog.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Categories") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Your choices are kept when photos are scanned again.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Category.entries.filter { it != Category.OTHER }.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = c in chosen, onCheckedChange = { on -> chosen = if (on) chosen + c else chosen - c })
                        Column {
                            Text(c.title)
                            val auto = p.stored?.firstOrNull { it.category == c && it.source == CategorySource.AUTO }
                                ?: p.categories.firstOrNull { it.category == c && it.source == CategorySource.AUTO }
                            if (auto != null) Text("Automatic: ${(auto.confidence * 100).toInt()}% confidence", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                (chosen - initial).forEach { onSet(it, true) }
                (initial - chosen).forEach { onSet(it, false) }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ documents

/** What OCR found in a document or screenshot, clearly marked as needing a check. */
@Composable
fun DocInfoSection(vm: AppViewModel, p: Photo) {
    val d = p.doc
    val type = p.docType
    if (d == null && type == null && p.screenshotType == null) return
    AppCard {
        Text("Details found in the text", fontWeight = FontWeight.Bold)
        Text(
            if (d?.userEdited == true) "Checked and corrected by you." else "Read on your phone by OCR. Please check before relying on them.",
            fontSize = 12.sp, color = if (d?.userEdited == true) Brand.Green else Brand.Amber,
        )
        Spacer(Modifier.height(6.dp))
        DetailLine("Type", (d?.type ?: type)?.title ?: "—")
        p.screenshotType?.let { DetailLine("Screenshot", it.title) }
        if ((d?.type ?: type) != DocType.IDENTITY) {
            DetailLine("Merchant / organisation", d?.merchant ?: "—")
            DetailLine("Date", d?.date?.let { DocumentIntel.formatDate(it) } ?: "—")
            DetailLine("Total", d?.amount?.let { a -> listOfNotNull(d.currency, a).joinToString(" ") } ?: "—")
            DetailLine("Invoice / reference no.", d?.reference ?: "—")
        } else {
            Text("No ID numbers are read from identity documents.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { vm.push(Route.EditDoc(p.media.uri)) }, modifier = Modifier.testTag("reviewDoc")) { Text("Review & correct") }
    }
}

/** One "label: value" line. */
@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Review and correct the details OCR found. Saved corrections are never overwritten by a scan. */
@Composable
fun EditDocScreen(vm: AppViewModel, uri: String) {
    val p = remember(uri, vm.analysis) { vm.photoByUri(uri) }
    if (p == null) {
        // Photo no longer exists: go back.
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    val d = p.doc ?: DocInfo(type = p.docType, screenshotType = p.screenshotType)
    var type by remember { mutableStateOf(d.type ?: p.docType ?: DocType.GENERAL) }
    var merchant by remember { mutableStateOf(d.merchant.orEmpty()) }
    var date by remember { mutableStateOf(d.date?.let { DocumentIntel.formatDate(it) }.orEmpty()) }
    var amount by remember { mutableStateOf(d.amount.orEmpty()) }
    var currency by remember { mutableStateOf(d.currency.orEmpty()) }
    var reference by remember { mutableStateOf(d.reference.orEmpty()) }
    val parsedDate = remember(date) { if (date.isBlank()) null else DocumentIntel.parseUserDate(date) }
    val dateOk = date.isBlank() || parsedDate != null
    val amountOk = amount.isBlank() || amount.replace(",", "").toDoubleOrNull() != null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title shows the file name.
        topBar = { BackTopBar("Review details", { vm.pop() }, subtitle = p.media.name) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Banner("These were read from the picture by OCR on your phone and may be wrong. Correct anything that is.", Brand.Amber)
            TypePicker(type) { type = it }
            if (type != DocType.IDENTITY) {
                OutlinedTextField(merchant, { merchant = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Merchant or organisation") }, singleLine = true)
                OutlinedTextField(
                    date, { date = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Date (e.g. 5 Mar 2024 or 05/03/2024)") },
                    singleLine = true, isError = !dateOk,
                    supportingText = { if (!dateOk) Text("Not a date this app can read") else parsedDate?.let { Text("Saved as ${DocumentIntel.formatDate(it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())}") } },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(currency, { currency = it.uppercase().take(3) }, Modifier.weight(1f), label = { Text("Currency") }, singleLine = true)
                    OutlinedTextField(
                        amount, { amount = it.take(15) }, Modifier.weight(2f), label = { Text("Total amount") }, singleLine = true, isError = !amountOk,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                OutlinedTextField(reference, { reference = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Invoice / reference number") }, singleLine = true)
            } else {
                Text("For privacy, ID numbers are not stored for identity documents.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p.info?.text?.takeIf { it.isNotBlank() }?.let {
                Text("Text found in the picture", fontWeight = FontWeight.Bold)
                Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                onClick = {
                    val identity = type == DocType.IDENTITY
                    vm.saveDoc(
                        uri,
                        DocInfo(
                            type = type, screenshotType = d.screenshotType,
                            merchant = merchant.trim().ifEmpty { null }.takeUnless { identity },
                            date = parsedDate?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli().takeUnless { identity },
                            amount = amount.replace(",", "").trim().ifEmpty { null }.takeUnless { identity },
                            currency = currency.trim().ifEmpty { null }.takeUnless { identity },
                            reference = reference.trim().ifEmpty { null }.takeUnless { identity },
                        ),
                    )
                    vm.pop()
                },
                enabled = dateOk && amountOk,
                modifier = Modifier.fillMaxWidth().testTag("saveDoc"),
            ) { Text("Save corrections") }
        }
    }
}

/** Chips to choose the document type. */
@Composable
private fun TypePicker(type: DocType, onPick: (DocType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = type.title, onValueChange = {}, readOnly = true, label = { Text("Document type") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DocType.entries.forEach { t ->
                DropdownMenuItem(text = { Text("${t.title} → ${t.collection.title}") }, onClick = { onPick(t); open = false })
            }
        }
    }
}
