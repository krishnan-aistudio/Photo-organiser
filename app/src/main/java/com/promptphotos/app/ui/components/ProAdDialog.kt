/*
  FILE OVERVIEW
  Asked each time a Pro feature is opened: watch an ad to open it, or not now. AdMob only allows a
  rewarded ad after the user agrees to it, so it never starts by itself. AppViewModel.usePro decides
  when it is shown.
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.ads.RewardedAds
import com.promptphotos.app.ui.findActivity

@Composable
fun ProAdDialog(vm: AppViewModel) {
    val ask = vm.adAsk ?: return
    val ctx = LocalContext.current
    // Leaving while the ad still loads: it must not pop up later.
    DisposableEffect(Unit) { onDispose { RewardedAds.cancelLoading() } }
    AlertDialog(
        onDismissRequest = { vm.adAsk = null },
        modifier = Modifier.testTag("proAdDialog"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ask.feature.title, Modifier.weight(1f, fill = false))
                ProBadge(Modifier.padding(start = 8.dp))
            }
        },
        text = { Text("Watch an ad to use this feature.") },
        confirmButton = {
            Button(
                onClick = { ctx.findActivity()?.let { vm.watchAd(it) } },
                enabled = !RewardedAds.loading, modifier = Modifier.testTag("proWatchAd"),
            ) { Text(if (RewardedAds.loading) "Loading ad…" else "Watch ad") }
        },
        dismissButton = { TextButton(onClick = { vm.adAsk = null }, modifier = Modifier.testTag("proAdNotNow")) { Text("Not now") } },
    )
}
