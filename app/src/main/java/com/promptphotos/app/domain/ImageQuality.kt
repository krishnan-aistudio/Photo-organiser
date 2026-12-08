package com.promptphotos.app.domain

/** Result of the sharpness estimate. These are estimates, never certain judgements. */
enum class Sharpness(val label: String, val explain: String) {
    BLURRED("Potentially blurred", "Very little fine detail was found. It may be out of focus or shaken."),
    LOW("Low sharpness", "Less detail than a typical sharp photo. It may be slightly soft."),
    CLEAR("Clear", "Plenty of fine detail."),
}

/**
 * Sharpness estimate using the variance of the Laplacian: a sharp photo has strong
 * pixel-to-pixel changes (edges), a blurred one does not. Runs on a small grey copy
 * of the photo (about 360 px wide), never on the full-size image.
 *
 * Limits: plain scenes (sky, a white wall, night shots) also have few edges and can be
 * flagged even when in focus, so results are labelled as estimates.
 */
object ImageQuality {
    /** Width the photo is scaled to before measuring, so results are comparable. */
    const val SAMPLE_WIDTH = 360
    const val BLURRED_BELOW = 60.0
    const val LOW_BELOW = 160.0

    /** Variance of the 4-neighbour Laplacian over a grey image (values 0–255, row-major). */
    fun laplacianVariance(grey: IntArray, width: Int, height: Int): Double {
        require(grey.size == width * height)
        if (width < 3 || height < 3) return 0.0
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val i = row + x
                val lap = (grey[i - 1] + grey[i + 1] + grey[i - width] + grey[i + width] - 4 * grey[i]).toDouble()
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        val mean = sum / n
        return sumSq / n - mean * mean
    }

    fun classify(variance: Double?): Sharpness? = when {
        variance == null -> null
        variance < BLURRED_BELOW -> Sharpness.BLURRED
        variance < LOW_BELOW -> Sharpness.LOW
        else -> Sharpness.CLEAR
    }
}
