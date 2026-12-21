/*
  FILE OVERVIEW
  The Organise tab of the bottom bar: the scan status with Scan / Stop, smart organisation progress,
  and the ways to organise (Smart Categories and "Organise with a prompt").
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.ui.components.ProFeature
import com.promptphotos.app.ui.components.CategoryRow
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.ui.components.LargeTitleHeader
import com.promptphotos.app.ui.components.SettingsAction
import com.promptphotos.app.ui.theme.Brand

/** The Organise tab: scan, organisation progress, Smart Categories and Organise with a prompt. */
@Composable
fun OrganiseTab(vm: AppViewModel, access: AccessActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { LargeTitleHeader("Organise") { SettingsAction(vm) } },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).testTag("organiseTab"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = pad.calculateBottomPadding() + FloatingBarSpace + 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AccessBanner(vm, access) }
            item { ScanCard(vm) }
            item { OrganisationCard(vm) }
            item {
                Box(Modifier.testTag("smartCategoriesEntry")) {
                    CategoryRow(Icons.Filled.Category, Brand.Purple, "Smart Categories", "Sorted by topic", "", pro = ProFeature.SMART_CATEGORIES.isPro) { vm.push(Route.SmartCategories) }
                }
            }
            item {
                Box(Modifier.testTag("organiseEntry")) {
                    CategoryRow(Icons.Filled.AutoAwesome, Brand.Blue, "Organise with a prompt", "Type what you want", "", pro = ProFeature.PROMPT_ORGANISE.isPro) { vm.push(Route.Organise) }
                }
            }
        }
    }
}
