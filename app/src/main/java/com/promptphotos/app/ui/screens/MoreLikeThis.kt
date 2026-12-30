/*
  FILE OVERVIEW
  "More like this": photos that look like the open one, from what Smart scan's picture model saw
  (domain/PhotoSearch.kt). A strip under the photo shows the closest ones; "See all" opens them as a grid.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.plural
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SelectionAction
import com.promptphotos.app.ui.components.SelectionBackHandler
import com.promptphotos.app.ui.components.SelectionTopBar
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.components.mediaItems

/** Selection scope of the grid. */
private const val ALIKE_SCOPE = "alike"
/** Photos in the strip under the photo. */
private const val STRIP = 12

/** Photos like [uri], worked out in the background again when the library or the lock changes; null while working. */
@Composable
private fun alikeState(vm: AppViewModel, uri: String): State<List<Photo>?> =
    produceState<List<Photo>?>(null, uri, vm.photos, vm.idUnlocked, vm.privateUris) { value = vm.alike(uri) }

/** The strip under an open photo; nothing if no photo looks like it. */
@Composable
fun MoreLikeThisStrip(vm: AppViewModel, uri: String) {
    val alike by alikeState(vm, uri)
    val list = alike.orEmpty()
    if (list.isEmpty()) return
    Column(Modifier.testTag("moreLikeThis")) {
        SectionTitle("More like this", pro = ProFeature.MORE_LIKE_THIS.isPro) {
            TextButton(onClick = { vm.push(Route.MoreLikeThis(uri)) }, modifier = Modifier.testTag("alikeAll")) { Text("See all ${list.size}") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list.take(STRIP), key = { it.media.uri }) { p ->
                Thumb(p, Modifier.size(84.dp)) { if (vm.proAllows(ProFeature.MORE_LIKE_THIS)) vm.push(openRoute(p, list)) }
            }
        }
    }
}

/** Every photo that looks like [uri], the most alike first. Selecting works as in any grid. */
@Composable
fun MoreLikeThisScreen(vm: AppViewModel, uri: String) {
    val alike by alikeState(vm, uri)
    val list = alike.orEmpty()
    SelectionBackHandler(vm, ALIKE_SCOPE)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (vm.isSelecting(ALIKE_SCOPE)) SelectionTopBar(
                vm, list,
                more = listOf(SelectionAction("Add to album") { vm.push(Route.AddToAlbum(vm.selection)) }),
            ) else BackTopBar("More like this", { vm.pop() }, subtitle = if (alike == null) null else plural(list.size, "photo"), pro = ProFeature.MORE_LIKE_THIS.isPro)
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize().padding(pad).testTag("alikeGrid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (alike != null && list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Outlined.ImageSearch, "Nothing similar", "No other photo looks like this one.")
            }
            mediaItems(vm, ALIKE_SCOPE, list) { p -> vm.push(openRoute(p, list)) }
        }
    }
}

/** On Search and Similar photos: what is missing before photos can be found by how they look. Nothing once it works. */
@Composable
fun PictureSearchNote(vm: AppViewModel, modifier: Modifier = Modifier) {
    if (vm.photos.none { it.info != null }) return
    // After the trial a scan no longer looks at pictures, so offering one would lead nowhere.
    if (ProFeature.VISUAL_SORT.isPro && !vm.proUnlocked) {
        if (vm.picturesMissing || !vm.visualSort) Banner("Finding photos by what they show needs Smart scan, a Pro feature.", modifier = modifier) {
            TextButton(onClick = { vm.askUpgrade(ProFeature.VISUAL_SORT) }, modifier = Modifier.testTag("pictureSearchPro")) { Text("Upgrade") }
        }
    } else if (!vm.visualSort) Banner("Turn on Smart scan to find photos by what they show.", modifier = modifier) {
        TextButton(onClick = { vm.updateVisualSort(true) }, modifier = Modifier.testTag("pictureSearchOn")) { Text("Turn on and scan") }
    } else if (vm.picturesMissing && !vm.scanning) Banner("Scan once more to find photos by what they show.", modifier = modifier) {
        TextButton(onClick = { vm.startScan() }, modifier = Modifier.testTag("pictureSearchScan")) { Text("Scan now") }
    }
}
