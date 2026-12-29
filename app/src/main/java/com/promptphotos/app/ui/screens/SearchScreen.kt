/*
  FILE OVERVIEW
  Search (opened from the Photos top bar): search box, three dropdown filter chips (media, date, category), recent searches,
  category tiles and quick searches before typing, then a result count and the result grid.
*/

@file:OptIn(ExperimentalMaterial3Api::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Category
import com.promptphotos.app.domain.DateFilter
import com.promptphotos.app.domain.MediaFilter
import com.promptphotos.app.domain.SearchFilters
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.mediaItems
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand

/** A ready-made search: short label, the text it searches for, and its icon. */
private data class Shortcut(val label: String, val query: String, val icon: ImageVector)

/** Category tiles under "Browse", shown before the user types (A to Z). */
private val BROWSE = listOf(
    Shortcut("Documents", "Documents", Icons.Outlined.Description),
    Shortcut("Food", "Food", Icons.Outlined.Restaurant),
    Shortcut("People", "Family", Icons.Outlined.People),
    Shortcut("Pets", "Pets", Icons.Outlined.Pets),
    Shortcut("Receipts", "Receipts", Icons.Outlined.ReceiptLong),
    Shortcut("Screenshots", "Screenshots", Icons.Outlined.Smartphone),
    Shortcut("Travel", "Travel", Icons.Outlined.Place),
    Shortcut("Vehicles", "Cars", Icons.Outlined.DirectionsCar),
)

/** Cards under "Quick searches". */
private val QUICK = listOf(
    Shortcut("Payments", "Payment screenshots", Icons.Outlined.CreditCard),
    Shortcut("Train tickets", "Train ticket", Icons.Outlined.ConfirmationNumber),
    Shortcut("Large videos", "Large videos", Icons.Outlined.Videocam),
    Shortcut("Last month", "Photos from last month", Icons.Outlined.CalendarMonth),
)

/** Selection scope of the search results. */
private const val SEARCH_SCOPE = "search"

/** Search (opened from the Photos top bar). Results can be selected, shared and deleted like any grid. */
@Composable
fun SearchTab(vm: AppViewModel) {
    val focus = LocalFocusManager.current
    val f = vm.searchFilters
    val active = vm.searchText.isNotBlank() || f != SearchFilters()
    SelectionBackHandler(vm, SEARCH_SCOPE)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Search field in the top bar.
        topBar = {
            if (vm.isSelecting(SEARCH_SCOPE)) SelectionTopBar(
                vm, vm.searchResults,
                more = listOf(SelectionAction("Add to album") { vm.push(Route.AddToAlbum(vm.selection)) }),
            ) else BackTopBar("Search", { vm.pop() })
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedTextField(
                    value = vm.searchText,
                    onValueChange = { vm.setSearch(it.take(120)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("searchField"),
                    placeholder = { Text("Red car, kids on a beach, dates…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (vm.searchText.isNotEmpty()) IconButton(onClick = { vm.setSearch("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(26.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.commitSearch(); focus.clearFocus() }),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Filters(vm, f) }

            if (vm.photos.isNotEmpty() && vm.orgStats.categorised == 0 && vm.photos.none { it.info != null }) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Banner("Scan photos to search by content.", Brand.Blue)
                }
            }

            if (!active) {
                item(span = { GridItemSpan(maxLineSpan) }) { PictureSearchNote(vm) }
                if (vm.recentSearches.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionTitle("Recent", Modifier.padding(top = 12.dp)) { TextButton(onClick = { vm.clearRecentSearches() }) { Text("Clear") } }
                    }
                    vm.recentSearches.forEach { r ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.setSearch(r) }.padding(start = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                Text(r, modifier = Modifier.weight(1f).padding(start = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                IconButton(onClick = { vm.removeRecentSearch(r) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove $r", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionTitle("Browse")
                        BROWSE.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { s -> BrowseTile(s, Modifier.weight(1f)) { vm.setSearch(s.query); vm.commitSearch(s.query) } }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("Quick searches", Modifier.padding(bottom = 4.dp))
                        QUICK.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { s -> QuickCard(s, Modifier.weight(1f)) { vm.setSearch(s.query); vm.commitSearch(s.query) } }
                            }
                        }
                    }
                }
                return@LazyVerticalGrid
            }

            // Result count, with what the query was understood as in a few words.
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                    if (vm.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            plural(vm.searchResults.size, "result"),
                            fontWeight = FontWeight.Bold, modifier = Modifier.testTag("resultCount"),
                        )
                        Text(
                            vm.searchQuery.explain().joinToString(" · "),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f).padding(start = 12.dp),
                        )
                    }
                }
            }
            if (vm.searchResults.isEmpty() && !vm.searching) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        Icons.Filled.SearchOff, "Nothing found",
                        "Try fewer or simpler words for what the photo shows, or a word that appears in it.",
                    )
                }
            }
            mediaItems(vm, SEARCH_SCOPE, vm.searchResults) { p ->
                vm.commitSearch()
                vm.push(openRoute(p, vm.searchResults))
            }
        }
    }
}

/** Three dropdown filter chips: media type, date range and category. A chip is highlighted while its filter is on. */
@Composable
private fun Filters(vm: AppViewModel, f: SearchFilters) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        item {
            DropdownChip(
                label = if (f.media == MediaFilter.ALL) "All media" else f.media.label,
                on = f.media != MediaFilter.ALL,
                options = MediaFilter.entries.map { m -> (if (m == MediaFilter.ALL) "All media" else m.label) to { vm.setFilters(f.copy(media = m)) } },
            )
        }
        item {
            DropdownChip(
                label = f.date.label, on = f.date != DateFilter.ANY,
                options = DateFilter.entries.map { d -> d.label to { vm.setFilters(f.copy(date = d)) } },
            )
        }
        item {
            DropdownChip(
                label = f.category?.title ?: "Category", on = f.category != null,
                options = listOf("Any category" to { vm.setFilters(f.copy(category = null)) }) +
                    Category.alphabetical.map { c -> c.title to { vm.setFilters(f.copy(category = c)) } },
            )
        }
    }
}

/** A filter chip with a down arrow that opens a menu of [options] (label to action). */
@Composable
private fun DropdownChip(label: String, on: Boolean, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = on, onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
            shape = RoundedCornerShape(18.dp),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, pick) -> DropdownMenuItem(text = { Text(text) }, onClick = { pick(); open = false }) }
        }
    }
}

/** A category tile under "Browse": a monochrome icon in a rounded square, with a short label under it. */
@Composable
private fun BrowseTile(s: Shortcut, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(s.icon, contentDescription = null, modifier = Modifier.size(26.dp)) }
        }
        Text(s.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    }
}

/** A card under "Quick searches": monochrome icon and a short label. */
@Composable
private fun QuickCard(s: Shortcut, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier.height(48.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(s.icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(s.label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
        }
    }
}
