/*
  FILE OVERVIEW
  Google Drive backup screens: the "Google Drive backup" section of Settings (sign in, options,
  Back up now, sign out) and the picker of Smart Categories and albums to back up.
*/

package com.promptphotos.app.ui.screens

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.backup.BackupPlanner
import com.promptphotos.app.smartcat.SmartCategoriesModel
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.findActivity

/** Settings rows of the Drive backup; shown inside the "Google Drive backup" section. */
@Composable
fun BackupSettings(vm: AppViewModel) {
    val b = vm.backup
    val ctx = LocalContext.current
    // Google's account and consent dialog.
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        b.onDialogResult(r.resultCode, r.data)
    }
    LaunchedEffect(Unit) { b.refreshResult() }

    if (b.account.isEmpty()) {
        Button(
            onClick = { ctx.findActivity()?.let { a -> b.signIn(a) { pi -> dialog.launch(IntentSenderRequest.Builder(pi.intentSender).build()) } } },
            enabled = !b.signingIn,
            modifier = Modifier.testTag("driveSignIn"),
        ) { Text(if (b.signingIn) "Signing in…" else "Sign in with Google") }
        b.error?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        return
    }

    Text(b.account, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    // Access was removed in the Google account: offer to sign in again.
    if (b.lastResult.startsWith("Sign in again")) {
        Button(onClick = { ctx.findActivity()?.let { a -> b.signIn(a) { pi -> dialog.launch(IntentSenderRequest.Builder(pi.intentSender).build()) } } }, enabled = !b.signingIn) {
            Text("Sign in again")
        }
    }
    Column(Modifier.fillMaxWidth().clickable { vm.push(Route.Backup) }.padding(vertical = 2.dp)) {
        Text("Categories to back up", fontWeight = FontWeight.SemiBold)
        Text(if (b.targets.isEmpty()) "None chosen" else "${b.targets.size} chosen", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
    BackupSwitch("Wi‑Fi only", b.wifiOnly) { b.changeWifiOnly(it) }
    BackupSwitch("Only while charging", b.chargingOnly) { b.changeChargingOnly(it) }
    HorizontalDivider()

    when {
        b.running && b.waiting -> Text(if (b.wifiOnly) "Waiting for Wi‑Fi" else "Waiting to start", fontSize = 13.sp)
        b.running -> {
            Text(if (b.total > 0) "Backing up ${b.done} of ${b.total}" else "Backing up…", fontSize = 13.sp)
            if (b.total > 0) LinearProgressIndicator(progress = { b.done / b.total.toFloat() }, modifier = Modifier.fillMaxWidth())
        }
        b.lastRunAt > 0 -> Text(
            "${b.lastResult} · ${DateUtils.getRelativeTimeSpanString(b.lastRunAt)}",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (b.running) OutlinedButton(onClick = { b.stop() }) { Text("Stop") }
        else Button(onClick = { b.backUpNow() }, enabled = b.targets.isNotEmpty(), modifier = Modifier.testTag("driveBackUpNow")) { Text("Back up now") }
        TextButton(onClick = { b.signOut() }) { Text("Sign out") }
    }
}

/** A switch row of the backup options. */
@Composable
private fun BackupSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }) {
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Choose the Smart Categories and albums whose photos go to Google Drive. */
@Composable
fun BackupPickerScreen(vm: AppViewModel) {
    val b = vm.backup
    val m: SmartCategoriesModel = viewModel()
    LaunchedEffect(vm.photos) { m.setPhotos(vm.photos) }
    // Top-level photo categories the user hasn't hidden.
    val cats = m.categories.filter { it.isTop && it.enabled && !it.isVideo && !it.isUnclassified }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar("Back up to Drive", { vm.pop() }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            item { PickerHeader("Smart Categories") }
            items(cats, key = { "c" + it.key }) { c ->
                val id = BackupPlanner.categoryId(c.key)
                PickRow(c.name, m.group(c.key)?.items?.size ?: 0, id in b.targets, "backupCat_${c.key}") { b.toggle(id) }
            }
            item { PickerHeader("Your albums") }
            if (vm.albums.isEmpty()) item { Text("No albums yet", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(vm.albums, key = { "a" + it.id }) { a ->
                val id = BackupPlanner.albumId(a.id)
                PickRow(a.name, vm.albumLinks[a.id]?.size ?: 0, id in b.targets, "backupAlbum_${a.id}") { b.toggle(id) }
            }
        }
    }
}

/** A heading in the picker. */
@Composable
private fun PickerHeader(title: String) {
    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

/** One category or album with its item count and a checkbox. */
@Composable
private fun PickRow(name: String, count: Int, checked: Boolean, tag: String, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).testTag(tag).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
