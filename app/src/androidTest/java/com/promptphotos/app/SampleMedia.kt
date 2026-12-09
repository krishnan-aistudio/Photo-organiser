package com.promptphotos.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.provider.MediaStore

/**
 * Real image files for on-device tests: drawn with Android's Canvas and saved into the
 * phone's media library through MediaStore, exactly like files from a camera or a
 * screenshot tool. The test app owns them, so it can read and delete them without
 * any permission.
 */
class SampleMedia(private val ctx: Context) {
    val uris = ArrayList<Uri>()

    fun textImage(w: Int, h: Int, lines: List<String>, size: Float = 46f): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size }
        var y = size * 2
        for (line in lines) {
            c.drawText(line, size, y, p)
            y += size * 1.6f
        }
        return bmp
    }

    fun gradient(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(40, 120, 220), Color.rgb(250, 200, 90), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        // Some edges so the sharpness estimate has detail to measure.
        val line = Paint().apply { color = Color.WHITE; strokeWidth = 3f }
        for (x in 0 until w step 40) c.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), line)
        return bmp
    }

    fun save(name: String, relPath: String, bmp: Bitmap, png: Boolean): Uri {
        val r = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (png) "image/png" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        r.openOutputStream(uri)!!.use { bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it) }
        r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        bmp.recycle()
        uris += uri
        return uri
    }

    /** A café receipt, a payment screenshot, a train ticket and an ordinary picture. */
    fun createSet(): Map<String, Uri> = mapOf(
        "receipt" to save(
            "po_test_receipt.jpg", "Pictures/PO-Test/",
            textImage(
                1200, 1600,
                listOf(
                    "Cafe Mocha", "Bandra West, Mumbai", "TAX INVOICE", "GSTIN 27ABCDE1234F1Z5", "Bill No: CM-20931",
                    "Date: 12/03/2024", "Cappuccino 2 360.00", "Subtotal 540.00", "CGST 2.5% 13.50", "SGST 2.5% 13.50",
                    "Grand Total Rs 567.00", "Thank you, visit again",
                ),
                size = 52f,
            ),
            png = false,
        ),
        "payment" to save(
            "Screenshot_20240305-101010.png", "Pictures/Screenshots/",
            textImage(
                1080, 2400,
                listOf(
                    "Payment successful", "Rs 1,250 paid to", "Ramesh Kirana Store", "UPI transaction ID 412345678901",
                    "Debited from HDFC Bank", "5 Mar 2024, 10:02 am",
                ),
                size = 56f,
            ),
            png = true,
        ),
        "ticket" to save(
            "po_test_ticket.jpg", "Pictures/PO-Test/",
            textImage(
                1200, 1400,
                listOf(
                    "Electronic Reservation Slip", "PNR 8423456789", "Train No 12951 Mumbai Rajdhani", "Passenger 1 Coach B2 Berth 21",
                    "Departure 17:00 Boarding BCT", "Journey date 20/04/2024",
                ),
                size = 52f,
            ),
            png = false,
        ),
        "photo" to save("po_test_photo.jpg", "Pictures/PO-Test/", gradient(1600, 1200), png = false),
    )

    fun deleteAll() {
        uris.forEach { try { ctx.contentResolver.delete(it, null, null) } catch (_: Exception) { } }
        uris.clear()
    }
}
