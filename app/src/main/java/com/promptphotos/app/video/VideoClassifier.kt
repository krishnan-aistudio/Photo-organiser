/*
  FILE OVERVIEW
  Sorts videos into the video Smart Categories. Pure Kotlin rules over reliable facts only: the
  folder and file name the video came from, its duration and resolution, its provenance metadata,
  and (for the user's own categories) its on-device labels. When the evidence isn't there, no
  category is given. Large / Long / Recently Added are worked out live (dynamicHits), never stored.
*/
package com.promptphotos.app.video

import com.promptphotos.app.domain.MediaItem
import com.promptphotos.app.domain.SmartAlbums
import com.promptphotos.app.smartcat.CustomRule
import com.promptphotos.app.smartcat.OriginResult
import com.promptphotos.app.smartcat.OriginType
import com.promptphotos.app.smartcat.SmartCatalog
import com.promptphotos.app.smartcat.SmartHit
import com.promptphotos.app.smartcat.SmartResult
import com.promptphotos.app.smartcat.SmartTag
import com.promptphotos.app.smartcat.Source
import com.promptphotos.app.smartcat.StoredHit
import com.promptphotos.app.smartcat.TextNorm

/** What the video metadata reader found about one video (all optional; 0 = unknown). */
data class VideoFacts(
    /** Length in ms, from the file itself (MediaStore's value is used when this is 0). */
    val durationMs: Long = 0,
    /** Frame width in pixels, after rotation. */
    val width: Int = 0,
    /** Frame height in pixels, after rotation. */
    val height: Int = 0,
    /** Average bit rate in bits per second. */
    val bitrate: Long = 0,
    /** Frames per second (0 if unknown). */
    val frameRate: Float = 0f,
    /** True if the file has an audio track. */
    val hasAudio: Boolean = false,
    /** Fingerprints (64-bit dHash) of frames at 10%, 50% and 90% of the video. */
    val frames: List<Long> = emptyList(),
    /** False if Android could not read the file (corrupted or unsupported). */
    val readable: Boolean = true,
    /** Encoder tag from the file (e.g. "Lavf60.3.100"), if any. */
    val encoder: String? = null,
)

object VideoClassifier {
    /** Bump when the rules change; videos are then sorted again (metadata is not re-read). */
    const val VERSION = 1
    const val MODEL_VERSION = "video-rules-$VERSION"

    /** "Large Videos" from this size. */
    const val LARGE_BYTES = 100L * 1024 * 1024
    /** "Long Videos" from this length. */
    const val LONG_MS = 10L * 60 * 1000
    /** "Recently Added" looks back this many days (same as the Recently Added album). */
    const val RECENT_DAYS = SmartAlbums.RECENT_DAYS
    private const val DAY = 24L * 60 * 60 * 1000

    private val SCREEN_PATH = listOf("screenrecord", "screen recordings", "screen_recordings", "screenrecorder", "screen recorder", "screen record", "screencast")
    private val SCREEN_NAME = Regex("^(screen[-_ ]?record|screenrecord|screen_recording|screencast|xrecorder|az_recorder|record_screen)", RegexOption.IGNORE_CASE)
    /** Folder names of social apps (WhatsApp has its own category). */
    private val SOCIAL = listOf("instagram", "facebook", "messenger", "snapchat", "telegram", "tiktok", "sharechat", "moj", "josh", "twitter", "threads", "signal", "likee", "roposo")
    /** File-name hints of films. */
    private val FILM_TOKENS = Regex("""(?i)(\b(19|20)\d\d\b|\b(480|576|720|1080|2160)p\b|\bx26[45]\b|\bhevc\b|\bbluray\b|\bblu-ray\b|\bweb-?dl\b|\bwebrip\b|\bhdrip\b|\bdvdrip\b|\bbrrip\b|\bhdtv\b)""")
    /** AI video tools, matched as whole words in the file name or folder. */
    private val AI_TOOLS = Regex("""(?i)(?<![a-z])(sora|runway|gen-?[23]|pika|kling|veo|hailuo|minimax|luma|dream machine|invideo|synthesia|heygen|ai[ _-]?video|ai[ _-]?generated)(?![a-z])""")

    /**
     * Sorts one video. [labels] are the scan's on-device labels for the video's thumbnail; they are
     * used only for the user's own categories.
     */
    fun classify(
        m: MediaItem, facts: VideoFacts?, origin: OriginResult, labels: List<Pair<String, Float>> = emptyList(),
        custom: List<CustomRule> = emptyList(),
    ): SmartResult {
        if (!m.isVideo) return SmartResult(emptyList(), emptyList(), null, null)
        val path = (m.relPath + "/" + m.bucket).lowercase()
        val rel = m.relPath.lowercase()
        val name = m.name
        val hits = LinkedHashMap<String, SmartHit>()
        val why = ArrayList<SmartTag>()
        fun add(key: String, conf: Float, reason: String, source: String = Source.RULES) {
            if ((hits[key]?.confidence ?: 0f) < conf) hits[key] = SmartHit(key, conf, source)
            why += SmartTag(SmartTag.EVIDENCE, reason, conf)
        }

        val screen = SCREEN_PATH.any { path.contains(it) } || SCREEN_NAME.containsMatchIn(name)
        if (screen) add(SmartCatalog.VID_SCREEN, if (SCREEN_PATH.any { path.contains(it) }) 0.9f else 0.8f, "screen-recorder folder or name")

        val whatsapp = path.contains("whatsapp")
        if (whatsapp) add(SmartCatalog.VID_WHATSAPP, 0.9f, "WhatsApp folder")

        val social = SOCIAL.firstOrNull { Regex("(?<![a-z])$it(?![a-z])").containsMatchIn(path) }
        if (social != null && !whatsapp) add(SmartCatalog.VID_SOCIAL, 0.85f, "$social folder")

        // Camera: only the camera folder counts (a VID_… name alone may be a forwarded file).
        val cameraFolder = rel.startsWith("dcim/camera") || rel.startsWith("dcim/100andro") || (rel.startsWith("dcim/") && m.bucket.equals("Camera", true))
        if (cameraFolder && !screen) add(SmartCatalog.VID_CAMERA, 0.9f, "camera folder")

        val downloads = rel.startsWith("download/") || rel.startsWith("downloads/") || m.bucket.equals("Download", true)
        if (downloads) add(SmartCatalog.VID_DOWNLOADS, 0.9f, "Download folder")

        // Movies: long, never a camera/screen/chat recording, and with a second piece of evidence.
        val duration = if ((facts?.durationMs ?: 0) > 0) facts!!.durationMs else m.durationMs
        val notPersonal = !cameraFolder && !screen && !whatsapp && social == null
        val filmName = FILM_TOKENS.containsMatchIn(name)
        val inMovies = rel.startsWith("movies/")
        if (notPersonal && duration >= 60 * 60_000L && (inMovies || downloads || filmName)) add(SmartCatalog.VID_MOVIES, 0.8f, "over an hour long, film location or name")
        else if (notPersonal && duration >= 40 * 60_000L && filmName) add(SmartCatalog.VID_MOVIES, 0.75f, "40+ minutes with a film-style name")

        // AI: provenance first; then a known AI video tool in the name or folder (unless the file says camera capture).
        if (origin.isAi) add(SmartCatalog.VID_AI, origin.confidence, origin.status.title, Source.PROVENANCE)
        else if (origin.type != OriginType.CAMERA && !cameraFolder && !screen) {
            val tool = AI_TOOLS.find(name.substringBeforeLast('.')) ?: AI_TOOLS.find(path)
            if (tool != null) add(SmartCatalog.VID_AI, 0.7f, "AI video tool \"${tool.value}\" in the name or folder")
        }

        // The user's own video categories: keywords in the labels, file name or folder.
        val words = TextNorm.normalise("$name ${m.relPath} ${m.bucket}").split(' ').toHashSet()
        val lab = labels.filter { it.second >= 0.6f }.map { it.first.lowercase() }.toSet()
        for (rule in custom) for (kw in rule.keywords) {
            val k = TextNorm.normalise(kw)
            if (k.isEmpty()) continue
            if (k in lab || k in words || (' ' in k && TextNorm.normalise("$name ${m.relPath}").contains(k))) add(rule.key, 0.75f, "“$kw”", Source.CUSTOM)
        }

        val list = hits.values.sortedByDescending { it.confidence }
        val content = list.firstOrNull()?.let { SmartCatalog.def(it.key)?.name }
        return SmartResult(list, why.distinctBy { it.value }.take(10), null, content)
    }

    /**
     * Large / Long / Recently Added for a video at time [now]. These change with time and settings,
     * so they are worked out whenever shown instead of being saved.
     */
    fun dynamicHits(m: MediaItem, facts: VideoFacts?, now: Long): List<StoredHit> {
        if (!m.isVideo) return emptyList()
        val out = ArrayList<StoredHit>(3)
        val duration = if ((facts?.durationMs ?: 0) > 0) facts!!.durationMs else m.durationMs
        if (m.size >= LARGE_BYTES) out += StoredHit(SmartCatalog.VID_LARGE, 1f, Source.RULES)
        if (duration >= LONG_MS) out += StoredHit(SmartCatalog.VID_LONG, 1f, Source.RULES)
        val added = SmartAlbums.addedAt(m)
        if (added > 0 && now - added in 0..RECENT_DAYS * DAY) out += StoredHit(SmartCatalog.VID_RECENT, 1f, Source.RULES)
        return out
    }
}
