package com.company.gymme.locale

import androidx.annotation.StringRes
import com.company.gymme.R

@StringRes
fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.SYSTEM -> R.string.language_system
    AppLanguage.ENGLISH -> R.string.language_en
    AppLanguage.FRENCH -> R.string.language_fr
    AppLanguage.ARABIC -> R.string.language_ar
}
