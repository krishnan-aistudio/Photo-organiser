/*
  FILE OVERVIEW
  The lock on ID & Personal Documents and Medical. Opening either category, one of its subcategories, or one of
  its photos (from any screen: Photos, search, albums, the full-screen viewer) asks for the
  fingerprint, face or the phone's pattern / PIN first. Until then the screen shows only a lock;
  no photo and no extracted text. Once unlocked, everything stays open until the app goes to the
  background (MainActivity locks it again), and those screens can't be screenshotted.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.widget.Toast
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.IdUnlock
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoriesModel
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.EmptyState

/** Which categories, screens and photos are locked. */
object IdLock {
    /** Categories behind the lock. */
    private val LOCKED = listOf(SmartCatalog.PERSONAL, SmartCatalog.MEDICAL)

    /** ID & Personal Documents, Medical, or one of their subcategories. */
    fun isPrivateKey(key: String): Boolean = LOCKED.any { key == it || key.startsWith("$it.") }

    /** Title of the lock screen for [r]. */
    fun titleFor(r: Route?): String = when {
        r is Route.SmartCategoryDetail && (r.key == SmartCatalog.MEDICAL || r.key.startsWith(SmartCatalog.MEDICAL + ".")) -> "Medical"
        r is Route.SmartCategoryDetail -> "ID & Personal Documents"
        else -> "Private photo"
    }

    /** Uris of every photo in ID & Personal Documents or Medical (any subcategory). */
    fun privateUris(m: SmartCategoriesModel): Set<String> =
        m.groups.filterKeys(::isPrivateKey).values.flatMapTo(HashSet()) { g -> g.items.map { it.media.uri } }

    /** True if [uri] is in the category, or its text holds an ID number (not categorised yet). */
    // The text check covers photos read before Smart Categories sorted them.
    fun isPrivatePhoto(vm: AppViewModel, uri: String): Boolean =
        uri in vm.privateUris || IdText.isSensitive(vm.photoByUri(uri)?.info?.text.orEmpty())

    /** True if [r] shows ID & Personal Documents content. */
    fun isPrivateRoute(vm: AppViewModel, r: Route): Boolean = when (r) {
        is Route.SmartCategoryDetail -> isPrivateKey(r.key)
        is Route.PhotoDetail -> isPrivatePhoto(vm, r.uri)
        else -> false
    }

    /** Asks for fingerprint, face or pattern; unlocks the category for this visit to the app. */
    fun unlock(vm: AppViewModel, ctx: android.content.Context) {
        IdUnlock.unlock(ctx, "Unlock private documents") { ok, msg ->
            if (ok) vm.idUnlocked = true
            else if (msg != null) Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Shown in place of a locked screen. Asks once on arrival; the button asks again. */
@Composable
fun IdLockedScreen(vm: AppViewModel, title: String = "Private photo", onBack: () -> Unit) {
    val ctx = LocalContext.current
    // Ask straight away when the screen opens (once per visit to this screen).
    LaunchedEffect(Unit) { IdLock.unlock(vm, ctx) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(title, onBack) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).testTag("idLocked"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(Icons.Filled.Lock, "Locked", "Use your fingerprint or pattern to open.") {
                Button(onClick = { IdLock.unlock(vm, ctx) }, modifier = Modifier.testTag("idUnlock")) { Text("Unlock") }
            }
        }
    }
}
