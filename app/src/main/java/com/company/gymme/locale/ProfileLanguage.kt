package com.company.gymme.locale

private val SUPPORTED_PROFILE_LANGUAGES = setOf("en", "fr", "ar")

/** The `profile.language` code for this app language; SYSTEM resolves to the device language, else "en". */
fun AppLanguage.toProfileLanguage(system: SystemLanguageProvider): String = when (this) {
    AppLanguage.ENGLISH -> "en"
    AppLanguage.FRENCH -> "fr"
    AppLanguage.ARABIC -> "ar"
    AppLanguage.SYSTEM -> system.language().takeIf { it in SUPPORTED_PROFILE_LANGUAGES } ?: "en"
}
