package com.company.gymme.locale

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import javax.inject.Inject

interface AppLocaleManager {
    fun current(): AppLanguage
    fun apply(language: AppLanguage)
}

class AppCompatLocaleManager @Inject constructor() : AppLocaleManager {
    override fun current(): AppLanguage =
        AppLanguage.fromTag(AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { null })

    override fun apply(language: AppLanguage) {
        val locales = language.tag?.let { LocaleListCompat.forLanguageTags(it) }
            ?: LocaleListCompat.getEmptyLocaleList()
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
