/*
  FILE OVERVIEW
  Line icons for the bottom bar tabs that Material doesn't have: a folder with a heart (Albums) and
  a four-point sparkle with a small ring (Organise). Drawn as 2-unit strokes on a 24-unit grid so
  they match the outlined Material icons beside them and take the tab's tint.
*/

package com.promptphotos.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Bottom bar icons for Albums and Organise. */
object NavIcons {
    /** Folder outline with a tab on the top left; open at the lower right where the heart sits. */
    private const val FOLDER = "M11,19.5H5a2,2 0 0 1 -2,-2V6.5a2,2 0 0 1 2,-2h3.6l2,2.2H19a2,2 0 0 1 2,2V11"
    /** Heart at the lower right of the folder. */
    private const val HEART = "M17.5,21.2l-3.4,-3.3a2.05,2.05 0 0 1 3.4,-2.3a2.05,2.05 0 0 1 3.4,2.3z"
    /** Four-point sparkle with curved sides. */
    private const val SPARKLE = "M10,4.5Q11,11 17.5,13Q11,15 10,21.5Q9,15 2.5,13Q9,11 10,4.5z"
    /** Small ring at the top right of the sparkle. */
    private const val RING = "M18.5,3a2,2 0 1 1 0,4a2,2 0 1 1 0,-4z"

    private fun lines(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach {
            b.addPath(
                addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    /** Albums tab. */
    val Albums: ImageVector by lazy { lines("NavAlbums", FOLDER, HEART) }

    /** Organise tab. */
    val Organise: ImageVector by lazy { lines("NavOrganise", SPARKLE, RING) }
}
