/*
  FILE OVERVIEW
  Search (opened from the Photos top bar): search box, filter chips (media, date, category), suggestions and recent searches,
  an explanation of what is being matched, and the result grid.
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.SuggestionChip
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

/** Ready-made searches shown before the user types. */
private val SUGGESTIONS = listOf(
    "Screenshots", "Receipts", "Documents", "Food", "Travel", "Family", "Cars", "Pets",
    "Payment screenshots", "Train ticket", "Large videos", "Photos from last month",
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
                    modifier = Modifier.fillMaxWidth().testTag("searchField"),
                    placeholder = { Text("Try \"car photos\" or \"payment screenshots\"") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (vm.searchText.isNotEmpty()) IconButton(onClick = { vm.setSearch("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.commitSearch(); focus.clearFocus() }),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Filters(vm, f) }

            if (vm.photos.isNotEmpty() && vm.orgStats.categorised == 0 && vm.photos.none { it.info != null }) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Banner("Search by category and text works once photos are scanned. Dates, file names and videos work now.", Brand.Blue)
                }
            }

            if (!active) {
                // Example searches when the box is empty.
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Suggested") }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SUGGESTIONS.forEach { s -> SuggestionChip(onClick = { vm.setSearch(s); vm.commitSearch(s) }, label = { Text(s) }) }
                    }
                }
                if (vm.recentSearches.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        // Recent searches with a "Clear" action.
                        SectionTitle("Recent searches") { TextButton(onClick = { vm.clearRecentSearches() }) { Text("Clear") } }
                    }
                    vm.recentSearches.forEach { r ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.setSearch(r) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                Text(r, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SearchNote(vm) }
                return@LazyVerticalGrid
            }

            // What the query was understood as, in plain words.
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 4.dp)) {
                    val parts = vm.searchQuery.explain()
                    if (parts.isNotEmpty()) {
                        Text("Searching for", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            parts.forEach { SuggestionChip(onClick = {}, label = { Text(it, fontSize = 12.sp) }) }
                        }
                    }
                    if (vm.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        plural(vm.searchResults.size, "result"),
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).testTag("resultCount"),
                    )
                }
            }
            if (vm.searchResults.isEmpty() && !vm.searching) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        Icons.Filled.SearchOff, "Nothing found",
                        "Try fewer words, a category such as \"food\", or a word that appears in the picture.",
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SearchNote(vm) }
            }
            mediaItems(vm, SEARCH_SCOPE, vm.searchResults) { p ->
                vm.commitSearch()
                vm.push(openRoute(p, vm.searchResults))
            }
        }
    }
}

/** Filter chips: photos/videos, date range and category. */
@Composable
private fun Filters(vm: AppViewModel, f: SearchFilters) {
    var dateOpen by remember { mutableStateOf(false) }
    var catOpen by remember { mutableStateOf(false) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        items(MediaFilter.entries) { m ->
            FilterChip(f.media == m, { vm.setFilters(f.copy(media = m)) }, { Text(m.label) })
        }
        item {
            Box {
                FilterChip(f.date != DateFilter.ANY, { dateOpen = true }, { Text(f.date.label) })
                DropdownMenu(expanded = dateOpen, onDismissRequest = { dateOpen = false }) {
                    DateFilter.entries.forEach { d ->
                        DropdownMenuItem(text = { Text(d.label) }, onClick = { vm.setFilters(f.copy(date = d)); dateOpen = false })
                    }
                }
            }
        }
        item {
            Box {
                FilterChip(f.category != null, { catOpen = true }, { Text(f.category?.title ?: "Any category") })
                DropdownMenu(expanded = catOpen, onDismissRequest = { catOpen = false }) {
                    DropdownMenuItem(text = { Text("Any category") }, onClick = { vm.setFilters(f.copy(category = null)); catOpen = false })
                    Category.entries.forEach { c ->
                        DropdownMenuItem(text = { Text(c.title) }, onClick = { vm.setFilters(f.copy(category = c)); catOpen = false })
                    }
                }
            }
        }
    }
}

/** Says plainly how search works, so it never seems to understand more than it does. */
@Composable
private fun SearchNote(vm: AppViewModel) {
    Text(
        if (vm.searchUnderstandsImages) "Search compares picture content on your phone."
        else "Search matches words against categories, on-device labels, text found in pictures (OCR), dates and file names. " +
            "It doesn't understand what a picture shows beyond those labels. Text is read only in photos you ask for (Settings → Text in photos). Everything runs on your phone.",
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
    )
}
