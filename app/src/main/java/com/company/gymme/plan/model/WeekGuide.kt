package com.company.gymme.plan.model

import java.time.LocalDate

/** How a week changes the sets of a planned session; it only ever lowers them. */
enum class WeekDose {
    NORMAL,

    /** The learning week: every working exercise has 2 sets. */
    LEARNING,

    /** The lighter week: one set less (at least 1) and a lighter first set (see the progression engine). */
    LIGHTER,
    ;

    /** This week's sets of an exercise planned with [planned] sets. */
    fun sets(planned: Int): Int = when (this) {
        NORMAL -> planned
        LEARNING -> minOf(planned, LEARNING_SETS)
        LIGHTER -> maxOf(1, planned - 1)
    }

    /** This week's version of a day's working [exercises]; warm-up moves and the finisher are never dosed. */
    fun applyTo(exercises: List<PlanExercise>): List<PlanExercise> =
        if (this == NORMAL) exercises else exercises.map { it.copy(sets = sets(it.sets)) }

    private companion object {
        const val LEARNING_SETS = 2
    }
}

/** The note of a week: the user's first block (stage 1) weeks 1–4, any later block weeks 1–4, and the lighter week. */
enum class WeekNote { FIRST_1, FIRST_2, FIRST_3, FIRST_4, LATER_1, LATER_2, LATER_3, LATER_4, LIGHTER }

/**
 * The guidance of one week of a block: a [note] shown in Programme and a [dose] applied when a planned session
 * starts. The stored plan never changes.
 */
data class WeekGuide(val note: WeekNote, val dose: WeekDose) {
    companion object {
        /** A plan started within this many days of the user's first plan belongs to their first block. */
        const val FIRST_BLOCK_DAYS = 7L
        private const val LIGHTER_FROM_STAGE = 3

        /**
         * The guide of week [weekInBlock] (1–4) of a block at [stage]; null outside the 4 weeks. Only the user's
         * [firstBlock] at stage 1 has the learning week (week 1); week 4 is lighter from stage 3.
         */
        fun of(stage: Int, weekInBlock: Int, firstBlock: Boolean = stage == 1): WeekGuide? {
            require(stage >= 1) { "Stage must be at least 1, was $stage" }
            if (weekInBlock !in 1..NextBlock.WEEKS) return null
            val week = weekInBlock - 1
            return when {
                stage == 1 && firstBlock ->
                    WeekGuide(WeekNote.entries[WeekNote.FIRST_1.ordinal + week], if (week == 0) WeekDose.LEARNING else WeekDose.NORMAL)
                stage >= LIGHTER_FROM_STAGE && weekInBlock == NextBlock.WEEKS -> WeekGuide(WeekNote.LIGHTER, WeekDose.LIGHTER)
                else -> WeekGuide(WeekNote.entries[WeekNote.LATER_1.ordinal + week], WeekDose.NORMAL)
            }
        }

        /**
         * Whether [plan] is the user's first block: it started within [FIRST_BLOCK_DAYS] of [firstPlanStart] (the
         * earliest start of the user's plans; null when none is stored yet), so a gym plan replacing the starter
         * plan in the first days still counts. A plan without dates never does.
         */
        fun isFirstBlock(plan: Plan, firstPlanStart: LocalDate?): Boolean {
            val start = plan.startDate ?: return false
            val first = firstPlanStart?.let { minOf(it, start) } ?: start
            return start < first.plusDays(FIRST_BLOCK_DAYS)
        }

        /**
         * The guide of [plan] on [today]; null before its start, without dates, and once the block is over (the
         * block-over card stands instead and no dose applies).
         */
        fun forPlan(plan: Plan, today: LocalDate, firstPlanStart: LocalDate?): WeekGuide? {
            if (NextBlock.isOver(plan, today)) return null
            val (week, _) = PlanEstimate.blockWeek(plan.startDate, plan.endDate, today) ?: return null
            return of(plan.stage, week, isFirstBlock(plan, firstPlanStart))
        }

        /** Whether [date] is in [plan]'s lighter week (it does not depend on the first block). */
        fun isLighter(plan: Plan, date: LocalDate): Boolean = forPlan(plan, date, null)?.dose == WeekDose.LIGHTER
    }
}
