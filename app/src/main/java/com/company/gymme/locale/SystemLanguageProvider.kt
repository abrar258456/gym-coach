package com.company.gymme.locale

/** Language code of the device (system) locale, independent of the per-app language. */
fun interface SystemLanguageProvider {
    fun language(): String
}
