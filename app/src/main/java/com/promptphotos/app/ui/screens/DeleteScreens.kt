/*
  FILE OVERVIEW
  The safe-deletion screens: review before deleting (with an extra warning when every copy of a
  group is selected) and the receipt that reports what Android really removed.
*/

package com.promptphotos.app.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.domain.DeleteGuard
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.BackTopBar
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.components.Thumb
import com.promptphotos.app.ui.theme.Brand

/**
 * The last step before anything is removed: shows exactly what is selected, the count and
 * size, explains Android's own confirmation, and asks for a deliberate confirmation.
 * No ads are ever shown here.
 */
@Composable
fun ReviewDeleteScreen(vm: AppViewModel) {
    val items = remember(vm.selection, vm.media) { vm.selectedItems() }
    // Nothing left to review (e.g. files deleted elsewhere): close the screen.
    LaunchedEffect(items.isEmpty()) { if (items.isEmpty() && !vm.deleting) vm.pop() }
    val bytes = items.sumOf { it.size }
    val whole = remember(vm.selection, vm.analysis) {
        DeleteGuard.fullyDeletedGroups(vm.selection, vm.analysis.exact + vm.analysis.similar)
    }
    var ackWhole by remember { mutableStateOf(false) }
    val bin = Build.VERSION.SDK_INT >= 30 && vm.useRecycleBin
    val canConfirm = !vm.deleting && items.isNotEmpty() && (whole.isEmpty() || ackWhole)

    ReviewDeleteContent(
        items = items.map { Photo(it, null) },
        bytes = bytes,
        wholeGroups = whole.size,
        ackWhole = ackWhole,
        onAck = { ackWhole = it },
        toBin = bin,
        deleting = vm.deleting,
        message = vm.message,
        canConfirm = canConfirm,
        onBack = { vm.pop() },
        onConfirm = { vm.confirmDelete() },
    )
}

/** Stateless so it can be tested on its own. */
@Composable
fun ReviewDeleteContent(
    items: List<Photo>, bytes: Long, wholeGroups: Int, ackWhole: Boolean, onAck: (Boolean) -> Unit,
    toBin: Boolean, deleting: Boolean, message: String?, canConfirm: Boolean,
    onBack: () -> Unit, onConfirm: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { BackTopBar("Review before deleting", onBack) },
        // Confirm button that starts Android's own consent dialog.
        bottomBar = {
            Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConfirm,
                        enabled = canConfirm,
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("confirmDelete"),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand.Red, contentColor = Color.White),
                    ) {
                        if (deleting) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.height(22.dp))
                        else Text(
                            (if (toBin) "Move ${plural(items.size, "item")} to bin" else "Delete ${plural(items.size, "item")}") +
                                " · ${formatBytes(bytes)}",
                            fontSize = 16.sp,
                        )
                    }
                    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) { Text("Cancel") }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(88.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    AppCard {
                        Text(plural(items.size, "item") + " selected", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("reviewCount"))
                        Text("${formatBytes(bytes)} will be freed", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        IconBadge(Icons.Filled.Info, Brand.Blue, 36.dp)
                        Text(
                            if (toBin) "Android will ask you to confirm. Items go to the recycle bin and can be restored for about 30 days from Home → More → Recycle bin."
                            else "Android will ask you to confirm. Deleted items are removed from the phone and cannot be restored by this app.",
                            fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                    if (wholeGroups > 0) {
                        Banner(
                            "In ${plural(wholeGroups, "group")} every copy is selected, so nothing from ${if (wholeGroups == 1) "it" else "them"} will be kept.",
                            Brand.Red,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().clickable { onAck(!ackWhole) }.testTag("ackWhole"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = ackWhole, onCheckedChange = onAck)
                                Text("I understand, delete every copy", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (message != null) Banner(message, Brand.Amber)
                }
            }
            items(items, key = { it.media.uri }) { p -> Thumb(p, Modifier.aspectRatio(1f), px = 240) }
        }
    }
}

/** What actually happened, checked against the media library after Android's dialog. */
@Composable
fun ReceiptScreen(vm: AppViewModel) {
    val r = vm.receipt
    if (r == null) {
        // No receipt to show: go back.
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Title bar.
        topBar = { BackTopBar("Clean-up result", { vm.pop() }) },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.CheckCircle, if (r.removed.isNotEmpty()) Brand.Green else Brand.Muted, 48.dp)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(
                            if (r.removed.isEmpty()) "Nothing was deleted"
                            else "${formatBytes(r.bytesFreed)} freed",
                            fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (r.toRecycleBin) "${plural(r.removed.size, "item")} moved to the recycle bin"
                            else "${plural(r.removed.size, "item")} deleted",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            AppCard {
                ReceiptLine("Selected", r.requested.toString())
                ReceiptLine(if (r.toRecycleBin) "Moved to bin" else "Deleted", r.removed.size.toString(), Brand.Green)
                if (r.alreadyGone > 0) ReceiptLine("Already gone (skipped)", r.alreadyGone.toString())
                if (r.stillThere.isNotEmpty()) ReceiptLine("Not deleted", r.stillThere.size.toString(), Brand.Red)
            }
            if (r.stillThere.isNotEmpty()) {
                Banner(
                    if (r.cancelled) "You stopped part-way, so ${plural(r.stillThere.size, "item")} stayed on the phone."
                    else "${plural(r.stillThere.size, "item")} couldn't be deleted. Android may not allow it, or the file is in use. They are still on your phone.",
                    Brand.Amber,
                )
            }
            if (r.toRecycleBin && r.removed.isNotEmpty()) {
                Banner("Changed your mind? Restore them from Home → More → Recycle bin for about 30 days.", Brand.Blue)
            }
            Button(onClick = { vm.pop() }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(26.dp)) { Text("Done") }
            OutlinedButton(onClick = { vm.startScan(); vm.home(com.promptphotos.app.Tabs.HOME) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                Text("Rescan library")
            }
        }
    }
}

/** One "label: value" line of the receipt. */
@Composable
private fun ReceiptLine(label: String, value: String, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, color = color)
    }
}
