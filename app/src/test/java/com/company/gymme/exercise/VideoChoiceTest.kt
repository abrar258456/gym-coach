package com.company.gymme.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoChoiceTest {
    @Test fun prefersUserLanguage() {
        assertThat(VideoChoice.pick(mapOf("en" to "AAAAAAAAAAA", "fr" to "BBBBBBBBBBB"), "fr")).isEqualTo("BBBBBBBBBBB")
    }

    @Test fun fallsBackToEnglish() {
        assertThat(VideoChoice.pick(mapOf("en" to "AAAAAAAAAAA"), "ar")).isEqualTo("AAAAAAAAAAA")
    }

    @Test fun noVideoIsNull() {
        assertThat(VideoChoice.pick(emptyMap(), "en")).isNull()
    }
}
