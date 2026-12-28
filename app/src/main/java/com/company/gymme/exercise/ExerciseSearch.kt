package com.company.gymme.exercise

import java.text.Normalizer
import java.util.Locale

object ExerciseSearch {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val spaces = Regex("\\s+")

    /** Lowercases, strips accents and Arabic diacritics, and unifies Arabic letter variants. */
    fun normalize(s: String): String {
        val stripped = combiningMarks.replace(Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")
        val mapped = buildString(stripped.length) {
            for (c in stripped) {
                when (c) {
                    'ـ' -> Unit
                    'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                    'ة' -> append('ه')
                    'ى' -> append('ي')
                    else -> append(c)
                }
            }
        }
        return spaces.replace(mapped, " ").trim()
    }

    fun matches(query: String, name: String): Boolean {
        val q = normalize(query)
        return q.isEmpty() || normalize(name).contains(q)
    }
}
