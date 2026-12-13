/*
  FILE OVERVIEW
  JVM unit tests for the sharpness estimate (Laplacian variance) on synthetic sharp and blurred
  images, the exposure verdicts and the quality score.
*/

package com.promptphotos.app

import com.promptphotos.app.domain.ImageQuality
import com.promptphotos.app.domain.Sharpness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for ImageQuality and QualityScore. */
class ImageQualityTest {
    private fun checkerboard(w: Int, h: Int, cell: Int) = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        if ((x / cell + y / cell) % 2 == 0) 0 else 255
    }

    /** Box blur, to turn a sharp image into a soft one. */
    private fun blur(src: IntArray, w: Int, h: Int, r: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        var s = 0; var n = 0
        for (dy in -r..r) for (dx in -r..r) {
            val xx = (x + dx).coerceIn(0, w - 1); val yy = (y + dy).coerceIn(0, h - 1)
            s += src[yy * w + xx]; n++
        }
        s / n
    }

    // Test: Flat image has no detail.
    @Test fun flatImageHasNoDetail() {
        assertEquals(0.0, ImageQuality.laplacianVariance(IntArray(100) { 128 }, 10, 10), 1e-9)
    }

    // Test: Sharp image scores higher than blurred copy.
    @Test fun sharpImageScoresHigherThanBlurredCopy() {
        val w = 120; val h = 90
        val sharp = checkerboard(w, h, 4)
        val soft = blur(blur(sharp, w, h, 3), w, h, 3)
        val vs = ImageQuality.laplacianVariance(sharp, w, h)
        val vb = ImageQuality.laplacianVariance(soft, w, h)
        assertTrue("sharp=$vs blurred=$vb", vs > vb * 10)
        assertEquals(Sharpness.CLEAR, ImageQuality.classify(vs))
        assertEquals(Sharpness.BLURRED, ImageQuality.classify(vb))
    }

    // Test: Classification bands.
    @Test fun classificationBands() {
        assertNull(ImageQuality.classify(null))
        assertEquals(Sharpness.BLURRED, ImageQuality.classify(ImageQuality.BLURRED_BELOW - 1))
        assertEquals(Sharpness.LOW, ImageQuality.classify(ImageQuality.BLURRED_BELOW + 1))
        assertEquals(Sharpness.CLEAR, ImageQuality.classify(ImageQuality.LOW_BELOW + 1))
    }

    // Test: Tiny images are safe.
    @Test fun tinyImagesAreSafe() {
        assertEquals(0.0, ImageQuality.laplacianVariance(IntArray(4), 2, 2), 0.0)
    }
}
