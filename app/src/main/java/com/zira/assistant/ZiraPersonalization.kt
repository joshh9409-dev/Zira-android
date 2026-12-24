package com.zira.assistant

import java.util.Locale

/** User-selected personality; not inferred from private data or automatically persisted. */
enum class ZiraTone(val label: String, val prompt: String) {
    NATURAL("Warm & natural", "Be warm, conversational and specific. Avoid repeated stock responses."),
    PLAYFUL("Playful & cheeky", "Be witty, playful and confident when appropriate. Use light humour, not repetitive compliments."),
    FOCUSED("Focused & practical", "Be concise, direct and project-focused. Explain actionable next steps.")
}

object ZiraPersonalization {
    private val words = Regex("[a-z0-9]{3,}")
    private val stop = setOf("the","and","you","your","what","that","how","can","could","would","please","tell","zira","sir","for","with","about","this")
    private fun tokens(value: String) = words.findAll(value.lowercase(Locale.UK)).map { it.value }.filterNot { it in stop }.toSet()

    /** Rank only explicitly approved notes. Never infer, retrieve or persist sensitive data. */
    fun relevantNotes(query: String, notes: List<String>, maxChars: Int = 1400): String {
        val q = tokens(query)
        val ranked = notes.withIndex().filter {
            it.value.isNotBlank() && !ZiraPolicy.privateContent(it.value)
        }.sortedWith(compareByDescending<IndexedValue<String>> { (tokens(it.value) intersect q).size }
            .thenByDescending { it.index })
        val result = mutableListOf<String>()
        var used = 0
        for (note in ranked) {
            val text = note.value.trim().take(500)
            if (used + text.length + 1 > maxChars) continue
            result += text
            used += text.length + 1
        }
        return result.joinToString("\n")
    }

    /** Explicit feedback becomes a proposed note, never an automatic instruction change. */
    fun correction(text: String): String? = text.trim().take(500).takeIf { it.isNotBlank() && !ZiraPolicy.privateContent(it) }
}
