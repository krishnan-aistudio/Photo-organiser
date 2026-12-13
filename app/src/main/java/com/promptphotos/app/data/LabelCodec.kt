/*
  FILE OVERVIEW
  Tiny helper that turns the list of ML Kit labels (name + confidence) into one text column for the
  database and back again.
*/

package com.promptphotos.app.data

/** Stores labels as text lines "label<TAB>confidence". */
object LabelCodec {
    /** Labels -> text: one "label<TAB>confidence" line per label. Tabs/newlines in names are replaced so the format stays parseable. */
    fun encode(labels: List<Pair<String, Float>>): String =
        labels.joinToString("\n") { "${it.first.replace('\t', ' ').replace('\n', ' ')}\t${it.second}" }

    /** Text -> labels. Lines that can't be parsed are skipped instead of failing. */
    fun decode(s: String): List<Pair<String, Float>> =
        if (s.isBlank()) emptyList()
        else s.split('\n').mapNotNull { line ->
            /** The confidence is after the last tab, so a label name can never break the split. */
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) null else line.substring(0, tab) to (line.substring(tab + 1).toFloatOrNull() ?: return@mapNotNull null)
        }
}
