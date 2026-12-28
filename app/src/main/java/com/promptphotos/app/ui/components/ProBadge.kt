/*
  FILE OVERVIEW
  The Pro look: the small "PRO" badge next to Pro feature titles, the overlay that covers a Pro
  screen once the free trial is over, and the Upgrade dialog.
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.pro.ProPlan
import com.promptphotos.app.pro.billing
import com.promptphotos.app.ui.findActivity

/** Small rounded "PRO" pill in the accent colour, shown next to a feature's title. */
@Composable
fun ProBadge(modifier: Modifier = Modifier) {
    Text(
        "PRO",
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = "Pro feature" }
            .testTag("proBadge"),
    )
}

/**
 * Shows [content]; when [feature] is a Pro feature and Pro is locked (trial over, not bought),
 * covers it with a see-through overlay that takes every touch and offers Upgrade or Back.
 */
@Composable
fun ProGate(vm: AppViewModel, feature: ProFeature?, content: @Composable () -> Unit) {
    // The trial may have ended since the last check.
    LaunchedEffect(feature) { if (feature != null) vm.refreshPro() }
    Box(Modifier.fillMaxSize()) {
        content()
        if (feature != null && feature.isPro && !vm.proUnlocked) ProOverlay(vm, feature)
    }
}

/** The overlay itself: a dimmed cover with a card in the middle. */
@Composable
private fun ProOverlay(vm: AppViewModel, feature: ProFeature) {
    Box(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f))
            // Takes every touch so the screen under it can be seen but not used.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .testTag("proOverlay"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(24.dp).widthIn(max = 360.dp)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ProBadge()
                Text(feature.title, fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center)
                Text("Free trial ended", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { vm.askUpgrade(feature) }, modifier = Modifier.fillMaxWidth().testTag("proUpgrade")) { Text("Upgrade") }
                if (vm.stack.size > 1) TextButton(onClick = { vm.pop() }, modifier = Modifier.testTag("proBack")) { Text("Back") }
            }
        }
    }
}

/** The Upgrade dialog, shown for [ProFeature] in vm.upgradeFor (from the overlay or a Pro switch). */
@Composable
fun UpgradeDialog(vm: AppViewModel) {
    val feature = vm.upgradeFor ?: return
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { vm.upgradeFor = null },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Gallery Organiser")
                ProBadge(Modifier.padding(start = 8.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (vm.proUnlocked) "${feature.title} is included in Pro." else "Your ${ProPlan.TRIAL_DAYS}-day free trial has ended. Upgrade to keep using ${feature.title}.")
                if (!billing.available) Text("Payments aren't available yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            if (billing.available) TextButton(onClick = {
                ctx.findActivity()?.let { act -> billing.buyPro(act) { ok -> if (ok) vm.proBought() } }
                vm.upgradeFor = null
            }, modifier = Modifier.testTag("proBuy")) { Text("Upgrade") }
            else TextButton(onClick = { vm.upgradeFor = null }) { Text("OK") }
        },
        dismissButton = { if (billing.available) TextButton(onClick = { vm.upgradeFor = null }) { Text("Not now") } },
    )
}
