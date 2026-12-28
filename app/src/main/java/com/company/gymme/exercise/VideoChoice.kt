package com.company.gymme.exercise

object VideoChoice {
    /** The video in the user's language, else the English one, else none. */
    fun pick(videoIds: Map<String, String>, language: String): String? = videoIds[language] ?: videoIds["en"]
}
