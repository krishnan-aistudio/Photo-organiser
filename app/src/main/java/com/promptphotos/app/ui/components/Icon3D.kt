/*
  FILE OVERVIEW
  Glossy, raised ("3D") icon tiles drawn in Compose, so they stay sharp on every screen density and
  need no image files: a rounded tile with a light-to-dark gradient in the icon's colour, a soft
  coloured shadow underneath, a glass highlight across the top, a thin light rim, and a white glyph
  with a small drop shadow. Used for every icon badge (Clean up rows, Albums links, category tiles).
*/

package com.promptphotos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A glossy raised tile with a white [icon] on a gradient of [color].
 * [dimmed] fades it for an unselected tab.
 */
@Composable
fun Icon3D(
    icon: ImageVector,
    color: Color,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    dimmed: Boolean = false,
) {
    val shape = RoundedCornerShape(size * 0.3f)
    val light = lerp(color, Color.White, 0.38f)
    val dark = lerp(color, Color.Black, 0.28f)
    Box(
        modifier
            .size(size)
            .alpha(if (dimmed) 0.55f else 1f)
            .shadow(if (dimmed) size * 0.06f else size * 0.16f, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(light, color, dark)))
            // Glass highlight over the top half, drawn under the glyph.
            .drawBehind {
                drawOval(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)),
                        startY = 0f, endY = this.size.height * 0.5f,
                    ),
                    topLeft = Offset(this.size.width * 0.08f, -this.size.height * 0.14f),
                    size = Size(this.size.width * 0.84f, this.size.height * 0.62f),
                )
            }
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.05f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        // Drop shadow under the glyph, then the glyph.
        Icon(icon, contentDescription = null, tint = Color.Black.copy(alpha = 0.28f), modifier = Modifier.size(size * 0.54f).offset(y = size * 0.035f))
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(size * 0.54f))
    }
}

/** A top-bar button showing a 3D icon (48 dp touch target). */
@Composable
fun Icon3DButton(icon: ImageVector, color: Color, contentDescription: String, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
        Icon3D(icon, color, size = 34.dp, contentDescription = contentDescription)
    }
}
