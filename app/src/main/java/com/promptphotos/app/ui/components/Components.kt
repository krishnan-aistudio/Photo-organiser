/*
  FILE OVERVIEW
  Reusable UI building blocks used by many screens: logo, cards, section titles, icon badges,
  category tiles/rows, storage ring and donut chart, thumbnails (plain and selectable), top bar,
  empty state, banners, the delete bar and small stat pills.
*/

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.promptphotos.app.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Route
import com.promptphotos.app.domain.Photo
import com.promptphotos.app.domain.formatBytes
import com.promptphotos.app.domain.formatDuration
import com.promptphotos.app.ui.theme.Brand
import com.promptphotos.app.ui.theme.Glass
import com.promptphotos.app.ui.theme.LocalGlass

/** The Gallery Organiser mark: two stacked photo frames with a sun and hills. */
@Composable
fun AppLogo(size: Dp = 96.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(Brand.heroGradient),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            rotate(-10f) {
                drawRoundRect(Color(0xFFBFE3FF), Offset(w * 0.02f, h * 0.10f), Size(w * 0.80f, h * 0.66f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f))
            }
            drawRoundRect(Color.White, Offset(w * 0.16f, h * 0.24f), Size(w * 0.82f, h * 0.68f), androidx.compose.ui.geometry.CornerRadius(w * 0.08f))
            drawRoundRect(Brand.Blue, Offset(w * 0.21f, h * 0.30f), Size(w * 0.72f, h * 0.56f), androidx.compose.ui.geometry.CornerRadius(w * 0.04f))
            drawCircle(Color(0xFFFFD54A), w * 0.07f, Offset(w * 0.78f, h * 0.43f))
            val hill = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.21f, h * 0.86f)
                lineTo(w * 0.45f, h * 0.56f)
                lineTo(w * 0.62f, h * 0.74f)
                lineTo(w * 0.72f, h * 0.64f)
                lineTo(w * 0.93f, h * 0.86f)
                close()
            }
            drawPath(hill, Color(0xFF7CE0B0))
        }
    }
}

/** A rounded card (white, or frosted glass in the glass theme), clickable when [onClick] is given. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlass.current
    /** Card background colour. */
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    /** Subtle shadow; none on glass, where a light edge outlines the panel instead. */
    val elevation = CardDefaults.cardElevation(defaultElevation = if (glass) 0.dp else 1.dp)
    val border = if (glass) BorderStroke(1.dp, Glass.edge) else null
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(padding), content = content)
        }
    } else {
        Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(padding), content = content)
        }
    }
}

/** Bold section heading with an optional action on the right (e.g. "See all"). */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, pro: Boolean = false, action: (@Composable RowScope.() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (pro) ProBadge(Modifier.padding(start = 8.dp))
        }
        action?.invoke(this)
    }
}

/** A plain monochrome icon used on cards and rows. [tint] is ignored: icons follow the theme's text colour. */
@Composable
fun IconBadge(icon: ImageVector, @Suppress("UNUSED_PARAMETER") tint: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size * 0.6f))
    }
}

/** Square tile with an icon, title and two lines of detail. */
@Composable
fun CategoryTile(
    icon: ImageVector, tint: Color, title: String, line1: String, line2: String?,
    modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    AppCard(modifier, onClick = onClick, padding = 14.dp) {
        IconBadge(icon, tint)
        Spacer(Modifier.height(10.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(line1, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (line2 != null) Text(line2, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A row-style category with chevron area, used on the Clean Up tab. */
@Composable
fun CategoryRow(icon: ImageVector, tint: Color, title: String, sub: String, trailing: String, pro: Boolean = false, onClick: () -> Unit) {
    AppCard(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, 44.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (pro) ProBadge(Modifier.padding(start = 8.dp))
                }
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            Text(trailing, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
        }
    }
}

/** Circular "used storage" gauge with a blue→cyan arc. */
@Composable
fun StorageRing(fraction: Float, big: String, small: String, size: Dp = 120.dp, stroke: Dp = 14.dp) {
    /** Background ring colour. */
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(size).semantics { contentDescription = "$big $small" }, contentAlignment = Alignment.Center) {
        // Draws the background ring, then the used part as a blue -> cyan arc.
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val tl = Offset(s / 2, s / 2)
            drawArc(track, -90f, 360f, false, tl, arcSize, style = Stroke(s))
            drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Brand.Cyan, Brand.Blue, Brand.Green, Brand.Cyan)),
                -90f, 360f * fraction.coerceIn(0f, 1f), false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(big, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            Text(small, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One slice of the donut chart. */
data class Segment(val label: String, val bytes: Long, val color: Color)

/** Donut chart of storage segments, with the total in the middle. */
@Composable
fun DonutChart(segments: List<Segment>, center: String, centerSub: String, size: Dp = 150.dp, stroke: Dp = 22.dp) {
    /** Avoid dividing by zero. */
    val total = segments.sumOf { it.bytes }.coerceAtLeast(1L)
    Box(
        Modifier.size(size).semantics { contentDescription = segments.joinToString { "${it.label} ${formatBytes(it.bytes)}" } },
        contentAlignment = Alignment.Center,
    ) {
        // Draws each slice as an arc proportional to its bytes.
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val tl = Offset(s / 2, s / 2)
            var start = -90f
            val gap = if (segments.count { it.bytes > 0 } > 1) 1.5f else 0f
            segments.forEach { seg ->
                val sweep = 360f * seg.bytes / total
                if (sweep > 0f) {
                    drawArc(seg.color, start + gap / 2, (sweep - gap).coerceAtLeast(0.5f), false, tl, arcSize, style = Stroke(s))
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(centerSub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** Colour dot, label and value in one row (chart legend). */
@Composable
fun LegendRow(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** A thumbnail sized for its tile (never the full-resolution file). */
@Composable
fun Thumb(p: Photo, modifier: Modifier = Modifier, px: Int = 320, onClick: (() -> Unit)? = null) {
    /** Used to build the image request. */
    val ctx = LocalContext.current
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(px).build(),
            contentDescription = p.media.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (p.media.isVideo) VideoBadge(p.media.durationMs)
    }
}

/** Small play icon with the video length, in the bottom-left corner of a thumbnail. */
@Composable
fun BoxScope.VideoBadge(durationMs: Long) {
    Row(
        Modifier.align(Alignment.BottomStart).padding(5.dp)
            .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(12.dp))
        if (durationMs > 0) Text(formatDuration(durationMs), color = Color.White, fontSize = 10.sp)
    }
}

/**
 * A photo you can select. Tap toggles selection, long-press opens its details, and the round
 * [onView] button views a photo full screen or plays a video.
 * Selected photos show an accent-coloured tick, the suggested keeper a green "Keep" badge.
 */
@Composable
fun SelectableThumb(
    p: Photo,
    selected: Boolean,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onView: (() -> Unit)? = null,
) {
    /** Used to build the image request. */
    val ctx = LocalContext.current
    /** Selection colour. */
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .border(if (selected) 3.dp else 0.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onToggle, onLongClick = onOpen)
            .semantics { contentDescription = "${p.media.name}${if (selected) ", selected" else ""}" },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(Uri.parse(p.media.uri)).size(320).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (badge != null) {
            Text(
                badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(5.dp)
                    .background(Brand.Green, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (selected) accent else Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).size(22.dp)
                .background(if (selected) MaterialTheme.colorScheme.onPrimary else Color(0x33000000), CircleShape),
        )
        if (p.media.isVideo) VideoBadge(p.media.durationMs)
        // View (photo) or play (video) without changing the selection.
        if (onView != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp)
                    .background(Color(0x8C000000), CircleShape).clickable(onClick = onView)
                    .testTag("view_${p.media.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (p.media.isVideo) Icons.Filled.PlayArrow else Icons.Outlined.Visibility,
                    contentDescription = if (p.media.isVideo) "Play ${p.media.name}" else "View ${p.media.name}",
                    tint = Color.White, modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Top bar with a back arrow, a title, an optional subtitle and actions. */
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, subtitle: String? = null, pro: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f, fill = false))
                    if (pro) ProBadge(Modifier.padding(start = 8.dp))
                }
                if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/** The round Settings button shown at the top right of every main tab. */
@Composable
fun SettingsAction(vm: AppViewModel) {
    RoundButton(Icons.Filled.Settings, "Settings", "settingsButton") { vm.push(Route.Settings) }
}

/** Centered icon, title and explanation for empty lists. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, 64.dp)
        Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
        Text(body, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

/** A tinted note: info (blue), warning (amber) or success (green). */
@Composable
fun Banner(text: String, tone: Color = Brand.Blue, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tone.copy(alpha = 0.10f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        action?.invoke()
    }
}

/**
 * Fixed bottom bar for the clean-up screens' selection: count, size, Cancel and the delete action.
 * Opens the review screen, never deletes directly.
 */
@Composable
fun DeleteBar(count: Int, bytes: Long, label: String = "Review & delete", onCancel: (() -> Unit)? = null, onClick: () -> Unit) {
    if (count == 0) return
    Surface(shadowElevation = 8.dp, color = if (LocalGlass.current) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                "Selected: ${formatBytes(bytes)} ($count ${if (count == 1) "item" else "items"})",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCancel != null) androidx.compose.material3.OutlinedButton(
                    onClick = onCancel, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(26.dp),
                ) { Text("Cancel") }
                Button(
                    onClick = onClick,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Text(label, fontSize = 16.sp) }
            }
        }
    }
}

/** A big number with a small label underneath. */
@Composable
fun StatPill(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
        Text(
            label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            softWrap = false, overflow = TextOverflow.Clip,
        )
    }
}

/** An 8 dp gap. */
@Composable
fun Spacer8() = Spacer(Modifier.height(8.dp).width(8.dp))
