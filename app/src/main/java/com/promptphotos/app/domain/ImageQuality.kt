/*
  FILE OVERVIEW
  Photo quality estimates: sharpness (Laplacian variance), exposure (brightness and clipped pixels),
  resolution, a combined 0-100 score, and the plain-language reason a photo is recommended.
*/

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
    /** Below this variance a photo is labelled "Potentially blurred". */
    const val BLURRED_BELOW = 60.0
    /** Below this variance a photo is labelled "Low sharpness". */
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
                /** The 4-neighbour Laplacian: big when a pixel differs from its neighbours (an edge). */
                val lap = (grey[i - 1] + grey[i + 1] + grey[i - width] + grey[i + width] - 4 * grey[i]).toDouble()
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        /** Variance = mean of squares minus square of mean. */
        val mean = sum / n
        return sumSq / n - mean * mean
    }

    /** Maps a variance value to Blurred / Low / Clear, or null when not measured. */
    fun classify(variance: Double?): Sharpness? = when {
        variance == null -> null
        variance < BLURRED_BELOW -> Sharpness.BLURRED
        variance < LOW_BELOW -> Sharpness.LOW
        else -> Sharpness.CLEAR
    }
}

/** Exposure verdict from average brightness and clipped pixels. */
enum class Exposure(val label: String) {
    DARK("Too dark"), BRIGHT("Too bright"), GOOD("Well exposed")
}

/**
 * A quality estimate for one photo, from a small grey copy: sharpness, brightness,
 * exposure and resolution, combined into a 0–100 [score]. Estimates, not judgements.
 */
data class QualityReport(
    val sharpness: Sharpness?,
    val exposure: Exposure?,
    /** 0–1 parts of the score, used to explain recommendations. */
    val sharpnessPart: Double,
    val exposurePart: Double,
    val resolutionPart: Double,
    val score: Int,
)

/** Turns raw measurements into 0-1 parts and the final 0-100 score. */
object QualityScore {
    /** Average grey below this = too dark. */
    const val DARK_BELOW = 50.0
    /** Average grey above this = too bright. */
    const val BRIGHT_ABOVE = 205.0
    /** More than this share of nearly black/white pixels means detail is lost. */
    const val CLIPPED_ABOVE = 0.25

    /** Exposure verdict; clipping decides the direction when the average looks fine. */
    fun exposure(brightness: Double?, clipped: Double?): Exposure? = when {
        brightness == null -> null
        brightness < DARK_BELOW -> Exposure.DARK
        brightness > BRIGHT_ABOVE -> Exposure.BRIGHT
        (clipped ?: 0.0) > CLIPPED_ABOVE -> if (brightness < 128) Exposure.DARK else Exposure.BRIGHT
        else -> Exposure.GOOD
    }

    /** 0 for a very blurred photo, 1 for a crisp one, on a log scale (sharpness varies a lot). */
    fun sharpnessPart(variance: Double?): Double {
        if (variance == null) return 0.5
        val lo = kotlin.math.ln(40.0)
        val hi = kotlin.math.ln(1200.0)
        return ((kotlin.math.ln(variance + 1) - lo) / (hi - lo)).coerceIn(0.0, 1.0)
    }

    /** 1 for mid-grey average brightness with few clipped pixels, lower towards black or white. */
    fun exposurePart(brightness: Double?, clipped: Double?): Double {
        if (brightness == null) return 0.5
        val offCentre = kotlin.math.abs(brightness - 128.0) / 128.0
        return (1.0 - offCentre * 1.1 - (clipped ?: 0.0) * 0.8).coerceIn(0.0, 1.0)
    }

    /** 1 at 12 megapixels or more. */
    /** Resolution part: 1.0 at 12 megapixels or more (never below 0.1 for known sizes). */
    fun resolutionPart(pixels: Long): Double = if (pixels <= 0) 0.5 else (pixels / 12_000_000.0).coerceIn(0.1, 1.0)

    /** Weighted score: sharpness counts most (55%), then exposure (30%) and resolution (15%). */
    fun score(sharp: Double, expo: Double, res: Double): Int = ((0.55 * sharp + 0.30 * expo + 0.15 * res) * 100).toInt().coerceIn(0, 100)
}

/** Builds a [QualityReport] for a photo, or null for videos and photos not analysed yet. */
fun ImageQuality.report(m: MediaItem, info: IndexInfo?): QualityReport? {
    if (m.isVideo || info?.sharpness == null) return null
    val s = QualityScore.sharpnessPart(info.sharpness)
    val e = QualityScore.exposurePart(info.brightness, info.clipped)
    val r = QualityScore.resolutionPart(m.pixels)
    return QualityReport(classify(info.sharpness), QualityScore.exposure(info.brightness, info.clipped), s, e, r, QualityScore.score(s, e, r))
}

/** Brightness (mean grey 0–255) and the share of nearly black or white pixels. */
fun ImageQuality.brightness(grey: IntArray): Pair<Double, Double> {
    if (grey.isEmpty()) return 0.0 to 0.0
    var sum = 0L
    var clipped = 0
    for (v in grey) {
        sum += v
        // Pixels this close to black (<12) or white (>243) have lost detail.
        if (v < 12 || v > 243) clipped++
    }
    return sum.toDouble() / grey.size to clipped.toDouble() / grey.size
}

/** Explains why one photo of a similar group is recommended. */
object BestPhoto {
    /** Compares the recommended photo with the others and lists what is better about it. */
    fun reason(best: Photo, others: List<Photo>): String {
        if (others.isEmpty()) return "The only photo in the group."
        val q = best.quality
        val why = ArrayList<String>()
        val otherSharp = others.maxOf { it.info?.sharpness ?: 0.0 }
        val sharp = best.info?.sharpness
        // At least 15% sharper counts as "sharper".
        if (sharp != null && sharp > otherSharp * 1.15) why += "sharper"
        if (q != null && best.info?.brightness != null) {
            val otherExpo = others.mapNotNull { o -> o.quality?.takeIf { o.info?.brightness != null }?.exposurePart }.maxOrNull()
            if (otherExpo != null && q.exposurePart - otherExpo >= 0.08) why += "better exposed"
        }
        if (best.media.pixels > others.maxOf { it.media.pixels } * 1.1) why += "higher resolution"
        return when (why.size) {
            0 -> if (q != null) "Recommended because it has the best overall quality score (${q.score}/100), though the photos are close."
            else "The photos look about the same; this one is the largest file."
            1 -> "Recommended because this photo is ${why[0]}."
            else -> "Recommended because this photo is " + why.dropLast(1).joinToString(", ") + " and " + why.last() + "."
        }
    }
}
