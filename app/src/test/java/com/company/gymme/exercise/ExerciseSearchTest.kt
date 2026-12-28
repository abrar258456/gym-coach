package com.company.gymme.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExerciseSearchTest {
    @Test fun accentInsensitive() {
        assertThat(ExerciseSearch.matches("developpe", "Développé couché")).isTrue()
    }

    @Test fun caseInsensitive() {
        assertThat(ExerciseSearch.matches("SQUAT", "Goblet squat")).isTrue()
        assertThat(ExerciseSearch.matches("squat", "Goblet SQUAT")).isTrue()
    }

    @Test fun arabicAlefVariants() {
        assertThat(ExerciseSearch.matches("اطالة", "إطالة")).isTrue()
        assertThat(ExerciseSearch.matches("الارداف", "الأرداف")).isTrue()
    }

    @Test fun arabicHarakatIgnored() {
        assertThat(ExerciseSearch.matches("جسر", "جِسْر")).isTrue()
    }

    @Test fun blankQueryMatchesAll() {
        assertThat(ExerciseSearch.matches("", "anything")).isTrue()
        assertThat(ExerciseSearch.matches("   ", "anything")).isTrue()
    }

    @Test fun nonMatchingQueryIsRejected() {
        assertThat(ExerciseSearch.matches("deadlift", "Goblet squat")).isFalse()
    }
}
