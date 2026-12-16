/*
  FILE OVERVIEW
  The update popup: version, "What's new" lines, and Update / Later. Shows download progress.
*/

package com.promptphotos.app.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** Checks once on launch and shows the popup when a newer build exists. */
@Composable
fun UpdatePopup() {
    LaunchedEffect(Unit) { Updater.check() }
    val info = Updater.available ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val progress = Updater.progress
    val busy = progress != null
    AlertDialog(
        onDismissRequest = { if (!busy) Updater.dismiss() },
        properties = DialogProperties(dismissOnClickOutside = !busy, dismissOnBackPress = !busy),
        modifier = Modifier.testTag("updateDialog"),
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text("Update available") },
        text = {
            Column {
                Text("Version ${info.versionName}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (info.notes.isNotEmpty()) {
                    Spacer(Modifier.size(12.dp))
                    Text("What's new", style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(top = 4.dp)) {
                        info.notes.forEach { line ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text("•  ")
                                Text(line)
                            }
                        }
                    }
                }
                if (busy) {
                    Spacer(Modifier.size(16.dp))
                    if (progress!! < 0f) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                if (Updater.failed) {
                    Spacer(Modifier.size(12.dp))
                    Text("Download failed", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { scope.launch { Updater.update(ctx) } }, enabled = !busy, modifier = Modifier.testTag("updateNow")) {
                Text(if (Updater.failed) "Retry" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = { Updater.dismiss() }, enabled = !busy) { Text("Later") }
        },
    )
}
