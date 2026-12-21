/*
  FILE OVERVIEW
  Settings > Locked categories. The user picks how locked categories open (fingerprint, or a
  pattern or password set here) and which Smart Categories are locked (any top-level category,
  their own ones included). The page itself is behind the lock while anything is locked, so only
  the owner can loosen it.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.security.LockMethod
import com.promptphotos.app.security.LockSecret
import com.promptphotos.app.ui.components.ProFeature
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.PatternPad
import kotlinx.coroutines.launch

/** How locked categories open, and which ones are locked. */
@Composable
fun LockSettingsScreen(vm: AppViewModel) {
    val m = smartModel(vm)
    var settingUp by remember { mutableStateOf<LockMethod?>(null) }
    val tops = m.categories.filter { it.isTop && it.enabled && !it.isUnclassified }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar("Locked categories", { vm.pop() }, pro = ProFeature.LOCKED_CATEGORIES.isPro) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LockCard("Unlock with") {
                LockMethod.entries.forEach { method ->
                    val selected = vm.lockMethod == method
                    val pick = {
                        if (method == LockMethod.FINGERPRINT) vm.useFingerprintLock() else settingUp = method
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = pick).testTag("lockMethod_${method.name.lowercase()}"),
                    ) {
                        RadioButton(selected = selected, onClick = pick)
                        Column(Modifier.weight(1f)) {
                            Text(method.title, fontSize = 16.sp)
                            Text(
                                when (method) {
                                    LockMethod.FINGERPRINT -> "Or face, or the phone's screen lock"
                                    LockMethod.PATTERN -> "Set in this app"
                                    LockMethod.PASSWORD -> "Set in this app"
                                },
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected && method != LockMethod.FINGERPRINT) TextButton(onClick = { settingUp = method }) { Text("Change") }
                    }
                }
            }
            LockCard("Locked") {
                if (tops.isEmpty()) Text("No categories yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                tops.forEachIndexed { i, c ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val locked = c.key in vm.lockedCategories
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { vm.setCategoryLocked(c.key, !locked) },
                    ) {
                        Icon(smartIcon(c.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(c.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Switch(checked = locked, onCheckedChange = { vm.setCategoryLocked(c.key, it) }, modifier = Modifier.testTag("lockCat_${c.key}"))
                    }
                }
            }
        }
    }

    settingUp?.let { method -> SecretSetupDialog(vm, method) { settingUp = null } }
}

/** A rounded card with a heading. */
@Composable
private fun LockCard(title: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            content()
        }
    }
}

/** Set a new pattern (draw it twice) or password (type it twice). Saved only once both match. */
@Composable
private fun SecretSetupDialog(vm: AppViewModel, method: LockMethod, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    fun save(secret: String) {
        saving = true
        scope.launch { vm.setLockSecret(method, secret); onClose() }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (method == LockMethod.PATTERN) "Set pattern" else "Set password") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (method == LockMethod.PATTERN) {
                    Text(if (first == null) "Draw a pattern" else "Draw it again")
                    Text(problem ?: " ", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.testTag("setupMessage"))
                    PatternPad(enabled = !saving, modifier = Modifier.fillMaxWidth(), onDone = { dots ->
                        val text = LockSecret.patternText(dots)
                        val f = first
                        when {
                            f == null -> {
                                problem = LockSecret.patternProblem(dots)
                                if (problem == null) first = text
                            }
                            f == text -> save(text)
                            else -> { problem = "Patterns don't match"; first = null }
                        }
                    })
                } else {
                    OutlinedTextField(
                        value = pw, onValueChange = { pw = it; problem = null }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("setupPassword"),
                    )
                    OutlinedTextField(
                        value = pw2, onValueChange = { pw2 = it; problem = null }, label = { Text("Confirm") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("setupPassword2"),
                    )
                    if (problem != null) Text(problem!!, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.testTag("setupMessage"))
                }
            }
        },
        confirmButton = {
            if (method == LockMethod.PASSWORD) TextButton(
                enabled = !saving && pw.isNotEmpty(),
                onClick = {
                    problem = LockSecret.passwordProblem(pw) ?: if (pw != pw2) "Passwords don't match" else null
                    if (problem == null) save(pw)
                },
                modifier = Modifier.testTag("setupSave"),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
