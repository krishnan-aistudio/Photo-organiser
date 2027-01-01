package com.promptphotos.app

import android.Manifest
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Process
import android.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.promptphotos.app.work.Analyzer
import com.promptphotos.app.work.VisualSorter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BenchTmp {
    @get:Rule val perms: GrantPermissionRule = GrantPermissionRule.grant(
        *(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)))
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val out = StringBuilder()
    private fun log(s: String) { out.append(s).append('\n') }
    private inline fun m(name: String, n: Int, f: (Int) -> Unit) {
        val w = System.nanoTime(); val c = Process.getElapsedCpuTime()
        repeat(n) { f(it) }
        log("%-34s wall %7.1f ms  cpu %7.1f ms".format(name, (System.nanoTime() - w) / 1e6 / n, (Process.getElapsedCpuTime() - c).toDouble() / n))
    }
    private fun small(b: Bitmap, long: Int): Bitmap { val s = long.toFloat() / maxOf(b.width, b.height); return Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true) }

    @Test fun bench() = runBlocking {
        val media = SampleMedia(ctx)
        try {
            val src = listOf("po_cat.jpg", "po_coffee.jpg", "po_rocket.jpg").map { a -> inst.context.assets.open(a).use { BitmapFactory.decodeStream(it) } }
            val big = src.map { Bitmap.createScaledBitmap(it, 4000, 3000, true) }
            val shot = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b); c.drawColor(Color.WHITE); val p = Paint().apply { textSize = 38f; isAntiAlias = true }
                for (i in 0 until 40) c.drawText("Line $i total amount paid Rs ${i * 137} to shop", 40f, 80f + i * 56, p)
            }
            val photos = (0 until 12).map { media.save("bench_$it.jpg", "Pictures/PO-Test/", big[it % 3].copy(Bitmap.Config.ARGB_8888, false), png = false) }
            val shotUri = media.save("bench_shot.jpg", "Pictures/PO-Test/", shot.copy(Bitmap.Config.ARGB_8888, false), png = false)
            val r = ctx.contentResolver
            m("thumb first time (made by Android)", 12) { r.loadThumbnail(photos[it], Size(720, 720), null) }
            m("thumb again", 12) { r.loadThumbnail(photos[it], Size(720, 720), null) }
            val t = photos.take(3).map { r.loadThumbnail(it, Size(720, 720), null).copy(Bitmap.Config.ARGB_8888, false) }
            log("thumb ${t[0].width}x${t[0].height}")
            val lab = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build())
            val txt = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            suspend fun labels(b: Bitmap) = lab.process(InputImage.fromBitmap(b, 0)).await().map { "${it.text} ${"%.2f".format(it.confidence)}" }
            suspend fun text(b: Bitmap) = txt.process(InputImage.fromBitmap(b, 0)).await().text
            labels(t[0]); text(t[0])
            m("labels 720", 30) { labels(t[it % 3]) }
            val s = t.map { small(it, 360) }
            m("labels 360", 30) { labels(s[it % 3]) }
            t.indices.forEach { log("720 ${labels(t[it])}\n360 ${labels(s[it])}") }
            lateinit var mm: VisualSorter.Matcher
            m("open model", 1) { mm = VisualSorter.matcher(ctx)!! }
            mm.match(t[0])
            m("picture model", 30) { mm.match(t[it % 3]) }
            m("fingerprint, sharpness", 30) { Analyzer.grey(t[it % 3]); Analyzer.dHash(t[it % 3]) }
            m("quick text, photo 720", 15) { text(t[it % 3]) }
            val st = small(shot, 720); m("quick text, screenshot 720", 10) { text(st) }
            val a = Analyzer(ctx)
            fun large(u: Uri, e: Int) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, u)) { d, i, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val k = e.toFloat() / maxOf(i.size.width, i.size.height); d.setTargetSize((i.size.width * k).toInt(), (i.size.height * k).toInt()) }
            m("large decode, 12 MP photo", 6) { large(photos[it], 1600) }
            m("large decode, screenshot", 6) { large(shotUri, 1600) }
            val pl = large(photos[1], 1600); val sl = large(shotUri, 1600)
            m("large text, photo 1600", 10) { text(pl) }
            m("large text, screenshot 1600", 10) { text(sl) }
            val sm = large(shotUri, 1200); m("large text, screenshot 1200", 10) { text(sm) }
            a.close(); lab.close(); txt.close(); mm.close()
        } finally {
            media.deleteAll()
            File(ctx.getExternalFilesDir(null), "screenshots").apply { mkdirs() }.resolve("bench.txt").writeText(out.toString())
        }
    }
}
