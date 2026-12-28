/*
  FILE OVERVIEW
  Status cards shown at the top of the Clean up tab: the storage overview (photos, videos, media
  size, phone storage; tap for storage insights), the access banner and the scan card.
*/

package com.promptphotos.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.data.db.ScanHistoryEntity
import com.promptphotos.app.domain.ScanEta
import com.promptphotos.app.domain.IndicText
import com.promptphotos.app.domain.ScanSetup
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.plural
import com.promptphotos.app.permissions.Access
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.ui.components.AppCard
import com.promptphotos.app.ui.components.Banner
import com.promptphotos.app.ui.components.StatPill
import com.promptphotos.app.ui.theme.Brand
import com.promptphotos.app.work.ScanWorker
import java.text.DateFormat
import java.util.Date

/** Photos, videos, media size, and phone storage used/free, in one compact card. */
@Composable
fun StorageOverview(vm: AppViewModel) {
    val b = vm.analysis.breakdown
    val d = vm.device
    AppCard(onClick = { vm.push(Route.Insights) }, padding = 14.dp, modifier = Modifier.testTag("storageOverview")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill("%,d".format(b.photoCount + b.screenshotCount), "Photos", Modifier.weight(1f))
            StatPill("%,d".format(b.videoCount), "Videos", Modifier.weight(1f))
            StatPill(formatBytes(b.totalBytes), "Media", Modifier.weight(1f))
        }
        if (d != null) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { d.usedFraction },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            Spacer(Modifier.height(6.dp))
            Row {
                Text("Phone ${(d.usedFraction * 100).toInt()}% used · ${formatBytes(d.usedBytes)} of ${formatBytes(d.totalBytes)}", fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("${formatBytes(d.freeBytes)} free", fontSize = 13.sp, color = Brand.Green, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!vm.allFolders && vm.selectedFolders.isNotEmpty()) {
            Text(
                "Counting ${plural(vm.selectedFolders.size, "chosen folder")}.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Shown when access is missing or limited to selected photos. */
/** Banner shown when access is off or limited, with buttons to fix it. */
@Composable
fun AccessBanner(vm: AppViewModel, access: AccessActions) {
    when (vm.access) {
        Access.NONE -> Banner("Photo access is off.", Brand.Red) {
            Button(onClick = if (access.permanentlyDenied) access.openSettings else access.request) {
                Text(if (access.permanentlyDenied) "Open Settings" else "Allow access")
            }
        }
        Access.LIMITED -> Banner(
            "Only ${vm.media.size} selected items allowed.",
            Brand.Amber,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = access.request) { Text("Select more") }
                Button(onClick = access.openSettings) { Text("Allow all") }
            }
        }
        Access.FULL -> {}
    }
}

/** Scan progress, or when the last scan ran, with Scan / Stop. */
@Composable
fun ScanCard(vm: AppViewModel) {
    /** Clean-up results. */
    val a = vm.analysis
    /** The most recent scan in history. */
    val last: ScanHistoryEntity? = vm.scanHistory.firstOrNull()
    AppCard {
        if (vm.scanning) {
            val stage = when (vm.scanStage) {
                ScanWorker.STAGE_DOWNLOAD -> "Downloading"
                1 -> "Checking for identical copies"
                2 -> "Analysing photos"
                3 -> "Organising: categories, screenshots and documents"
                else -> "Getting ready"
            }
            Text(stage, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (vm.scanTotal == 0) 0f else vm.scanDone / vm.scanTotal.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            if (vm.scanTotal > 0) {
                Spacer(Modifier.height(6.dp))
                /** Time left in this step, measured on this phone. */
                val left = vm.scanLeftMs
                Text(
                    if (left == null) "Working out time left…"
                    else ScanEta.leftLabel(left) + " · done around " +
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + left)),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("scanEta"),
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (vm.scanTotal > 0) "${vm.scanCount} · keeps going if you leave the app" else "Starting…",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.stopScan() }) { Text("Stop") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            last == null -> "Not scanned yet"
                            else -> "Last scan " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last.startTime))
                        },
                        fontWeight = FontWeight.Bold,
                    )
                    val note = when {
                        a.pendingHash > 0 || a.pendingScan > 0 ->
                            "${a.pendingScan + a.pendingHash} items still to check. Scan to finish."
                        last?.status == "INTERRUPTED" || last?.status == "CANCELLED" -> "Last scan stopped. Scan again."
                        last == null -> "Scan to organise and clean up."
                        else -> "Up to date."
                    }
                    Text(note, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { vm.startScan() }, enabled = vm.media.isNotEmpty()) {
                    Text(if (last == null) "Scan" else "Scan now")
                }
            }
        }
        // Chosen in the first-scan setup but not downloaded (offline or failed): offered again here.
        val missing = vm.pendingDownloads
        if (missing.isNotEmpty() && vm.proUnlocked && !(vm.scanning && vm.scanStage in listOf(0, ScanWorker.STAGE_DOWNLOAD))) {
            Spacer(Modifier.height(8.dp))
            Text("Not downloaded: ${ScanSetup.names(missing)}", fontSize = 13.sp, modifier = Modifier.testTag("downloadsMissing"))
            // While the scan runs there is nothing to tap: it must finish before another can start.
            if (!vm.scanning) Row {
                TextButton(onClick = { vm.startScan() }, enabled = vm.media.isNotEmpty(), modifier = Modifier.testTag("downloadsRetry")) {
                    Text("Download · ${IndicText.sizeLabel(ScanSetup.bytes(missing))}")
                }
                TextButton(onClick = { vm.dismissDownloads() }) { Text("Not now") }
            }
        }
    }
}
