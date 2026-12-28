/*
  FILE OVERVIEW
  The Organise tab of the bottom bar: the scan status with Scan / Stop, smart organisation progress,
  the "Organise with a prompt" box, and every Smart Category that holds photos or videos as a tile.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.ui.components.ProBadge
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.SearchAction
import com.promptphotos.app.ui.components.SectionTitle
import com.promptphotos.app.ui.components.SettingsAction

/** The Organise tab: scan, the prompt box, every Smart Category with photos, and organisation progress. */
@Composable
fun OrganiseTab(vm: AppViewModel, access: AccessActions) {
    val m = smartModel(vm)
    /** Photo and video categories that hold something, A to Z (the model keeps them sorted), photos first. */
    val cats = m.categories.filter { it.isTop && it.enabled && (m.groups[it.key]?.items?.size ?: 0) > 0 }.sortedBy { it.isVideo }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { LargeTitleHeader("Organise") { SearchAction(vm); SettingsAction(vm) } },
    ) { pad ->
      BoxWithConstraints(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
        val cols = SmartGridLayout.columns((maxWidth - 32.dp).value)
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize().testTag("organiseTab"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = pad.calculateBottomPadding() + FloatingBarSpace + 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (vm.access != Access.FULL) item(span = { GridItemSpan(maxLineSpan) }) { AccessBanner(vm, access) }
            item(span = { GridItemSpan(maxLineSpan) }) { ScanCard(vm) }
            item(span = { GridItemSpan(maxLineSpan) }) { PromptBox(vm) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle("Smart Categories", pro = ProFeature.SMART_CATEGORIES.isPro) {
                    TextButton(onClick = { vm.push(Route.SmartCategories) }, modifier = Modifier.testTag("smartCategoriesEntry")) { Text("View all") }
                }
            }
            if (cats.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Categories fill in after the photo scan.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(cats, key = { it.key }) { c ->
                CompactCategoryTile(m, c, locked = !vm.idUnlocked && IdLock.isPrivateKey(c.key, vm.lockedCategories)) { vm.push(Route.SmartCategoryDetail(c.key)) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { OrganisationCard(vm) }
        }
      }
    }
}

/** "Organise with a prompt" on the tab itself: type and press the arrow, or tap a ready-made one. Both open the result. */
@Composable
private fun PromptBox(vm: AppViewModel) {
    val run: (String) -> Unit = { text ->
        if (text.isNotBlank() && !vm.organizing && vm.photos.isNotEmpty() && vm.proAllows(ProFeature.PROMPT_ORGANISE)) { vm.organize(text); vm.push(Route.Organise) }
    }
    Column(Modifier.testTag("organiseEntry"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = vm.prompt, onValueChange = { vm.prompt = it }, singleLine = true,
            placeholder = { Text("Organise with a prompt", maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ProFeature.PROMPT_ORGANISE.isPro && vm.prompt.isEmpty()) ProBadge()
                    IconButton(onClick = { run(vm.prompt) }, enabled = vm.prompt.isNotBlank() && !vm.organizing, modifier = Modifier.testTag("promptGo")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Organise")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { run(vm.prompt) }),
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier.fillMaxWidth().testTag("promptField"),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Results saved earlier come first; they and the ready-made prompts open the result page.
            items(vm.savedViews) { v -> AssistChip({ if (vm.proAllows(ProFeature.PROMPT_ORGANISE)) { vm.openSaved(v); vm.push(Route.Organise) } }, { Text(v.prompt, maxLines = 1) }) }
            items(PRESETS) { p -> AssistChip({ run(p) }, { Text(p) }) }
        }
    }
}
