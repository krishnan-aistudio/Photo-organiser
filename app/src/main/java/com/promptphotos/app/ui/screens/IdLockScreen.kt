/*
  FILE OVERVIEW
  The lock on private categories. Which top-level Smart Categories are locked is the user's choice
  (Settings > Locked categories; ID & Personal Documents and Medical until they change it), and so
  is how they open: fingerprint (with the phone's screen lock as fallback), or a pattern or password
  set in this app. Opening a locked category, one of its subcategories, or one of its photos (from
  any screen: Photos, search, albums, the full-screen viewer) asks first. Until then the screen
  shows only a lock; no photo and no extracted text. Once unlocked, everything stays open until the
  app goes to the background (MainActivity locks it again), and those screens can't be screenshotted.
*/

package com.promptphotos.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.security.IdText
import com.promptphotos.app.security.IdUnlock
import com.promptphotos.app.security.LockMethod
import com.promptphotos.app.security.LockSecret
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartCategoriesModel
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.EmptyState
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.PatternPad
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which categories, screens and photos are locked. */
object IdLock {
    /** True if [key] is one of the [locked] top-level categories or one of their subcategories. */
    fun isPrivateKey(key: String, locked: Set<String>): Boolean = locked.any { key == it || key.startsWith("$it.") }

    /** Title of the lock screen for [r]: the locked category's name, or "Private photo". */
    fun titleFor(vm: AppViewModel, m: SmartCategoriesModel, r: Route?): String = when (r) {
        is Route.SmartCategoryDetail ->
            vm.lockedCategories.firstOrNull { r.key == it || r.key.startsWith("$it.") }?.let { m.group(it)?.category?.name } ?: "Locked"
        is Route.SettingsPage -> "Locked categories"
        else -> "Private photo"
    }

    /** Uris of every photo in a [locked] category (any subcategory). */
    fun privateUris(m: SmartCategoriesModel, locked: Set<String>): Set<String> =
        m.groups.filterKeys { isPrivateKey(it, locked) }.values.flatMapTo(HashSet()) { g -> g.items.map { it.media.uri } }

    /**
     * True if [uri] is in a locked category, or (while ID & Personal Documents is locked) its text
     * holds an ID number and it isn't categorised yet.
     */
    fun isPrivatePhoto(vm: AppViewModel, uri: String): Boolean =
        uri in vm.privateUris ||
            (SmartCatalog.PERSONAL in vm.lockedCategories && IdText.isSensitive(vm.photoByUri(uri)?.info?.text.orEmpty()))

    /** [list] without the private photos while they are locked, so a swipe never lands on one ([current] stays). */
    fun swipeable(vm: AppViewModel, list: List<String>, current: String): List<String> =
        if (vm.idUnlocked) list else list.filter { it == current || !isPrivatePhoto(vm, it) }

    /** True if [r] shows locked content, or is the page that changes the lock. */
    fun isPrivateRoute(vm: AppViewModel, r: Route): Boolean = when (r) {
        is Route.SmartCategoryDetail -> isPrivateKey(r.key, vm.lockedCategories)
        is Route.PhotoDetail -> isPrivatePhoto(vm, r.uri)
        is Route.MoreLikeThis -> isPrivatePhoto(vm, r.uri)
        is Route.SettingsPage -> r.page == SettingsPages.LOCK && vm.lockedCategories.isNotEmpty()
        else -> false
    }

    /** Fingerprint, face or the phone's screen lock; unlocks for this visit to the app. */
    fun unlockWithPhone(vm: AppViewModel, ctx: android.content.Context) {
        IdUnlock.unlock(ctx, "Unlock private categories") { ok, msg ->
            if (ok) vm.unlockedByPhone()
            else if (msg != null) Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Shown in place of a locked screen. With fingerprint it asks once on arrival and the button asks
 * again; with the app's pattern or password it shows the pad or field right here.
 */
@Composable
fun IdLockedScreen(vm: AppViewModel, title: String = "Private photo", onBack: () -> Unit) {
    val ctx = LocalContext.current
    val method = vm.lockMethod
    if (method == LockMethod.FINGERPRINT) LaunchedEffect(Unit) { IdLock.unlockWithPhone(vm, ctx) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(title, onBack) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).testTag("idLocked"),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (method == LockMethod.FINGERPRINT) {
                EmptyState(Icons.Filled.Lock, "Locked", "Use your fingerprint or pattern to open.") {
                    Button(onClick = { IdLock.unlockWithPhone(vm, ctx) }, modifier = Modifier.testTag("idUnlock")) { Text("Unlock") }
                }
            } else {
                SecretEntry(vm, method)
            }
        }
    }
}

/** Enter the app's own pattern or password. Waits after too many wrong tries; "Use phone lock" always works. */
@Composable
private fun SecretEntry(vm: AppViewModel, method: LockMethod) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var waitMs by remember { mutableLongStateOf(vm.lockWaitMs()) }
    var checking by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }

    // Count down the wait after too many wrong tries.
    LaunchedEffect(waitMs > 0) {
        while (waitMs > 0) { delay(1000); waitMs = vm.lockWaitMs() }
    }
    fun attempt(secret: String) {
        if (checking || waitMs > 0) return
        checking = true
        scope.launch {
            val ok = vm.tryUnlock(secret)
            checking = false
            if (!ok) {
                waitMs = vm.lockWaitMs()
                message = if (method == LockMethod.PATTERN) "Wrong pattern" else "Wrong password"
                password = ""
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(Icons.Filled.Lock, MaterialTheme.colorScheme.primary, 56.dp)
        Text(if (method == LockMethod.PATTERN) "Draw your pattern" else "Enter your password", style = MaterialTheme.typography.titleMedium)
        val note = if (waitMs > 0) "Try again in ${(waitMs + 999) / 1000} s" else message
        Text(
            note ?: " ",
            color = if (note != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("lockMessage"),
        )
        if (method == LockMethod.PATTERN) {
            PatternPad(onDone = { attempt(LockSecret.patternText(it)) }, enabled = waitMs == 0L && !checking, modifier = Modifier.fillMaxWidth(0.85f))
        } else {
            OutlinedTextField(
                value = password, onValueChange = { password = it; message = null },
                label = { Text("Password") }, singleLine = true, enabled = waitMs == 0L,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (password.isNotEmpty()) attempt(password) }),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().testTag("lockPassword"),
            )
            Button(
                onClick = { attempt(password) }, enabled = password.isNotEmpty() && waitMs == 0L && !checking,
                modifier = Modifier.testTag("lockPasswordOk"),
            ) { Text("Unlock") }
        }
        TextButton(onClick = { IdLock.unlockWithPhone(vm, ctx) }, modifier = Modifier.testTag("lockUsePhone")) { Text("Forgot? Use phone lock") }
    }
}
