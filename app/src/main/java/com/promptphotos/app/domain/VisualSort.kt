/*
  FILE OVERVIEW
  "Smart scan": an on-device picture model packed in the app (TinyCLIP ViT-40M/32, MIT licence)
  that matches each photo against short descriptions ("a photo of food", "a photo of a temple").
  This file is the pure-Kotlin part: the names of the model and prompt table that ship in the
  app's assets, turning one picture's embedding into category scores, and how those scores are kept
  next to the ML Kit labels in the database. The Android part (TFLite) is work/VisualSorter.kt.
*/

package com.promptphotos.app.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * The prompt table: every description's text embedding, which group it belongs to, and the
 * model's logit scale. Made once on a computer from the model's text half (see docs/VISUAL_SORT.md),
 * so the phone only runs the picture half.
 */
class PromptTable(
    /** Group names ("food", "nature", ... and "other"), in file order. */
    val groups: List<String>,
    /** Group index of each prompt. */
    val owner: IntArray,
    /** Prompt embeddings, [owner].size rows of [dim] floats, each row L2-normalised. */
    val vectors: FloatArray,
    /** Embedding size (512). */
    val dim: Int,
    /** CLIP logit scale (exp of the learned temperature). */
    val scale: Float,
) {
    /** Reading the file format written by the export script. */
    companion object {
        /**
         * Little-endian: "VSP1", int version, int dim, float scale, int groups, each group as
         * short length + UTF-8 name, int prompts, int owner per prompt, then the float vectors.
         * Null if the bytes aren't a prompt table.
         */
        fun parse(bytes: ByteArray): PromptTable? = try {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            if (String(magic, Charsets.US_ASCII) != "VSP1") null
            else {
                b.int // table version
                val dim = b.int
                val scale = b.float
                val groups = List(b.int) { ByteArray(b.short.toInt()).also { n -> b.get(n) }.toString(Charsets.UTF_8) }
                val n = b.int
                val owner = IntArray(n) { b.int }
                val vectors = FloatArray(n * dim) { b.float }
                if (owner.any { it !in groups.indices }) null else PromptTable(groups, owner, vectors, dim, scale)
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** Scores and their storage for "Smart scan", and the files it needs. */
object VisualSort {
    /** Bump when the model or prompts change: every photo then gets a new picture match. */
    const val VERSION = 4

    /**
     * The picture half of TinyCLIP ViT-40M/32 (LAION-400M), int8 weights, in the app's assets.
     * Stored uncompressed (noCompress in app/build.gradle.kts), so it is read straight from the installed app.
     */
    const val MODEL_ASSET = "visual/tinyclip_vit40m32_int8.tflite"

    /** Prompt table in the app's assets, made from the same model. */
    const val PROMPTS_ASSET = "visual/prompts-v2.bin"

    /** Subjects that can become new categories (NewCategories), with [PROMPTS_ASSET]'s descriptions as background ("other"). */
    const val SUBJECTS_ASSET = "visual/subjects-v1.bin"

    /** The broad homes of photos that fit no category (Homes), with everything else as background ("other"). */
    const val HOMES_ASSET = "visual/homes-v1.bin"

    /** Side of the square picture the model reads. */
    const val INPUT = 224

    /** Groups whose total share is below this are not kept (keeps the stored text short). */
    const val KEEP = 0.2f

    /** Stored scores start with this, so they never mix with ML Kit labels. */
    const val PREFIX = "@"

    /** A photo's subject is stored with this, so it never mixes with the groups above. */
    private const val SUBJECT = "$PREFIX+"

    /** Share a subject needs to be kept; also when the photo goes into that subject's category (98% right on the test photos). */
    const val SUBJECT_KEEP = 0.6f

    /** A photo's broad home is stored with this. */
    private const val HOME = "$PREFIX~"

    /** Share a broad home needs to be kept (96% right on test photos that fit no other category). */
    const val HOME_KEEP = 0.4f

    /** Start of the done mark of any version. */
    private const val MARK = "${PREFIX}visual_v"

    /** Stored on every photo the model has looked at, even when nothing matched. */
    const val DONE = "$MARK$VERSION"

    /**
     * Category shares for one picture: softmax over every prompt, summed per group, keeping the
     * groups at or above [KEEP] (the "other" group included, so a photo of a street stays "other").
     * [embedding] must be L2-normalised, as the model returns it.
     */
    fun scores(embedding: FloatArray, t: PromptTable): List<Pair<String, Float>> {
        val n = t.owner.size
        val logits = FloatArray(n)
        var max = Float.NEGATIVE_INFINITY
        for (i in 0 until n) {
            var dot = 0f
            val off = i * t.dim
            for (d in 0 until t.dim) dot += embedding[d] * t.vectors[off + d]
            logits[i] = dot * t.scale
            if (logits[i] > max) max = logits[i]
        }
        val share = FloatArray(t.groups.size)
        var sum = 0f
        for (i in 0 until n) { val e = exp(logits[i] - max); share[t.owner[i]] += e; sum += e }
        return t.groups.indices.map { t.groups[it] to share[it] / sum }.filter { it.second >= KEEP }.sortedByDescending { it.second }
    }

    /** Scales a vector to length 1 (the model already does; this is for tests and safety). */
    fun normalise(v: FloatArray): FloatArray {
        val len = sqrt(v.fold(0f) { a, x -> a + x * x })
        return if (len == 0f) v else FloatArray(v.size) { v[it] / len }
    }

    /** What is stored for one picture: the done mark plus its scores, all with [PREFIX]. */
    fun toStored(scores: List<Pair<String, Float>>, subject: Pair<String, Float>? = null, home: Pair<String, Float>? = null): List<Pair<String, Float>> =
        listOf(DONE to 1f) + scores.map { (g, s) -> "$PREFIX$g" to s } +
            listOfNotNull(subject?.let { (k, s) -> "$SUBJECT$k" to s }, home?.let { (k, s) -> "$HOME$k" to s })

    /** Everything stored for one picture, from its [embedding] and the three tables. */
    fun stored(embedding: FloatArray, prompts: PromptTable, subjects: PromptTable, homes: PromptTable) =
        toStored(scores(embedding, prompts), subjectOf(embedding, subjects), homeOf(embedding, homes))

    /** What one picture mainly shows, out of the subjects table; null if nothing reaches [SUBJECT_KEEP]. */
    fun subjectOf(embedding: FloatArray, subjects: PromptTable): Pair<String, Float>? =
        scores(embedding, subjects).firstOrNull()?.takeIf { it.first != "other" && it.second >= SUBJECT_KEEP }

    /** The broad home that fits a picture best ("people"); null if none reaches [HOME_KEEP]. */
    fun homeOf(embedding: FloatArray, homes: PromptTable): Pair<String, Float>? =
        scores(embedding, homes).firstOrNull()?.takeIf { it.first != "other" && it.second >= HOME_KEEP }

    /** The stored broad home of a photo, or null. */
    fun home(visual: List<Pair<String, Float>>): String? =
        visual.firstOrNull { it.first.startsWith(HOME) }?.first?.removePrefix(HOME)

    /** The stored subject of a photo with its share ("dogs" to 0.9), or null. */
    fun subject(visual: List<Pair<String, Float>>): Pair<String, Float>? =
        visual.firstOrNull { it.first.startsWith(SUBJECT) }?.let { it.first.removePrefix(SUBJECT) to it.second }

    /** Splits the stored labels column into ML Kit labels and picture-model scores (prefix kept). */
    fun split(all: List<Pair<String, Float>>): Pair<List<Pair<String, Float>>, List<Pair<String, Float>>> =
        all.partition { !it.first.startsWith(PREFIX) }

    /** True if the picture model has looked at this photo with the current version. */
    fun done(visual: List<Pair<String, Float>>): Boolean = visual.any { it.first == DONE }

    /** True if the picture model has looked at this photo with any version (older scores count until the new match). */
    fun looked(visual: List<Pair<String, Float>>): Boolean = visual.any { it.first.startsWith(MARK) }

    /** Share of one group ("food"), 0 if not kept. */
    fun share(visual: List<Pair<String, Float>>, group: String): Float =
        visual.firstOrNull { it.first == "$PREFIX$group" }?.second ?: 0f

    /** True for a stored group score (not the done mark, a subject or a home). */
    private fun isGroup(key: String) = key.startsWith(PREFIX) && !key.startsWith(MARK) && !key.startsWith(SUBJECT) && !key.startsWith(HOME)

    /** Every group kept for a photo ("food", "other"). */
    fun groups(visual: List<Pair<String, Float>>): List<String> = visual.map { it.first }.filter(::isGroup).map { it.removePrefix(PREFIX) }

    /** The best group other than "other", with its share, or null. */
    fun best(visual: List<Pair<String, Float>>): Pair<String, Float>? =
        visual.filter { isGroup(it.first) }.maxByOrNull { it.second }
            ?.let { it.first.removePrefix(PREFIX) to it.second }?.takeIf { it.first != "other" }
}
