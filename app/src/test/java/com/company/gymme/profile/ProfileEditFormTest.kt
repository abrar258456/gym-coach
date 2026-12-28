package com.company.gymme.profile

import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.DayOfWeek

class ProfileEditFormTest {
    private fun form(section: ProfileSection) = ProfileEditForm.from(sampleProfile(), section)

    @Test fun unchangedSectionsAreValidAndKeepTheProfile() {
        ProfileSection.entries.forEach {
            assertThat(form(it).isValid).isTrue()
            assertThat(form(it).toProfile()).isEqualTo(sampleProfile())
        }
    }

    @Test fun aboutYouNeedsRequiredFieldsAndParsableOptionals() {
        assertThat(form(ProfileSection.ABOUT_YOU).withName("  ").isValid).isFalse()
        assertThat(form(ProfileSection.ABOUT_YOU).withAge("10").isValid).isFalse()
        assertThat(form(ProfileSection.ABOUT_YOU).withWeight("abc").isValid).isFalse()
        assertThat(form(ProfileSection.ABOUT_YOU).withWeight("").isValid).isTrue()
        assertThat(form(ProfileSection.ABOUT_YOU).withWeight("").toProfile().weightKg).isNull()
        assertThat(form(ProfileSection.ABOUT_YOU).withWeight("61,26").toProfile().weightKg).isEqualTo(61.3)
    }

    @Test fun goalsNeedAGoalAndOneToThreeFocusAreas() {
        assertThat(form(ProfileSection.GOALS).toggleGoal(Goal.TONE).isValid).isFalse()
        val full = form(ProfileSection.GOALS).toggleFocus(FocusArea.CORE).toggleFocus(FocusArea.ARMS)
        assertThat(full.toProfile().focusAreas).hasSize(3)
        assertThat(full.toggleFocus(FocusArea.LEGS).toProfile().focusAreas).hasSize(3)
        assertThat(form(ProfileSection.GOALS).toggleFocus(FocusArea.GLUTES).toggleFocus(FocusArea.BACK).isValid).isFalse()
    }

    @Test fun trainingDaysMustBeTwoOrThreeNonAdjacent() {
        assertThat(form(ProfileSection.TRAINING_DAYS).toggleDay(DayOfWeek.TUESDAY).isValid).isFalse()
        assertThat(form(ProfileSection.TRAINING_DAYS).toggleDay(DayOfWeek.FRIDAY).isValid).isTrue()
        val one = form(ProfileSection.TRAINING_DAYS).toggleDay(DayOfWeek.FRIDAY).toggleDay(DayOfWeek.WEDNESDAY)
        assertThat(one.isValid).isFalse()
    }

    @Test fun fourDaysAreStillRefusedInTheProfileForm() {
        assertThat(form(ProfileSection.TRAINING_DAYS).toggleDay(DayOfWeek.SUNDAY).isValid).isFalse()
    }

    @Test fun aUserOnFourDaysMayKeepOrEditAnyValidWeek() {
        val four = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        val f = ProfileEditForm.from(sampleProfile().copy(trainingDays = four), ProfileSection.TRAINING_DAYS)
        assertThat(f.isValid).isTrue()
        assertThat(f.toUiState().wideTrainingDays).isTrue()
        // Five days with one run of three, or back to two days.
        assertThat(f.toggleDay(DayOfWeek.SATURDAY).isValid).isTrue()
        assertThat(f.toggleDay(DayOfWeek.TUESDAY).toggleDay(DayOfWeek.FRIDAY).isValid).isTrue()
        // Never three in a row with four days.
        assertThat(f.toggleDay(DayOfWeek.THURSDAY).toggleDay(DayOfWeek.WEDNESDAY).isValid).isFalse()
        assertThat(form(ProfileSection.TRAINING_DAYS).toUiState().wideTrainingDays).isFalse()
    }

    @Test fun sessionLengthChangesFromSixtyToFortyFive() {
        val f = form(ProfileSection.TRAINING_DAYS)
        assertThat(f.toProfile().sessionMinutes).isEqualTo(60)
        val changed = f.withSessionMinutes(45)
        assertThat(changed.isValid).isTrue()
        assertThat(changed.toProfile().sessionMinutes).isEqualTo(45)
        assertThat(changed.toProfile()).isEqualTo(sampleProfile().copy(sessionMinutes = 45))
    }

    @Test fun sessionLengthOutsideTheChoicesIsIgnored() {
        val f = form(ProfileSection.TRAINING_DAYS)
        assertThat(f.withSessionMinutes(50).toProfile().sessionMinutes).isEqualTo(60)
        assertThat(f.withSessionMinutes(0).toProfile().sessionMinutes).isEqualTo(60)
    }
}
