/*
  FILE OVERVIEW
  Faces: finds faces in a photo and turns each into an embedding (a list of 192 numbers that is
  similar for the same person), all on the phone. ML Kit's offline face detector finds the faces
  in a 720 px thumbnail; each clear, frontal face is straightened using the eyes, cut to 112x112
  and passed through MobileFaceNet (assets/faces/mobilefacenet.tflite) with LiteRT.
*/

package com.promptphotos.app.faces

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.tasks.await
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/** One usable face: its box (0..1 of the photo) and unit-length embedding. */
class FoundFace(val left: Float, val top: Float, val right: Float, val bottom: Float, val embedding: FloatArray)

/** Face detection and embedding. Create one per worker run and [close] it afterwards. */
class FaceEngine(ctx: Context) : Closeable {
    /** Application context. */
    private val app = ctx.applicationContext

    /** ML Kit face detector: accurate mode with eye positions, faces at least 8% of the image. */
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setMinFaceSize(FaceQuality.MIN_SIZE)
            .build(),
    )

    /** The embedding model, read from assets into memory. */
    private val interpreter: Interpreter = Interpreter(loadModel(), Interpreter.Options().setNumThreads(2))

    /** Reused model input: [BATCH, 112, 112, 3] floats. */
    private val input: ByteBuffer = ByteBuffer.allocateDirect(BATCH * SIZE * SIZE * 3 * 4).order(ByteOrder.nativeOrder())
    /** Reused model output. */
    private val output = Array(BATCH) { FloatArray(DIM) }
    /** Reused pixel buffer. */
    private val pixels = IntArray(SIZE * SIZE)

    /** Faces in one photo. Returns null if the photo could not be read. */
    suspend fun faces(uri: String): List<FoundFace>? {
        val bmp = thumbnail(uri) ?: return null
        try {
            val found = try {
                detector.process(InputImage.fromBitmap(bmp, 0)).await()
            } catch (_: Exception) {
                return null
            }
            val shortSide = min(bmp.width, bmp.height)
            val usable = found.filter {
                FaceQuality.usable(max(it.boundingBox.width(), it.boundingBox.height()), shortSide, it.headEulerAngleY, it.headEulerAngleZ)
            }.sortedByDescending { it.boundingBox.width() }.take(MAX_FACES)
            if (usable.isEmpty()) return emptyList()
            val crops = usable.map { crop(bmp, it) }
            val vectors = embed(crops)
            crops.forEach { it.recycle() }
            return usable.mapIndexed { i, f ->
                val r = f.boundingBox
                FoundFace(
                    (r.left / bmp.width.toFloat()).coerceIn(0f, 1f), (r.top / bmp.height.toFloat()).coerceIn(0f, 1f),
                    (r.right / bmp.width.toFloat()).coerceIn(0f, 1f), (r.bottom / bmp.height.toFloat()).coerceIn(0f, 1f),
                    vectors[i],
                )
            }
        } finally {
            bmp.recycle()
        }
    }

    /** A 112x112 face, centred on the face box and turned so the eyes are level. */
    private fun crop(src: Bitmap, f: Face): Bitmap {
        val r = f.boundingBox
        val eyes = listOfNotNull(f.getLandmark(FaceLandmark.LEFT_EYE)?.position, f.getLandmark(FaceLandmark.RIGHT_EYE)?.position).sortedBy { it.x }
        /** Tilt of the line between the eyes, in degrees (0 if the eyes weren't found). */
        val angle = if (eyes.size == 2) Math.toDegrees(atan2((eyes[1].y - eyes[0].y).toDouble(), (eyes[1].x - eyes[0].x).toDouble())).toFloat() else 0f
        val side = max(r.width(), r.height()).toFloat()
        val m = Matrix().apply {
            postTranslate(-r.exactCenterX(), -r.exactCenterY())
            postRotate(-angle)
            postScale(SIZE / side, SIZE / side)
            postTranslate(SIZE / 2f, SIZE / 2f)
        }
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Embeddings of 112x112 faces, run [BATCH] at a time (the model's fixed batch size). */
    internal fun embed(faces: List<Bitmap>): List<FloatArray> {
        val out = ArrayList<FloatArray>(faces.size)
        for (start in faces.indices step BATCH) {
            input.rewind()
            for (slot in 0 until BATCH) {
                // A short last batch repeats its first face; the extra result is ignored.
                faces[if (start + slot < faces.size) start + slot else start].getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
                for (p in pixels) {
                    input.putFloat(((p shr 16 and 0xff) - MEAN) * SCALE)
                    input.putFloat(((p shr 8 and 0xff) - MEAN) * SCALE)
                    input.putFloat(((p and 0xff) - MEAN) * SCALE)
                }
            }
            input.rewind()
            interpreter.run(input, output)
            for (slot in 0 until BATCH) if (start + slot < faces.size) out += FaceVectors.normalise(output[slot].copyOf())
        }
        return out
    }

    /** A 720 px thumbnail from Android (never the full photo), in software memory so pixels can be read. */
    private fun thumbnail(uri: String): Bitmap? = try {
        val raw = app.contentResolver.loadThumbnail(Uri.parse(uri), Size(EDGE, EDGE), null)
        if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() } else raw
    } catch (_: Throwable) {
        null
    }

    /** The model file as a direct buffer (works whether or not the APK compresses it). */
    private fun loadModel(): ByteBuffer {
        val bytes = app.assets.open(MODEL).use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
    }

    /** Frees the detector and the model. */
    override fun close() {
        try { detector.close() } catch (_: Exception) {}
        try { interpreter.close() } catch (_: Exception) {}
    }

    /** Model facts. */
    companion object {
        /** Changes when detection or the model changes, so photos are checked again. */
        const val VERSION = 1
        /** The model in assets. */
        const val MODEL = "faces/mobilefacenet.tflite"
        /** Model input side. */
        const val SIZE = 112
        /** Embedding length. */
        const val DIM = 192
        /** The model's fixed batch size. */
        const val BATCH = 2
        /** Pixel normalisation used in training: (x - 127.5) / 128. */
        private const val MEAN = 127.5f
        private const val SCALE = 1f / 128f
        /** Thumbnail edge read for detection. */
        const val EDGE = 720
        /** Most faces used per photo (caps the work on crowd photos). */
        const val MAX_FACES = 12
    }
}
