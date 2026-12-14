/*
  FILE OVERVIEW
  A small Google Drive REST (v3) client over HTTPS: reads the signed-in user's email, creates
  folders, and uploads or replaces a photo with a resumable upload. Only files the app creates are
  touched (drive.file scope). No Google API client library is needed for these few calls.
*/

package com.promptphotos.app.backup

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** An HTTP error from Drive, with its status code and Drive's reason (e.g. storageQuotaExceeded). */
class DriveHttpException(val code: Int, val reason: String, message: String) : IOException(message) {
    /** The user's Drive is full. */
    val quotaExceeded: Boolean get() = reason == "storageQuotaExceeded" || reason == "quotaExceeded"
}

/**
 * Drive calls made with a token from [token]. On a 401 the token is refreshed once through
 * [refresh] (which clears the old token and returns a new one) and the call is repeated.
 */
class DriveClient(private var token: String, private val refresh: suspend (String) -> String) {
    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val FOLDER = "application/vnd.google-apps.folder"
    }

    /** The signed-in user's email address. */
    suspend fun userEmail(): String =
        call { json(open("$API/about?fields=user(emailAddress)", "GET")) }
            .getJSONObject("user").optString("emailAddress")

    /** True if the folder exists and isn't in the bin. */
    suspend fun folderAlive(id: String): Boolean = try {
        val o = call { json(open("$API/files/${enc(id)}?fields=id,trashed", "GET")) }
        !o.optBoolean("trashed", false)
    } catch (e: DriveHttpException) {
        if (e.code == 404) false else throw e
    }

    /** Creates a folder (in [parent], or at the top of My Drive) and returns its id. */
    suspend fun createFolder(name: String, parent: String?): String = call {
        val body = JSONObject().put("name", name).put("mimeType", FOLDER)
        if (parent != null) body.put("parents", JSONArray().put(parent))
        val c = open("$API/files?fields=id", "POST", "application/json; charset=UTF-8")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        json(c)
    }.getString("id")

    /**
     * Uploads a file into [folder] and returns its Drive id. With [replaceId] the existing Drive
     * file's content is replaced instead (the photo was edited on the phone).
     */
    suspend fun upload(name: String, mime: String, length: Long, folder: String, replaceId: String?, data: () -> InputStream): String {
        // 1. Start a resumable upload session; Drive answers with the session URL.
        val session = call {
            val meta = JSONObject().put("name", name)
            val url = if (replaceId == null) {
                meta.put("parents", JSONArray().put(folder))
                "$UPLOAD/files?uploadType=resumable&fields=id"
            } else "$UPLOAD/files/${enc(replaceId)}?uploadType=resumable&fields=id"
            val c = open(url, "POST", "application/json; charset=UTF-8")
            // HttpURLConnection has no PATCH; Google APIs accept this override header.
            if (replaceId != null) c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("X-Upload-Content-Type", mime)
            c.setRequestProperty("X-Upload-Content-Length", length.toString())
            c.outputStream.use { it.write(meta.toString().toByteArray()) }
            check(c)
            c.getHeaderField("Location") ?: throw IOException("Drive gave no upload address")
        }
        // 2. Send the bytes in one request (the session URL carries the authorisation).
        val c = (URL(session).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 30_000
            readTimeout = 120_000
            setRequestProperty("Content-Type", mime)
            setFixedLengthStreamingMode(length)
        }
        data().use { input -> c.outputStream.use { out -> input.copyTo(out, 64 * 1024) } }
        return json(c).getString("id")
    }

    /** Runs [block], refreshing the token once on 401. */
    private suspend fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: DriveHttpException) {
        if (e.code != 401) throw e
        token = refresh(token)
        block()
    }

    /** Opens an authorised connection. */
    private fun open(url: String, method: String, contentType: String? = null): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
            if (contentType != null) { doOutput = true; setRequestProperty("Content-Type", contentType) }
        }

    /** Throws [DriveHttpException] for an error status. */
    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code in 200..299) return
        val text = try { c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty() } catch (_: Exception) { "" }
        val reason = try {
            JSONObject(text).getJSONObject("error").getJSONArray("errors").getJSONObject(0).optString("reason")
        } catch (_: Exception) { "" }
        c.disconnect()
        throw DriveHttpException(code, reason, "Drive error $code $reason")
    }

    /** Reads a JSON answer. */
    private fun json(c: HttpURLConnection): JSONObject {
        check(c)
        return c.inputStream.bufferedReader().use { JSONObject(it.readText()) }.also { c.disconnect() }
    }

    /** URL-encodes a path part. */
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
