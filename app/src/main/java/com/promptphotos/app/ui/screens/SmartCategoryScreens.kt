/*
  FILE OVERVIEW
  Smart Categories UI: entry card on the Albums screen, the category grid, one category's images,
  assigning categories to images, managing categories, and the section on the photo screen.
*/

@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import androidx.compose.material.icons.filled.Lock
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.ScreenShare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VideoLabel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.promptphotos.app.AlbumRef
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Bathtub
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Toys
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.plural
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoriesModel
import com.promptphotos.app.smartcat.SmartCategory
import com.promptphotos.app.smartcat.SmartClassifier
import com.promptphotos.app.smartcat.SmartTag
import com.promptphotos.app.smartcat.ProvenanceStatus
import com.promptphotos.app.smartcat.Source
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.ui.components.ShareAllButton
import com.promptphotos.app.ui.components.TileShareButton
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SelectableThumb
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.mediaItems
import com.promptphotos.app.ui.theme.Brand
import com.promptphotos.app.work.ScanWorker

// ------------------------------------------------------------------ shared bits

/** The model shared by all Smart Categories screens, fed with the main view model's photos. */
@Composable
internal fun smartModel(vm: AppViewModel): SmartCategoriesModel {
    /** The same model instance for all these screens (scoped to the Activity). */
    val m: SmartCategoriesModel = viewModel()
    LaunchedEffect(vm.photos) { m.setPhotos(vm.photos) }
    return m
}

/** Material icon for an icon name stored in the database. */
fun smartIcon(name: String): ImageVector = when (name) {
    "HowToVote" -> Icons.Filled.HowToVote
    "Videocam" -> Icons.Filled.Videocam
    "Chat" -> Icons.AutoMirrored.Filled.Chat
    "ScreenShare" -> Icons.AutoMirrored.Filled.ScreenShare
    "Download" -> Icons.Filled.Download
    "Movie" -> Icons.Filled.Movie
    "SdStorage" -> Icons.Filled.SdStorage
    "Timer" -> Icons.Filled.Timer
    "Schedule" -> Icons.Filled.Schedule
    "VideoLabel" -> Icons.Filled.VideoLabel
    "AutoAwesome" -> Icons.Filled.AutoAwesome
    "Newspaper" -> Icons.Filled.Newspaper
    "SentimentVerySatisfied" -> Icons.Filled.SentimentVerySatisfied
    "Campaign" -> Icons.Filled.Campaign
    "School" -> Icons.Filled.School
    "Spa" -> Icons.Filled.Spa
    "Celebration" -> Icons.Filled.Celebration
    "ShowChart" -> Icons.AutoMirrored.Filled.ShowChart
    "Devices" -> Icons.Filled.Devices
    "Flight" -> Icons.Filled.Flight
    "Restaurant" -> Icons.Filled.Restaurant
    "SportsCricket" -> Icons.Filled.SportsCricket
    "Description" -> Icons.Filled.Description
    "Badge" -> Icons.Filled.Badge
    "Receipt" -> Icons.Filled.Receipt
    "MedicalServices" -> Icons.Filled.MedicalServices
    "ConfirmationNumber" -> Icons.Filled.ConfirmationNumber
    "QrCode2" -> Icons.Filled.QrCode2
    "Draw" -> Icons.Filled.Draw
    "VerifiedUser" -> Icons.Filled.VerifiedUser
    "Landscape" -> Icons.Filled.Landscape
    "Face" -> Icons.Filled.Face
    "Event" -> Icons.Filled.Event
    "Forward" -> Icons.AutoMirrored.Filled.Forward
    "Forum" -> Icons.Filled.Forum
    "Wallpaper" -> Icons.Filled.Wallpaper
    "HelpOutline" -> Icons.AutoMirrored.Filled.HelpOutline
    "Label" -> Icons.AutoMirrored.Filled.Label
    // Categories the scan makes (NewCategories)
    "Pets" -> Icons.Filled.Pets
    "DirectionsCar" -> Icons.Filled.DirectionsCar
    "TwoWheeler" -> Icons.Filled.TwoWheeler
    "DirectionsBike" -> Icons.AutoMirrored.Filled.DirectionsBike
    "LocalShipping" -> Icons.Filled.LocalShipping
    "Train" -> Icons.Filled.Train
    "DirectionsBoat" -> Icons.Filled.DirectionsBoat
    "Chair" -> Icons.Filled.Chair
    "Kitchen" -> Icons.Filled.Kitchen
    "Bathtub" -> Icons.Filled.Bathtub
    "Checkroom" -> Icons.Filled.Checkroom
    "Diamond" -> Icons.Filled.Diamond
    "Watch" -> Icons.Filled.Watch
    "Toys" -> Icons.Filled.Toys
    "MenuBook" -> Icons.AutoMirrored.Filled.MenuBook
    "MusicNote" -> Icons.Filled.MusicNote
    "Build" -> Icons.Filled.Build
    "AcUnit" -> Icons.Filled.AcUnit
    "Groups" -> Icons.Filled.Groups
    "PhotoCamera" -> Icons.Filled.PhotoCamera
    "Folder" -> Icons.Filled.Folder
    else -> Icons.Filled.Category
}

/** Category icons are plain and monochrome, like the rest of the app. */
private fun tintFor(@Suppress("UNUSED_PARAMETER") c: SmartCategory): Color = Brand.Muted

/** Entry card on the Albums screen. */
@Composable
fun SmartCategoriesEntryCard(vm: AppViewModel) {
    AppCard(onClick = { vm.push(Route.SmartCategories) }, modifier = Modifier.testTag("smartCategoriesEntry")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.Category, Brand.Purple, 44.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Smart Categories", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Politics, festivals, memes, news, documents and more — sorted on your phone.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ the category grid

/**
 * The Smart Categories overview: a compact 3-column grid (2 on narrow screens) in two sections,
 * Smart Photo Categories and Smart Video Categories, each with View all and collapse controls.
 * Layout only: the data, order and click targets are the same as before.
 */
@Composable
fun SmartCategoriesScreen(vm: AppViewModel) {
    /** Smart Categories state. */
    val m = smartModel(vm)
    /** Overflow menu open? */
    var menu by remember { mutableStateOf(false) }
    /** Enabled top-level categories, A to Z (Unclassified last). */
    val top = m.categories.filter { it.isTop && it.enabled && !it.isVideo }
    /** Categories with images (shown in the preview) and empty ones. */
    val (filled, empty) = top.partition { (m.groups[it.key]?.items?.size ?: 0) > 0 }
    /** Section states: collapsed, and showing every category. Kept across rotation. */
    var photosOpen by rememberSaveable { mutableStateOf(true) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var videosOpen by rememberSaveable { mutableStateOf(true) }
    var showAllVideo by rememberSaveable { mutableStateOf(false) }
    /** Enabled video categories (built-in and the user's), A to Z. */
    val videoTop = m.categories.filter { it.isTop && it.enabled && it.isVideo }
    val (vFilled, vEmpty) = videoTop.partition { (m.groups[it.key]?.items?.size ?: 0) > 0 }
    /** Videos in the chosen folders. */
    val videoCount = m.videos
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar("Smart Categories", { vm.pop() }, subtitle = "${"%,d".format(m.processed)} of ${"%,d".format(m.images)} images sorted", pro = ProFeature.SMART_CATEGORIES.isPro) {
                IconButton(onClick = { vm.push(Route.SmartCategoryManage) }, modifier = Modifier.testTag("manageCategories")) {
                    Icon(Icons.Filled.Tune, contentDescription = "Manage categories")
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Re-sort all images") }, onClick = { menu = false; m.rescan(metadata = false) })
                        DropdownMenuItem(text = { Text("Re-check AI provenance too") }, onClick = { menu = false; m.rescan(metadata = true) })
                    }
                }
            }
        },
    ) { pad ->
      BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
        /** Columns from the real available width (also right in split-screen): 3, or 2 when narrow. */
        val cols = SmartGridLayout.columns((maxWidth - 32.dp).value)
        /** Preview shows three rows of categories that have images; View all shows every category. */
        val shown = if (showAll) top else filled.take(cols * 3)
        val hidden = (filled.size + empty.size) - shown.size
        val vShown = if (showAllVideo) videoTop else vFilled.take(cols * 2)
        val vHidden = (vFilled.size + vEmpty.size) - vShown.size
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize().testTag("smartGrid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { StatusBanner(vm, m) }

            // ---- Smart Photo Categories
            item(span = { GridItemSpan(maxLineSpan) }) {
                CompactSectionHeader(
                    title = "Smart Photo Categories",
                    detail = "${filled.size} of ${top.size} with images",
                    open = photosOpen,
                    onToggle = { photosOpen = !photosOpen },
                    action = if (hidden > 0 || showAll) (if (showAll) "Show less" else "View all") else null,
                    onAction = { showAll = !showAll; photosOpen = true },
                    tag = "photoSection",
                )
            }
            if (photosOpen) {
                items(shown, key = { it.key }) { c ->
                    CompactCategoryTile(m, c, dim = (m.groups[c.key]?.items?.size ?: 0) == 0, locked = !vm.idUnlocked && IdLock.isPrivateKey(c.key, vm.lockedCategories)) { vm.push(Route.SmartCategoryDetail(c.key)) }
                }
                if (m.ready && shown.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "No categorised images yet. Categories fill in after the photo scan.",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ---- Smart Video Categories
            item(span = { GridItemSpan(maxLineSpan) }) {
                CompactSectionHeader(
                    title = "Smart Video Categories",
                    detail = plural(videoCount, "video") + " · ${vFilled.size} of ${videoTop.size} categories in use",
                    open = videosOpen,
                    onToggle = { videosOpen = !videosOpen },
                    action = if (vHidden > 0 || showAllVideo) (if (showAllVideo) "Show less" else "View all") else null,
                    onAction = { showAllVideo = !showAllVideo; videosOpen = true },
                    tag = "videoSection",
                )
            }
            if (videosOpen) {
                if (vm.includeVideos && videoCount > 0) {
                    items(vShown, key = { it.key }) { c ->
                        CompactCategoryTile(m, c, dim = (m.groups[c.key]?.items?.size ?: 0) == 0, locked = !vm.idUnlocked && IdLock.isPrivateKey(c.key, vm.lockedCategories)) { vm.push(Route.SmartCategoryDetail(c.key)) }
                    }
                }
                if (!vm.includeVideos || videoCount == 0 || vShown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Text(
                                when {
                                    !vm.includeVideos -> "Videos are turned off in Settings."
                                    videoCount == 0 -> "No videos in the chosen folders."
                                    else -> "Videos are being sorted. Categories appear here shortly."
                                },
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 10.dp).weight(1f),
                            )
                        }
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Sorted on your phone from on-device labels, the text in each image and the file's own details. Nothing is uploaded. " +
                        "Faces are not recognised, so leaders and celebrities are found only from text. " +
                        "\"AI Generated\" uses the file's provenance data (C2PA, IPTC, generator settings), never how an image looks. " +
                        "Guesses below ${(SmartClassifier.SHOW_AT * 100).toInt()}% confidence are not shown. You can correct any image.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
      }
    }
}

/** Column rule for the compact category grid, kept separate so it can be unit-tested. */
object SmartGridLayout {
    /** Width (dp, after side padding) below which only two columns fit comfortably. */
    const val NARROW_DP = 320f

    /** Three columns on regular phones, two on narrow screens. */
    fun columns(availableDp: Float): Int = if (availableDp < NARROW_DP) 2 else 3
}

/** Compact section heading: title, a short detail, an optional action (View all) and a collapse arrow. */
@Composable
private fun CompactSectionHeader(
    title: String, detail: String, open: Boolean, onToggle: () -> Unit,
    action: String?, onAction: () -> Unit, tag: String,
) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClickLabel = if (open) "Collapse" else "Expand", onClick = onToggle)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.semantics { heading() })
            Text(detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) TextButton(onClick = onAction, modifier = Modifier.testTag("${tag}_action")) { Text(action, fontSize = 13.sp) }
        IconButton(onClick = onToggle, modifier = Modifier.testTag("${tag}_toggle")) {
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (open) "Collapse $title" else "Expand $title")
        }
    }
}

/** Scan/sort status above the grid. */
@Composable
private fun StatusBanner(vm: AppViewModel, m: SmartCategoriesModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            m.images > 0 && m.analysed == 0 -> Banner(
                "Smart Categories use the photo scan's results. Scan your photos first; sorting starts by itself afterwards.", Brand.Blue,
            ) { TextButton(onClick = { vm.startScan() }) { Text("Scan now") } }
            m.running -> {
                Text(
                    if (m.progressTotal > 0) "Sorting ${"%,d".format(m.progressDone)} of ${"%,d".format(m.progressTotal)}…" else "Sorting…",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                )
                if (m.progressTotal > 0) LinearProgressIndicator(progress = { m.progressDone / m.progressTotal.toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            vm.scanning -> {
                Text(
                    if (vm.scanTotal > 0) (if (vm.scanStage == ScanWorker.STAGE_DOWNLOAD) "Downloading" else "Scanning") + " ${vm.scanCount}…" else "Scanning…",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                )
                if (vm.scanTotal > 0) LinearProgressIndicator(progress = { vm.scanDone / vm.scanTotal.toFloat() }, modifier = Modifier.fillMaxWidth().testTag("smartScanProgress"))
                else LinearProgressIndicator(Modifier.fillMaxWidth().testTag("smartScanProgress"))
            }
            m.analysed > m.processed -> Banner("${"%,d".format(m.analysed - m.processed)} analysed images still to sort.", Brand.Amber) {
                TextButton(onClick = { m.start() }) { Text("Sort now") }
            }
            else -> {}
        }
    }
}

/**
 * One compact category tile: small thumbnail (newest image) or the category icon, the name on up
 * to two lines, and the count. Neutral surface with a thin border; tiles in a row line up because
 * the name always reserves two lines. While [locked] the tile shows no photo and can't share.
 */
@Composable
internal fun CompactCategoryTile(m: SmartCategoriesModel, c: SmartCategory, dim: Boolean = false, locked: Boolean = false, onClick: () -> Unit) {
    /** The category's images (existing data, newest first). */
    val g = m.groups[c.key]
    /** Number of images. */
    val count = g?.items?.size ?: 0
    /** Newest image as the thumbnail. */
    val cover: Photo? = if (locked) null else g?.items?.firstOrNull()
    /** Images added in the last 7 days. */
    val recent = g?.recent ?: 0
    /** "New" on the tile: new images, or a category the scan made this week. */
    val isNew = recent > 0 || (c.justFound() && count > 0)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.alpha(if (dim) 0.55f else 1f).testTag("cat_${c.key}")
            .semantics(mergeDescendants = true) {
                contentDescription = "${c.name}, ${plural(count, if (c.isVideo) "video" else "image")}" + if (recent > 0) ", $recent new" else if (isNew) ", new" else ""
            },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.3f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (cover != null) Thumb(cover, Modifier.fillMaxSize(), px = 240)
                else Icon(smartIcon(c.icon), contentDescription = null, tint = tintFor(c), modifier = Modifier.size(28.dp))
                if (cover != null) {
                    // Small icon chip so the category is recognisable on top of any photo.
                    Box(
                        Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(smartIcon(c.icon), contentDescription = null, tint = tintFor(c), modifier = Modifier.size(14.dp)) }
                }
                if (locked) Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = tintFor(c), modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(16.dp))
                else g?.items?.let { TileShareButton(c.name, it, "share_cat_${c.key}", Modifier.align(Alignment.BottomEnd)) }
                if (isNew) {
                    Text(
                        "New", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Brand.Green, RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    c.name, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp,
                    maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(plural(count, if (c.isVideo) "video" else "image"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

// ------------------------------------------------------------------ one category

/** One category's images with subcategory filter, sort, selection and actions. */
@Composable
fun SmartCategoryDetailScreen(vm: AppViewModel, key: String) {
    /** Smart Categories state. */
    val m = smartModel(vm)
    /** For sharing. */
    val ctx = LocalContext.current
    /** The category. */
    val cat = m.categories.firstOrNull { it.key == key }
    /** Its enabled subcategories. */
    val subs = m.subcategories(key).filter { it.enabled }
    /** Selected subcategory filter (null = all). */
    var sub by remember(key) { mutableStateOf<String?>(null) }
    /** Sort order. */
    var newestFirst by remember { mutableStateOf(true) }
    /** Sort menu open? */
    var sortMenu by remember { mutableStateOf(false) }
    /** Selection scope of this screen (shared, app-wide selection). */
    val scope = "cat:$key"
    /** Selection mode on? */
    val selecting = vm.isSelecting(scope)
    SelectionBackHandler(vm, scope)
    /** "Remove from here" dialog open? */
    var confirmRemove by remember { mutableStateOf(false) }

    /** All images of the category. */
    val all = m.groups[key]?.items.orEmpty()
    /** Category the remove action applies to. */
    val shownKey = sub ?: key
    /** Images shown (filtered by subcategory). */
    val base = if (sub == null) all else m.groups[sub!!]?.items.orEmpty()
    /** Sorted by date. */
    val items = remember(base, newestFirst) { if (newestFirst) base else base.asReversed() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) SelectionTopBar(
                vm, items,
                more = buildList {
                    add(SelectionAction("Change categories…", "changeCategories") { vm.push(Route.SmartCategoryAssign(vm.selection)) })
                    if (cat != null && !cat.isUnclassified) add(SelectionAction("Remove from this category", "removeFromCategory") { confirmRemove = true })
                    add(SelectionAction("Add to album", "sel_addAlbum") { vm.push(Route.AddToAlbum(vm.selection)) })
                },
            ) else BackTopBar(cat?.name ?: "Category", { vm.pop() }, subtitle = plural(items.size, if (cat?.isVideo == true) "video" else "image")) {
                Box {
                    IconButton(onClick = { sortMenu = true }, modifier = Modifier.testTag("smartSort")) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = if (newestFirst) "Sort: newest first" else "Sort: oldest first")
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        DropdownMenuItem(text = { Text("Newest first" + if (newestFirst) " ✓" else "") }, onClick = { newestFirst = true; sortMenu = false })
                        DropdownMenuItem(text = { Text("Oldest first" + if (!newestFirst) " ✓" else "") }, onClick = { newestFirst = false; sortMenu = false })
                    }
                }
                ShareAllButton(items)
                IconButton(onClick = { vm.startSelection(scope) }, enabled = items.isNotEmpty(), modifier = Modifier.testTag("smartSelect")) {
                    Icon(Icons.Filled.Checklist, contentDescription = "Select")
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val withItems = subs.filter { (m.groups[it.key]?.items?.size ?: 0) > 0 }
                    if (withItems.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(selected = sub == null, onClick = { sub = null }, label = { Text("All ${all.size}") }) }
                            items(withItems, key = { it.key }) { s ->
                                FilterChip(
                                    selected = sub == s.key, onClick = { sub = if (sub == s.key) null else s.key },
                                    label = { Text("${s.name} ${m.groups[s.key]?.items?.size ?: 0}") },
                                    modifier = Modifier.testTag("sub_${s.key}"),
                                )
                            }
                        }
                    }
                    if (selecting) Text("Tap items to select them. Use the bin icon to delete, or ⋮ for categories and albums.", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        smartIcon(cat?.icon ?: ""), "Nothing here yet",
                        if (key == SmartCatalog.AI) "Only images whose files declare AI provenance, or come from known AI tools, appear here."
                        else "Images appear here once they are scanned and sorted. You can also add images by hand from any photo.",
                    )
                }
            }
            mediaItems(vm, scope, items) { p -> vm.push(openRoute(p, items)) }
        }
    }

    if (confirmRemove && cat != null) {
        /** The category (or subcategory) to remove from. */
        val target = m.categories.firstOrNull { it.key == shownKey } ?: cat
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${plural(vm.selection.size, "item")} from \"${target.name}\"?") },
            text = { Text("Only the category is changed; the files stay on your phone and are never deleted by this. Later scans won't put them back here.") },
            confirmButton = {
                TextButton(onClick = {
                    m.setManual(vm.selection, emptySet(), setOf(target.key))
                    confirmRemove = false; vm.endSelection()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Where tapping an item goes: the built-in player for videos, details for photos. Either way the list it
 * was opened from comes along, so a swipe (or next/previous) moves to the item beside it.
 */
fun openRoute(p: Photo, list: List<Photo>): Route =
    if (p.media.isVideo) Route.VideoPlayer(p.media.uri, list.filter { it.media.isVideo }.map { it.media.uri })
    else Route.PhotoDetail(p.media.uri, list.filter { !it.media.isVideo }.map { it.media.uri })

// ------------------------------------------------------------------ assign categories to images

/** Tick categories for one or more images; Save writes only what changed. */
@Composable
fun SmartCategoryAssignScreen(vm: AppViewModel, uris: Set<String>) {
    /** Smart Categories state. */
    val m = smartModel(vm)
    /** Categories that can be assigned. */
    /** Video categories for videos, image categories for images (both for a mixed selection). */
    val anyVideo = uris.any { m.isVideo(it) }
    val anyImage = uris.any { !m.isVideo(it) }
    val cats = m.categories.filter { it.enabled && !it.isUnclassified && ((it.isVideo && anyVideo) || (!it.isVideo && anyImage)) }
    /** Top-level categories. */
    val tops = cats.filter { it.isTop }
    // How many of the chosen images are in each category now.
    val initial = remember(uris, m.groups) {
        /** How many of the images are in each category now. */
        val counts = HashMap<String, Int>()
        uris.forEach { u -> m.effective(u).forEach { counts.merge(it, 1, Int::plus) } }
        counts
    }
    /** Starting checkbox state: none, all or some of the images. */
    fun startState(k: String) = when (initial[k] ?: 0) {
        0 -> ToggleableState.Off
        uris.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    /** Checkbox changes made by the user. */
    val state = remember(uris) { mutableStateMapOf<String, ToggleableState>() }
    /** Which categories show their subcategories. */
    val open = remember { mutableStateMapOf<String, Boolean>() }
    /** Current checkbox state. */
    fun current(k: String) = state[k] ?: startState(k)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar("Categories", { vm.pop() }, subtitle = plural(uris.size, "image")) },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Button(
                    onClick = {
                        val add = state.filter { it.value == ToggleableState.On && startState(it.key) != ToggleableState.On }.keys
                        val remove = state.filter { it.value == ToggleableState.Off && startState(it.key) != ToggleableState.Off }.keys
                        m.setManual(uris, add.toSet(), remove.toSet())
                        vm.message = "Categories updated"
                        vm.pop()
                    },
                    enabled = state.any { it.value != startState(it.key) },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp).testTag("saveCategories"),
                    shape = RoundedCornerShape(26.dp),
                ) { Text("Save") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Text(
                    "Your choices are kept: later scans never undo them. Removing a category doesn't delete any image.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(tops, key = { it.key }) { c ->
                val subs = cats.filter { it.parentKey == c.key }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        TriStateCheckbox(
                            state = current(c.key),
                            onClick = { state[c.key] = if (current(c.key) == ToggleableState.On) ToggleableState.Off else ToggleableState.On },
                            modifier = Modifier.testTag("assign_${c.key}"),
                        )
                        Icon(smartIcon(c.icon), contentDescription = null, tint = tintFor(c), modifier = Modifier.size(20.dp))
                        Text(c.name, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp).weight(1f))
                        if (subs.isNotEmpty()) IconButton(onClick = { open[c.key] = open[c.key] != true }) {
                            Icon(if (open[c.key] == true) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = "Subcategories")
                        }
                    }
                    if (open[c.key] == true) subs.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 32.dp)) {
                            TriStateCheckbox(
                                state = current(s.key),
                                onClick = {
                                    val on = current(s.key) != ToggleableState.On
                                    state[s.key] = if (on) ToggleableState.On else ToggleableState.Off
                                    if (on) state[c.key] = ToggleableState.On
                                },
                            )
                            Text(s.name, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ manage categories

/** Turn built-in categories on/off; create, rename and delete your own; rescan. */
@Composable
fun SmartCategoryManageScreen(vm: AppViewModel) {
    /** Smart Categories state. */
    val m = smartModel(vm)
    /** Category being edited. */
    var editing by remember { mutableStateOf<SmartCategory?>(null) }
    /** "New category" dialog open? */
    var creating by remember { mutableStateOf(false) }
    /** Category being deleted. */
    var deleting by remember { mutableStateOf<SmartCategory?>(null) }
    /** Built-in top-level categories. */
    val system = m.categories.filter { it.isSystem && it.isTop && !it.isVideo }
    /** Built-in video categories. */
    val systemVideo = m.categories.filter { it.isSystem && it.isTop && it.isVideo }
    /** Custom categories, and the ones the scan made. */
    val (found, custom) = m.categories.filter { !it.isSystem }.partition { it.isFound }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar("Manage categories", { vm.pop() }) {
                IconButton(onClick = { creating = true }, modifier = Modifier.testTag("newCategory")) { Icon(Icons.Filled.Add, contentDescription = "New category") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SectionTitle("Your categories") {
                    TextButton(onClick = { creating = true }) { Text("New") }
                }
            }
            if (custom.isEmpty()) {
                item {
                    Text(
                        "Create your own category. Add keywords (for example \"Kathakali, temple festival\") and images whose labels or text " +
                            "contain them are added automatically, or assign images by hand.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(custom, key = { it.key }) { c -> OwnCategoryRow(m, c, onEdit = { editing = c }, onDelete = { deleting = c }) }
            if (found.isNotEmpty()) {
                item { SectionTitle("Auto-created categories") }
                items(found, key = { it.key }) { c -> OwnCategoryRow(m, c, onEdit = { editing = c }, onDelete = { deleting = c }) }
            }
            item { SectionTitle("Built-in photo categories") }
            item { Text("Turn off categories you don't want to see. Nothing is deleted; turn them back on any time.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(system, key = { it.key }) { c ->
                AppCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(smartIcon(c.icon), tintFor(c))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(c.name, fontWeight = FontWeight.Bold)
                        }
                        Switch(checked = c.enabled, onCheckedChange = { m.setEnabled(c.key, it) }, modifier = Modifier.testTag("enable_${c.key}"))
                    }
                }
            }
            item { SectionTitle("Built-in video categories") }
            items(systemVideo, key = { it.key }) { c ->
                AppCard(padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(smartIcon(c.icon), tintFor(c))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(c.name, fontWeight = FontWeight.Bold)
                        }
                        Switch(checked = c.enabled, onCheckedChange = { m.setEnabled(c.key, it) }, modifier = Modifier.testTag("enable_${c.key}"))
                    }
                }
            }
            item { SectionTitle("Sorting") }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { m.rescan(metadata = false); vm.message = "Re-sorting all images" }) { Text("Re-sort all images") }
                    OutlinedButton(onClick = { m.rescan(metadata = true); vm.message = "Re-sorting and re-checking provenance" }) { Text("Re-check AI provenance") }
                }
            }
            vm.message?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) } }
        }
    }

    if (creating) CategoryDialog("New category", "", "", "Create", onDismiss = { creating = false }, askType = true) { name, kw, forVideo ->
        creating = false
        m.createCustom(name, kw, forVideo)
    }
    editing?.let { c ->
        CategoryDialog("Edit category", c.name, c.keywords.joinToString(", "), "Save", onDismiss = { editing = null }) { name, kw, _ ->
            editing = null
            m.updateCustom(c.key, name, kw)
        }
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${c.name}\"?") },
            text = { Text("Only the category is deleted. Your photos stay on your phone and in your albums." + if (c.isFound) " Scans won't make it again." else "") },
            confirmButton = { TextButton(onClick = { m.deleteCustom(c.key); deleting = null }) { Text("Delete category") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** One category the user can rename or delete: their own, or one the scan made. */
@Composable
private fun OwnCategoryRow(m: SmartCategoriesModel, c: SmartCategory, onEdit: () -> Unit, onDelete: () -> Unit) {
    AppCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(smartIcon(c.icon), tintFor(c))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(c.name, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        c.keywords.isNotEmpty() -> "Keywords: " + c.keywords.joinToString(", ") + " · "
                        c.isFound -> ""
                        else -> "No keywords: assign images by hand · "
                    } + plural(m.groups[c.key]?.items?.size ?: 0, "image"),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Rename ${c.name}") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete ${c.name}") }
        }
    }
}

/** Dialog for a category's name and keywords. */
@Composable
private fun CategoryDialog(
    title: String, name: String, keywords: String, confirm: String, onDismiss: () -> Unit, askType: Boolean = false,
    onConfirm: (String, List<String>, Boolean) -> Unit,
) {
    /** For videos (only asked when creating). */
    var forVideo by remember { mutableStateOf(false) }
    /** Name being typed. */
    var n by remember { mutableStateOf(name) }
    /** Keywords being typed. */
    var k by remember { mutableStateOf(keywords) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = n, onValueChange = { n = it.take(40) }, singleLine = true, label = { Text("Name") }, modifier = Modifier.testTag("categoryName"))
                OutlinedTextField(value = k, onValueChange = { k = it.take(400) }, label = { Text("Keywords, comma separated (optional)") })
                if (askType) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("For videos", modifier = Modifier.weight(1f))
                    Switch(checked = forVideo, onCheckedChange = { forVideo = it }, modifier = Modifier.testTag("categoryForVideo"))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(n.trim(), k.split(',').map { it.trim() }.filter { it.isNotEmpty() }, forVideo) }, enabled = n.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ section on the photo screen

/** Smart Categories facts for one image on the photo screen. */
@Composable
fun SmartCategorySection(vm: AppViewModel, p: Photo) {
    /** Smart Categories state. */
    val m = smartModel(vm)
    /** The image URI. */
    val uri = p.media.uri
    // Recomputed whenever the store changes (the model's groups change with it).
    val eff = remember(uri, m.groups) { m.effective(uri) }
    /** Saved classifications by key. */
    val hits = remember(uri, m.groups) { m.hits(uri).associateBy { it.key } }
    /** Saved origin. */
    val origin = remember(uri, m.groups) { m.origin(uri) }
    /** Matched words/labels ("Why these categories?"). */
    var why by remember(uri) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(uri, m.groups) { why = m.tags(uri).filter { it.kind == SmartTag.EVIDENCE }.map { it.value } }
    /** Explanation expanded? */
    var showWhy by remember { mutableStateOf(false) }
    /** Top-level categories, A to Z. */
    val tops = m.categories.filter { it.key in eff && it.isTop }
    /** Subcategories. */
    val subs = m.categories.filter { it.key in eff && !it.isTop }

    AppCard(Modifier.testTag("smartSection")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Smart Categories", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.push(Route.SmartCategoryAssign(setOf(uri))) }, modifier = Modifier.testTag("editSmart")) { Text("Change") }
        }
        if (!m.isProcessed(uri) && eff.isEmpty()) {
            Text(
                if (p.info == null) "Not sorted yet — it will be after the photo scan." else "Not sorted yet.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (tops.isEmpty()) {
            // Already in an album category (Food, Screenshots...)? Then it isn't unclassified.
            val albumCats = remember(p) { m.albumCategories(p) }
            Text(
                if (albumCats.isEmpty()) "Unclassified" else "In " + albumCats.joinToString(", ") { it.title },
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Primary: ${tops.first().name}" + if (tops.size > 1) " · Also: " + tops.drop(1).joinToString(", ") { it.name } else "",
                fontSize = 14.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (tops + subs).forEach { c ->
                    val h = hits[c.key]
                    val word = when {
                        h == null -> ""
                        h.source == Source.MANUAL -> " · set by you"
                        h.confidence >= SmartClassifier.LIKELY -> " · likely"
                        else -> " · possibly"
                    }
                    AssistChip(onClick = { vm.push(Route.SmartCategoryDetail(c.key)) }, label = { Text(c.name + word, fontSize = 12.sp) })
                }
            }
        }
        m.contentType(uri)?.let { Text("Content type: $it", fontSize = 14.sp) }
        m.language(uri)?.let { Text("Text language: ${it.title}", fontSize = 14.sp) }
        origin?.let { o ->
            Spacer(Modifier.height(4.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            val color = when (o.status) {
                ProvenanceStatus.CONFIRMED_AI, ProvenanceStatus.LIKELY_AI -> Brand.Purple
                ProvenanceStatus.POSSIBLY_EDITED -> Brand.Amber
                ProvenanceStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text("Origin: ${o.status.title}" + (o.generator?.let { " ($it)" } ?: ""), color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            o.evidence.forEach { Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (why.isNotEmpty()) {
            Text(
                if (showWhy) "Hide why" else "Why these categories?", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp).clickable { showWhy = !showWhy },
            )
            if (showWhy) Text("Matched: " + why.joinToString(", "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(1.dp))
    }
}
