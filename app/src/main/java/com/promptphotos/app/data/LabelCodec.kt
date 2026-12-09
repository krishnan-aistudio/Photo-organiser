package com.promptphotos.app.data

/** Stores labels as text lines "label<TAB>confidence". */
object LabelCodec {
    fun encode(labels: List<Pair<String, Float>>): String =
        labels.joinToString("\n") { "${it.first.replace('\t', ' ').replace('\n', ' ')}\t${it.second}" }

    fun decode(s: String): List<Pair<String, Float>> =
        if (s.isBlank()) emptyList()
        else s.split('\n').mapNotNull { line ->
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) null else line.substring(0, tab) to (line.substring(tab + 1).toFloatOrNull() ?: return@mapNotNull null)
        }
}
