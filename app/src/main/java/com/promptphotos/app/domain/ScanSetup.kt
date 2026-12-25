/*
  FILE OVERVIEW
  What the first-scan setup popup offers to download: Smart sorting (the picture model) and the extra
  text languages, with their sizes and the wording of the download progress. Pure Kotlin; the popup is
  ui/screens/ScanSetupDialog.kt and the downloads run at the start of the scan (work/ScanWorker.kt).
*/

package com.promptphotos.app.domain

/** One optional download. */
data class SetupItem(
    /** [ScanSetup.SMART_SORTING], or a text language code ("mal"). */
    val id: String,
    /** Shown to the user. */
    val title: String,
    /** Download size in bytes. */
    val bytes: Long,
)

/** The optional downloads of the first scan. */
object ScanSetup {
    /** Id of Smart sorting; every other id is an [IndicText] language code. */
    const val SMART_SORTING = "smart_sorting"

    /** Everything on offer: Smart sorting first (it matters most), then the languages in Settings order. */
    val ITEMS: List<SetupItem> =
        listOf(SetupItem(SMART_SORTING, "Smart sorting", VisualSort.MODEL.bytes)) + IndicText.PACKS.map { SetupItem(it.code, it.title, it.bytes) }

    /** The items with these ids, in the order of [ITEMS]; unknown ids are ignored. */
    fun of(ids: Set<String>): List<SetupItem> = ITEMS.filter { it.id in ids }

    /** Total download size of these ids. */
    fun bytes(ids: Set<String>): Long = of(ids).sumOf { it.bytes }

    /** "Smart sorting, Malayalam". */
    fun names(ids: Set<String>): String = of(ids).joinToString(", ") { it.title }

    /** Bytes as whole KB, the unit the scan counts download progress in (fits an Int). */
    fun kb(bytes: Long): Int = (bytes / 1000).toInt()

    /** "12.3 of 41.0 MB", from KB. */
    fun progressLabel(doneKb: Int, totalKb: Int): String =
        String.format(java.util.Locale.US, "%.1f of %.1f MB", doneKb / 1000.0, totalKb / 1000.0)
}
