/*
  FILE OVERVIEW
  The Pro look: the small "PRO" badge next to Pro feature titles, the overlay that covers a Pro
  screen without Pro, and the Upgrade dialog with the plans from Google Play.
*/

package com.promptphotos.app.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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
import com.promptphotos.app.domain.plural
import com.promptphotos.app.pro.PlayBilling
import com.promptphotos.app.pro.ProOffer
import com.promptphotos.app.pro.ProOffers
import com.promptphotos.app.pro.ShopState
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
 * Shows [content]; when [feature] is a Pro feature and Pro is off,
 * covers it with a see-through overlay that takes every touch and offers Upgrade or Back.
 */
@Composable
fun ProGate(vm: AppViewModel, feature: ProFeature?, content: @Composable () -> Unit) {
    // The subscription may have ended since the last check.
    LaunchedEffect(feature) { if (feature != null) vm.refreshPro() }
    Box(Modifier.fillMaxSize()) {
        content()
        if (feature != null && feature.isPro && !vm.proUnlocked) ProOverlay(vm, feature)
    }
}

/** Days of the free trial Google Play offers this account, or null once it had one (or while unknown). */
private fun freeDays(): Int? = PlayBilling.plans.maxOfOrNull { it.freeDays }?.takeIf { it > 0 }

/** The overlay itself: a dimmed cover with a card in the middle. */
@Composable
private fun ProOverlay(vm: AppViewModel, feature: ProFeature) {
    val ctx = LocalContext.current
    // So the button can say whether this Google account can still have the free trial.
    LaunchedEffect(Unit) { if (PlayBilling.plans.isEmpty()) PlayBilling.loadPlans(ctx) }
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
                Text("Part of FrameSort Pro", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { vm.askUpgrade(feature) }, modifier = Modifier.fillMaxWidth().testTag("proUpgrade")) { Text(freeDays()?.let { "Try free for ${plural(it, "day")}" } ?: "Upgrade") }
                if (vm.stack.size > 1) TextButton(onClick = { vm.pop() }, modifier = Modifier.testTag("proBack")) { Text("Back") }
            }
        }
    }
}

/** Pro as a dialog, shown while vm.upgradeFor is set: the plans to choose from, or the running subscription once paid. */
@Composable
fun UpgradeDialog(vm: AppViewModel) {
    val feature = vm.upgradeFor ?: return
    val ctx = LocalContext.current
    val paid = vm.proUnlocked
    // Prices are asked for each time: Google Play refuses a purchase with old ones.
    LaunchedEffect(paid) { if (!paid) PlayBilling.loadPlans(ctx) }
    val plans = PlayBilling.plans
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val plan = plans.firstOrNull { it.basePlanId == picked } ?: plans.firstOrNull()
    AlertDialog(
        onDismissRequest = { vm.upgradeFor = null },
        modifier = Modifier.testTag("upgradeDialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FrameSort")
                ProBadge(Modifier.padding(start = 8.dp))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (paid) "Pro is on. Thank you!" else "${feature.title} and every other Pro feature, without ads.")
                if (!paid) {
                    if (PlayBilling.pending) Text("Payment pending. Pro turns on once Google confirms it.", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    when {
                        plans.isNotEmpty() -> {
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                plans.forEach { p -> PlanRow(p, ProOffers.savingPercent(p, plans), selected = p == plan) { picked = p.basePlanId } }
                            }
                            Text(
                                (plan?.takeIf { it.freeDays > 0 }?.let { "${plural(it.freeDays, "day")} free, then ${it.price} ${it.per} until you cancel. Cancel in Google Play before the trial ends and you pay nothing." }
                                    ?: "Renews automatically. Cancel any time in Google Play."),
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        PlayBilling.state == ShopState.UNAVAILABLE -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Can't load the plans from Google Play.", fontSize = 14.sp, modifier = Modifier.weight(1f).testTag("plansUnavailable"))
                            TextButton(onClick = { PlayBilling.loadPlans(ctx) }) { Text("Retry") }
                        }
                        else -> CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally), strokeWidth = 2.dp)
                    }
                    TextButton(onClick = { PlayBilling.restore(ctx) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("proRestore")) { Text("Restore purchase") }
                }
            }
        },
        confirmButton = {
            if (paid) TextButton(onClick = {
                vm.upgradeFor = null
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, PlayBilling.manageUri(ctx))) } catch (_: ActivityNotFoundException) { vm.showFeedback("Google Play isn't on this phone") }
            }, modifier = Modifier.testTag("proManage")) { Text("Manage subscription") }
            else Button(
                onClick = { val act = ctx.findActivity(); if (act != null && plan != null) PlayBilling.buy(act, plan) },
                enabled = plan != null && !PlayBilling.pending && PlayBilling.state != ShopState.LOADING, modifier = Modifier.testTag("proBuy"),
            ) { Text(if ((plan?.freeDays ?: 0) > 0) "Start ${plan?.freeDays}-day free trial" else "Upgrade") }
        },
        dismissButton = { TextButton(onClick = { vm.upgradeFor = null }) { Text(if (paid) "Close" else "Not now") } },
    )
}

/** One plan to pick: its name, how much it saves, and its price. */
@Composable
private fun PlanRow(plan: ProOffer, saving: Int?, selected: Boolean, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onPick)
            .padding(horizontal = 14.dp, vertical = 12.dp).testTag("plan_${plan.basePlanId}"),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(plan.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = scheme.onSurface)
            if (saving != null) Text("Save $saving%", fontSize = 13.sp, color = scheme.primary)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(plan.price, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = scheme.onSurface)
            Text(plan.per, fontSize = 13.sp)
        }
    }
}
