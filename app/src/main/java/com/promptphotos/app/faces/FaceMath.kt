/*
  FILE OVERVIEW
  Faces: the pure maths behind grouping faces into people (no Android classes, so it is unit-tested):
  vector normalisation and similarity, which detected faces are good enough to use, and the
  clustering that puts each new face with the closest person or starts a new one.
*/

package com.promptphotos.app.faces

import kotlin.math.abs
import kotlin.math.sqrt

/** Vector helpers for face embeddings. */
object FaceVectors {
    /** Unit-length copy of [v] (all zeros stay zeros). */
    fun normalise(v: FloatArray): FloatArray {
        var s = 0.0
        for (x in v) s += x * x
        val n = sqrt(s).toFloat()
        return if (n < 1e-10f) v.copyOf() else FloatArray(v.size) { v[it] / n }
    }

    /** Cosine similarity of two unit vectors (their dot product), -1..1. */
    fun similarity(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    /** Packs a vector into little-endian bytes (for storage). */
    fun toBytes(v: FloatArray): ByteArray {
        val out = ByteArray(v.size * 4)
        for (i in v.indices) {
            val b = java.lang.Float.floatToRawIntBits(v[i])
            out[i * 4] = b.toByte(); out[i * 4 + 1] = (b shr 8).toByte()
            out[i * 4 + 2] = (b shr 16).toByte(); out[i * 4 + 3] = (b shr 24).toByte()
        }
        return out
    }

    /** Reverse of [toBytes]. */
    fun fromBytes(b: ByteArray): FloatArray = FloatArray(b.size / 4) { i ->
        val x = (b[i * 4].toInt() and 0xff) or ((b[i * 4 + 1].toInt() and 0xff) shl 8) or
            ((b[i * 4 + 2].toInt() and 0xff) shl 16) or ((b[i * 4 + 3].toInt() and 0xff) shl 24)
        java.lang.Float.intBitsToFloat(x)
    }
}

/** Which detected faces are clear enough to recognise. */
object FaceQuality {
    /** Smallest face side, as a share of the thumbnail's shorter side. */
    const val MIN_SIZE = 0.08f
    /** Smallest face side in pixels of the analysed thumbnail. */
    const val MIN_PX = 40
    /** Largest head turn left/right (degrees). */
    const val MAX_YAW = 35f
    /** Largest head tilt sideways (degrees); the face is straightened before use. */
    const val MAX_ROLL = 45f

    /**
     * True if a face is big and frontal enough. [sidePx] is the face box side in pixels,
     * [imageShortPx] the shorter side of the analysed image, angles in degrees.
     */
    fun usable(sidePx: Int, imageShortPx: Int, yaw: Float, roll: Float): Boolean =
        sidePx >= MIN_PX && sidePx >= imageShortPx * MIN_SIZE && abs(yaw) <= MAX_YAW && abs(roll) <= MAX_ROLL
}

/** A face to group: its id and unit-length embedding. */
class FaceVec(val id: Long, val v: FloatArray)

/** A person while grouping: the running sum of its faces' embeddings (the centroid's direction). */
class Cluster(val id: Long, dim: Int) {
    /** Sum of member embeddings. */
    val sum = FloatArray(dim)
    /** Number of members. */
    var size = 0
        private set

    /** Adds one face. */
    fun add(v: FloatArray) { for (i in v.indices) sum[i] += v[i]; size++ }

    /** Adds every face of another cluster. */
    fun absorb(o: Cluster) { for (i in sum.indices) sum[i] += o.sum[i]; size += o.size }

    /** Unit-length centroid. */
    fun centroid(): FloatArray = FaceVectors.normalise(sum)
}

/**
 * Groups faces into people. New faces join the person whose average face is most similar if it
 * is at least [JOIN]; otherwise they start a new person. Earlier choices (and the user's names,
 * merges and removals) are kept: only faces without a person are placed.
 */
object FaceClusterer {
    /**
     * Similarity a face needs to its closest person's average face to join it. Chosen on the
     * strict side: two people wrongly mixed is worse than one person split in two (the user can merge).
     */
    const val JOIN = 0.55f
    /** A person is shown once their face is in at least this many photos. */
    const val MIN_PHOTOS = 2

    /**
     * Places each face of [newFaces] in [clusters] (changed in place). [blocked] lists, per face id,
     * the people the user said it is not. [newId] makes ids for new people.
     * Returns face id → person id for every placed face.
     */
    fun assign(
        clusters: MutableList<Cluster>,
        newFaces: List<FaceVec>,
        blocked: Map<Long, Set<Long>> = emptyMap(),
        newId: () -> Long,
    ): Map<Long, Long> {
        val out = HashMap<Long, Long>(newFaces.size)
        val centroids = HashMap<Long, FloatArray>()
        for (c in clusters) centroids[c.id] = c.centroid()
        for (f in newFaces) {
            val no = blocked[f.id].orEmpty()
            var best: Cluster? = null
            var bestSim = JOIN
            for (c in clusters) {
                if (c.id in no) continue
                val s = FaceVectors.similarity(f.v, centroids.getValue(c.id))
                if (s >= bestSim) { bestSim = s; best = c }
            }
            val target = best ?: Cluster(newId(), f.v.size).also { clusters += it }
            target.add(f.v)
            centroids[target.id] = target.centroid()
            out[f.id] = target.id
        }
        return out
    }
}
