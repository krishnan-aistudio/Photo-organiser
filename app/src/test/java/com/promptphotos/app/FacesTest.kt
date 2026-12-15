/*
  FILE OVERVIEW
  JVM tests for Faces: vector maths, which faces are usable, grouping faces into people, and which
  photos the face job checks again.
*/

package com.promptphotos.app

import com.promptphotos.app.faces.Cluster
import com.promptphotos.app.faces.FaceClusterer
import com.promptphotos.app.faces.FaceEngine
import com.promptphotos.app.faces.FaceQuality
import com.promptphotos.app.faces.FaceStore
import com.promptphotos.app.faces.FaceVec
import com.promptphotos.app.faces.FaceVectors
import com.promptphotos.app.faces.FaceWorker
import com.promptphotos.app.faces.data.FaceScanEntity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Faces: pure parts. */
class FacesTest {
    private val dim = FaceEngine.DIM

    /** A random unit vector. */
    private fun randomUnit(r: Random) = FaceVectors.normalise(FloatArray(dim) { (r.nextFloat() - 0.5f) })

    /** [base] plus a little noise, unit length: "the same person in another photo". */
    private fun near(base: FloatArray, r: Random, noise: Float = 0.25f) =
        FaceVectors.normalise(FloatArray(dim) { base[it] + (r.nextFloat() - 0.5f) * noise / kotlin.math.sqrt(dim.toFloat()) * 2f })

    @Test fun normaliseGivesUnitLength() {
        val v = FaceVectors.normalise(floatArrayOf(3f, 4f))
        assertEquals(0.6f, v[0], 1e-6f)
        assertEquals(0.8f, v[1], 1e-6f)
        assertEquals(1f, FaceVectors.similarity(v, v), 1e-6f)
        // All zeros stay zeros instead of dividing by zero.
        assertArrayEquals(floatArrayOf(0f, 0f), FaceVectors.normalise(floatArrayOf(0f, 0f)), 0f)
    }

    @Test fun bytesRoundTrip() {
        val v = floatArrayOf(0f, -1.5f, 3.25f, Float.MIN_VALUE, 1e20f)
        assertArrayEquals(v, FaceVectors.fromBytes(FaceVectors.toBytes(v)), 0f)
    }

    @Test fun onlyClearFrontalFacesAreUsed() {
        assertTrue(FaceQuality.usable(sidePx = 120, imageShortPx = 540, yaw = 10f, roll = 5f))
        assertFalse("too small in pixels", FaceQuality.usable(30, 300, 0f, 0f))
        assertFalse("too small for the photo", FaceQuality.usable(41, 720, 0f, 0f))
        assertFalse("turned away", FaceQuality.usable(120, 540, 50f, 0f))
        assertFalse("tilted too far", FaceQuality.usable(120, 540, 0f, 60f))
    }

    @Test fun sameFacesGroupTogetherAndDifferentOnesApart() {
        val r = Random(7)
        val alice = randomUnit(r)
        val bob = randomUnit(r)
        var next = 100L
        val clusters = mutableListOf<Cluster>()
        val faces = (1L..5L).map { FaceVec(it, near(alice, r)) } + (6L..9L).map { FaceVec(it, near(bob, r)) }
        val placed = FaceClusterer.assign(clusters, faces.shuffled(r)) { next++ }
        assertEquals(2, clusters.size)
        assertEquals(1, (1L..5L).map { placed[it] }.toSet().size)
        assertEquals(1, (6L..9L).map { placed[it] }.toSet().size)
        assertNotEquals(placed[1L], placed[6L])
    }

    @Test fun newFacesJoinExistingPeople() {
        val r = Random(11)
        val alice = randomUnit(r)
        val known = Cluster(1L, dim).apply { repeat(3) { add(near(alice, r)) } }
        val clusters = mutableListOf(known)
        val placed = FaceClusterer.assign(clusters, listOf(FaceVec(50L, near(alice, r)))) { error("no new person expected") }
        assertEquals(1L, placed[50L])
        assertEquals(4, known.size)
    }

    @Test fun notThisPersonIsRespected() {
        val r = Random(3)
        val alice = randomUnit(r)
        val clusters = mutableListOf(Cluster(1L, dim).apply { add(near(alice, r)) })
        val placed = FaceClusterer.assign(clusters, listOf(FaceVec(9L, near(alice, r))), blocked = mapOf(9L to setOf(1L))) { 2L }
        assertEquals(2L, placed[9L])
        assertEquals(2, clusters.size)
    }

    @Test fun unrelatedFacesStaySeparate() {
        val r = Random(5)
        var next = 1L
        val clusters = mutableListOf<Cluster>()
        FaceClusterer.assign(clusters, (1L..20L).map { FaceVec(it, randomUnit(r)) }) { next++ }
        // Random directions in 192 dimensions are nearly unrelated: each is its own person.
        assertEquals(20, clusters.size)
    }

    @Test fun clusterCentroidIsUnitLength() {
        val r = Random(1)
        val c = Cluster(1L, dim).apply { repeat(4) { add(randomUnit(r)) } }
        val n = FaceVectors.similarity(c.centroid(), c.centroid())
        assertTrue(abs(n - 1f) < 1e-4f)
    }

    @Test fun parseIds() {
        assertEquals(setOf(3L, 7L), FaceStore.parseIds("3, 7,,x"))
        assertTrue(FaceStore.parseIds("").isEmpty())
    }

    @Test fun whichPhotosAreCheckedAgain() {
        val m = Fx.media(1)
        fun scan(stamp: String = m.contentStamp, version: Int = FaceEngine.VERSION, ok: Boolean = true, attempts: Int = 0) =
            FaceScanEntity(m.uri, stamp, version, 0, ok, attempts, 0L)
        assertTrue("never checked", FaceWorker.needs(m, null))
        assertFalse("up to date", FaceWorker.needs(m, scan()))
        assertTrue("file changed", FaceWorker.needs(m, scan(stamp = "other")))
        assertTrue("older version", FaceWorker.needs(m, scan(version = FaceEngine.VERSION - 1)))
        assertTrue("failed once", FaceWorker.needs(m, scan(ok = false, attempts = 1)))
        assertFalse("failed too often", FaceWorker.needs(m, scan(ok = false, attempts = FaceWorker.MAX_ATTEMPTS)))
        assertFalse("videos are skipped", FaceWorker.needs(Fx.media(2, mime = "video/mp4", duration = 1000), null))
    }
}
