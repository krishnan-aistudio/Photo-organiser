/*
  FILE OVERVIEW
  The Clean up tab's own icon: a tilted broom with two sparkles, drawn as vector paths so it stays
  sharp and takes the tab's tint like the Material icons beside it. Filled for the open tab, outlined
  (hollow bristles) otherwise.
*/

package com.promptphotos.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Broom and sparkle icons for the Clean up tab. */
object CleanUpIcon {
    private const val HANDLE = "M11,2.5a1,1 0 0 1 2,0V10h-2z"
    private const val COLLAR = "M7.5,10.5h9a0.5,0.5 0 0 1 0.5,0.5v2a0.5,0.5 0 0 1 -0.5,0.5h-9a0.5,0.5 0 0 1 -0.5,-0.5v-2a0.5,0.5 0 0 1 0.5,-0.5z"
    /** Bristles with a jagged lower edge. */
    private const val BRISTLES = "M7.5,14.5h9l3,7.5h-3l-1.5,-3l0.5,3h-3l-0.5,-3l-0.5,3h-3l0.5,-3l-1.5,3h-3z"
    /** Bristles as an outline (the inner cut-out is removed by the even-odd fill). */
    private const val BRISTLES_OUTLINE = "M7.5,14.5h9l3,7.5h-15z M8.85,16.5l-1.4,3.5h9.1l-1.4,-3.5z"

    /** A four-point sparkle centred on [x], [y] with radius [r]. */
    private fun sparkle(x: Float, y: Float, r: Float): String {
        val k = r * 0.18f
        return "M$x,${y - r}Q${x + k},${y - k} ${x + r},${y}Q${x + k},${y + k} $x,${y + r}" +
            "Q${x - k},${y + k} ${x - r},${y}Q${x - k},${y - k} $x,${y - r}z"
    }

    private fun build(name: String, bristles: String): ImageVector {
        val fill = SolidColor(Color.Black)
        return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            // The broom is drawn upright, then tilted and shrunk to fit beside the sparkles.
            .addGroup(rotate = 32f, pivotX = 12f, pivotY = 12f, scaleX = 0.86f, scaleY = 0.86f, translationX = 1.2f, translationY = -0.4f)
            .addPath(addPathNodes(HANDLE), fill = fill)
            .addPath(addPathNodes(COLLAR), fill = fill)
            .addPath(addPathNodes(bristles), fill = fill, pathFillType = PathFillType.EvenOdd)
            .clearGroup()
            .addPath(addPathNodes(sparkle(5f, 5.5f, 3.3f) + sparkle(19.6f, 16.8f, 2.1f)), fill = fill)
            .build()
    }

    /** For the open tab. */
    val Filled: ImageVector by lazy { build("CleanUpFilled", BRISTLES) }

    /** For the tab when it is not open. */
    val Outlined: ImageVector by lazy { build("CleanUpOutlined", BRISTLES_OUTLINE) }
}
