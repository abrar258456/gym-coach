package com.company.gymme.locale

enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    FRENCH("fr"),
    /** Latin-digit extension keeps numbers 0-9 in Arabic (project rule). */
    ARABIC("ar-u-nu-latn");

    companion object {
        /** Maps a BCP-47 tag (or comma-separated list; first wins) to a language by its language subtag. */
        private fun languageOf(tag: String?): String =
            tag?.trim()?.substringBefore('-')?.substringBefore('_')?.lowercase().orEmpty()

        fun fromTag(tag: String?): AppLanguage {
            val language = languageOf(tag?.substringBefore(','))
            return entries.firstOrNull { it.tag != null && languageOf(it.tag) == language } ?: SYSTEM
        }
    }
}
