package com.company.gymme.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.text.Bidi

class BidiTextTest {
    private val number = "6"

    private fun sentence(name: String) = "حصة منجزة لـ $name: $number تمارين"

    /** True when the colon after the name follows the Arabic sentence, not the name. */
    private fun colonFollowsSentence(sentence: String): Boolean {
        val bidi = Bidi(sentence, Bidi.DIRECTION_RIGHT_TO_LEFT)
        return bidi.getLevelAt(sentence.indexOf(':')) == bidi.baseLevel
    }

    @Test fun `a latin name alone pulls the number to its side`() {
        assertThat(colonFollowsSentence(sentence("Sami"))).isFalse()
    }

    @Test fun `an isolated latin name leaves the number in the sentence`() {
        assertThat(colonFollowsSentence(sentence(isolated("Sami")))).isTrue()
    }

    @Test fun `an isolated arabic name does not disturb a french sentence`() {
        val text = "${isolated("سامي")} : 6 exercices"
        val bidi = Bidi(text, Bidi.DIRECTION_LEFT_TO_RIGHT)
        assertThat(bidi.getLevelAt(text.indexOf('6'))).isEqualTo(0)
    }
}
