package com.company.gymme.auth

import androidx.annotation.StringRes
import com.company.gymme.R

@StringRes
fun AuthError.messageRes(): Int = when (this) {
    AuthError.INVALID_EMAIL -> R.string.error_invalid_email
    AuthError.WEAK_PASSWORD -> R.string.error_weak_password
    AuthError.EMAIL_IN_USE -> R.string.error_email_in_use
    AuthError.WRONG_CREDENTIALS -> R.string.error_wrong_credentials
    AuthError.TOO_MANY_ATTEMPTS -> R.string.error_too_many
    AuthError.NO_NETWORK -> R.string.error_no_network
    AuthError.UNKNOWN -> R.string.error_unknown
}

@StringRes
fun FormError.messageRes(): Int = when (this) {
    FormError.EMAIL_INVALID -> R.string.error_invalid_email
    FormError.PASSWORD_TOO_SHORT -> R.string.error_weak_password
    FormError.PASSWORDS_DIFFER -> R.string.error_passwords_differ
}
