/*
  FILE OVERVIEW
  What the first-scan setup popup offers to download: the extra text languages, with their sizes and the wording of the download progress. Pure Kotlin; the popup is
  ui/screens/ScanSetupDialog.kt and the downloads run at the start of the scan (work/ScanWorker.kt).
*/

package com.promptphotos.app.domain

/** One optional download. */
data class SetupItem(
    /** Text language code ("mal"), see [IndicText]. */
    val id: String,
    /** Shown to the user. */
    val title: String,
    /** Download size in bytes. */
    val bytes: Long,
)

/** The optional downloads of the first scan. */
object ScanSetup {
    /** Everything on offer: the languages in Settings order. */
    val ITEMS: List<SetupItem> = IndicText.PACKS.map { SetupItem(it.code, it.title, it.bytes) }

    /** The items with these ids, in the order of [ITEMS]; unknown ids are ignored. */
    fun of(ids: Set<String>): List<SetupItem> = ITEMS.filter { it.id in ids }

    /** Total download size of these ids. */
    fun bytes(ids: Set<String>): Long = of(ids).sumOf { it.bytes }

    /** "Hindi, Malayalam". */
    fun names(ids: Set<String>): String = of(ids).joinToString(", ") { it.title }

    /** Bytes as whole KB, the unit the scan counts download progress in (fits an Int). */
    fun kb(bytes: Long): Int = (bytes / 1000).toInt()

    /** "1.2 of 5.3 MB", from KB. */
    fun progressLabel(doneKb: Int, totalKb: Int): String =
        String.format(java.util.Locale.US, "%.1f of %.1f MB", doneKb / 1000.0, totalKb / 1000.0)
}
