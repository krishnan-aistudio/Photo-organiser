/*
  FILE OVERVIEW
  The screen Android opens when someone taps "Clear storage" for this app in the phone's Settings.
  Because the manifest names it (android:manageSpaceActivity), Settings opens it instead of erasing
  the app's albums, categories, favourites and settings. It can only clear temporary files.
*/

package com.promptphotos.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.promptphotos.app.data.DeviceInfo
import com.promptphotos.app.data.Prefs
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hosts [ManageSpaceScreen]. Started by the phone's Settings app, never from inside this app. */
class ManageSpaceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val theme = Prefs(this).theme
        setContent { AppTheme(theme) { ManageSpaceScreen(onBack = ::finish) } }
    }
}

/** Shows what is kept and what is temporary, with one button that clears the temporary files. */
@Composable
fun ManageSpaceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    /** Kept bytes and temporary bytes; null until measured. */
    var sizes by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { sizes = measure(ctx) }

    Scaffold(topBar = { BackTopBar("Storage", onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SizeRow("Albums, categories and settings", "Always kept", sizes?.first)
                    SizeRow("Temporary files", "Safe to clear", sizes?.second)
                }
            }
            Button(
                onClick = {
                    clearing = true
                    scope.launch {
                        clearTemporaryFiles(ctx)
                        sizes = measure(ctx)
                        clearing = false
                    }
                },
                enabled = !clearing,
                modifier = Modifier.fillMaxWidth().testTag("clear_temporary"),
            ) { Text("Clear temporary files") }
        }
    }
}

/** A name, a short note and a size. */
@Composable
private fun SizeRow(title: String, note: String, bytes: Long?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(bytes?.let(::formatBytes) ?: "…")
    }
}

/** Kept bytes and temporary bytes. */
private suspend fun measure(ctx: Context): Pair<Long, Long> = withContext(Dispatchers.IO) {
    val temporary = DeviceInfo.cacheBytes(ctx)
    (DeviceInfo.appDataBytes(ctx) - temporary).coerceAtLeast(0L) to temporary
}

/** Empties the cache folder only. Thumbnails go through Coil, which keeps its own list of cached files. */
@OptIn(ExperimentalCoilApi::class)
private suspend fun clearTemporaryFiles(ctx: Context) = withContext(Dispatchers.IO) {
    val thumbs = ctx.imageLoader.diskCache
    thumbs?.clear()
    ctx.cacheDir.listFiles()?.filter { it != thumbs?.directory?.toFile() }?.forEach { it.deleteRecursively() }
}
