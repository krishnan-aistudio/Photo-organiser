/*
  FILE OVERVIEW
  On-device tests for Faces: the face model loads and gives unit-length embeddings, and the store
  saves sealed embeddings, groups them into people, merges, removes, and deletes everything.
*/

package com.promptphotos.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.promptphotos.app.faces.FaceEngine
import com.promptphotos.app.faces.FaceResult
import com.promptphotos.app.faces.FaceStore
import com.promptphotos.app.faces.FaceVectors
import com.promptphotos.app.faces.FoundFace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.random.Random

/** Faces on a real device or emulator. */
@RunWith(AndroidJUnit4::class)
class FacesDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = FaceStore.get(ctx)

    @Before fun setUp() { store.deleteAll(); store.enabled = true }
    @After fun tearDown() { store.deleteAll(); store.enabled = false }

    /** A 112x112 test picture. */
    private fun picture(seed: Int): Bitmap {
        val r = Random(seed)
        val b = Bitmap.createBitmap(FaceEngine.SIZE, FaceEngine.SIZE, Bitmap.Config.ARGB_8888)
        for (y in 0 until FaceEngine.SIZE) for (x in 0 until FaceEngine.SIZE) b.setPixel(x, y, Color.rgb(r.nextInt(256), (x * 2) % 256, (y * 2) % 256))
        return b
    }

    // Test: The bundled model runs and gives one 192-number unit vector per face; the same face gives the same vector.
    @Test fun modelGivesUnitEmbeddings() {
        FaceEngine(ctx).use { e ->
            val a = picture(1); val b = picture(2)
            val v = e.embed(listOf(a, b, a))
            assertEquals(3, v.size)
            v.forEach { assertEquals(FaceEngine.DIM, it.size); assertTrue(abs(FaceVectors.similarity(it, it) - 1f) < 1e-3f) }
            assertTrue(FaceVectors.similarity(v[0], v[2]) > 0.999f)
        }
    }

    /** A fake face near [base]. */
    private fun face(base: FloatArray, r: Random) = FoundFace(
        0.3f, 0.3f, 0.5f, 0.5f,
        FaceVectors.normalise(FloatArray(FaceEngine.DIM) { base[it] + (r.nextFloat() - 0.5f) * 0.01f }),
    )

    // Test: Faces are saved, grouped into people, merged, removed and deleted.
    @Test fun storeGroupsMergesAndDeletes() {
        val r = Random(9)
        val alice = FaceVectors.normalise(FloatArray(FaceEngine.DIM) { r.nextFloat() - 0.5f })
        val bob = FaceVectors.normalise(FloatArray(FaceEngine.DIM) { r.nextFloat() - 0.5f })
        val g = store.grouper()
        g.save(
            listOf(
                FaceResult("content://test/1", "1|1", listOf(face(alice, r))),
                FaceResult("content://test/2", "1|1", listOf(face(alice, r), face(bob, r))),
                FaceResult("content://test/3", "1|1", listOf(face(bob, r))),
                FaceResult("content://test/4", "1|1", null),
            ),
        )
        var snap = store.snapshot()
        assertEquals(4, snap.faces.size)
        assertEquals(4, snap.checked.size)
        assertEquals(2, snap.people.size)
        val byPhoto = snap.faces.groupBy { it.mediaId }
        val a = byPhoto.getValue("content://test/1").single().personId!!
        val b = byPhoto.getValue("content://test/3").single().personId!!
        assertNotEquals(a, b)
        assertEquals(setOf(a, b), byPhoto.getValue("content://test/2").map { it.personId }.toSet())

        // A new run reads the sealed embeddings back and puts a new photo of Alice with her.
        store.grouper().save(listOf(FaceResult("content://test/5", "1|1", listOf(face(alice, r)))))
        assertEquals(a, store.snapshot().faces.single { it.mediaId == "content://test/5" }.personId)

        store.rename(a, "Alice")
        store.removePhotos(a, setOf("content://test/5"))
        snap = store.snapshot()
        assertEquals(null, snap.faces.single { it.mediaId == "content://test/5" }.personId)
        store.grouper().placePending()
        // "Not this person" keeps the face away from Alice.
        assertNotEquals(a, store.snapshot().faces.single { it.mediaId == "content://test/5" }.personId)

        store.merge(b, a)
        snap = store.snapshot()
        assertTrue(snap.people.none { it.id == b })
        assertEquals("Alice", snap.people.single { it.id == a }.name)

        store.deleteAll()
        snap = store.snapshot()
        assertTrue(snap.faces.isEmpty() && snap.people.isEmpty() && snap.checked.isEmpty())
    }
}
