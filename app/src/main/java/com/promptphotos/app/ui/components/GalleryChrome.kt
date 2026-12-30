/*
  FILE OVERVIEW
  The gallery-style chrome of the main tabs: a large title header with round floating buttons
  (Search, Settings…), the round button itself, and the space the floating bottom bar takes so
  lists can scroll their last row clear of it.
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.ui.theme.Glass
import com.promptphotos.app.ui.theme.LocalGlass

/** Height of the floating bottom bar plus its margins; lists add this below their last row. */
val FloatingBarSpace: Dp = 92.dp

/** A round, raised button with a soft shadow, used in the header and beside the bottom bar. */
@Composable
fun RoundButton(
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    val glass = LocalGlass.current
    Box(
        modifier
            .size(size)
            .then(if (glass) Modifier else Modifier.shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)))
            .clip(CircleShape)
            .background(if (glass) Glass.FloatingFill else MaterialTheme.colorScheme.surface)
            .border(if (glass) 1.dp else 0.5.dp, if (glass) Glass.Edge else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.48f))
    }
}

/**
 * Large title header for a main tab: [title] in big type with an optional [subtitle] under it, and
 * round [actions] on the right. Sits below the status bar on every phone.
 */
@Composable
fun LargeTitleHeader(title: String, subtitle: String? = null, subtitleTag: String = "", pro: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
                if (pro) ProBadge(Modifier.padding(start = 10.dp))
            }
            if (subtitle != null) Text(
                subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (subtitleTag.isEmpty()) Modifier else Modifier.testTag(subtitleTag),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}
