/*
  FILE OVERVIEW
  The popup shown when the user taps Scan for the first time: Smart sorting (ticked) and extra text
  languages (unticked), each with its download size. "Start scan" downloads the choices and then
  scans; "Skip" scans without downloads. Both choices can be changed later in Settings.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.SetupItem

/** The first-scan setup, shown while [AppViewModel.scanSetup] is true. Closing it neither scans nor counts as an answer. */
@Composable
fun ScanSetupDialog(vm: AppViewModel) {
    if (!vm.scanSetup) return
    /** Already on this phone (turned on in Settings before the first scan): nothing to choose. */
    val here = vm.textLangs.toSet() + if (vm.visualSort) setOf(ScanSetup.SMART_SORTING) else emptySet()
    /** Ticked ids; an ArrayList so it survives rotation. */
    var ticked by rememberSaveable { mutableStateOf(arrayListOf(ScanSetup.SMART_SORTING)) }
    val chosen = ticked.toSet() - here
    /** One row of the popup. */
    @Composable
    fun item(i: SetupItem) = SetupRow(i, ticked = i.id in here || i.id in ticked, here = i.id in here) {
        ticked = ArrayList(if (i.id in ticked) ticked - i.id else ticked + i.id)
    }
    AlertDialog(
        onDismissRequest = { vm.dismissScanSetup() },
        modifier = Modifier.testTag("scanSetup"),
        title = { Text("Set up your first scan") },
        text = {
            Column {
                // The choices scroll; the total below them stays in view.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    item(ScanSetup.ITEMS.first())
                    Spacer(Modifier.height(12.dp))
                    Text("Read text in other languages", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text("English is built in. More languages can make the scan much slower.", fontSize = 13.sp)
                    ScanSetup.ITEMS.drop(1).forEach { item(it) }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (chosen.isEmpty()) "Nothing to download" else "Download: ${IndicText.sizeLabel(ScanSetup.bytes(chosen))}",
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("setupTotal"),
                )
                Text("You can change this in Settings.", fontSize = 13.sp)
            }
        },
        confirmButton = { Button(onClick = { vm.finishScanSetup(chosen) }, modifier = Modifier.testTag("setupStart")) { Text("Start scan") } },
        dismissButton = { TextButton(onClick = { vm.finishScanSetup(emptySet()) }, modifier = Modifier.testTag("setupSkip")) { Text("Skip") } },
    )
}

/** A checkbox, the name, and the size (or "On" if it is already on the phone). */
@Composable
private fun SetupRow(item: SetupItem, ticked: Boolean, here: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = ticked, enabled = !here, role = Role.Checkbox, onValueChange = { onToggle() })
            .testTag("setup_${item.id}"),
    ) {
        Checkbox(checked = ticked, onCheckedChange = null, enabled = !here)
        Text(item.title, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(if (here) "On" else IndicText.sizeLabel(item.bytes), fontSize = 13.sp)
    }
}
