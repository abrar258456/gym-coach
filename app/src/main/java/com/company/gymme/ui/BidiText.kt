package com.company.gymme.ui

/**
 * [text] typed by a person, ready to be placed inside a translated sentence: a name written from left to right in an
 * Arabic sentence (or the reverse) then leaves the numbers and punctuation next to it in their place.
 */
fun isolated(text: String): String = "\u2068$text\u2069"
