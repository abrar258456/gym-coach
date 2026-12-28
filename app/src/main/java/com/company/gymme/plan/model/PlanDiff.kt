package com.company.gymme.plan.model

/**
 * Changes of one plan day; [modified] pairs are (old, new) with different sets, reps or rest.
 * [warmupAdded] / [warmupRemoved] are warm-up exercise ids. [home] holds the changes of the day's home variant
 * (null when it does not change); its own [home] is always null. [finisherBefore] / [finisherAfter] are the day's
 * gym-only finisher walk in the old and the new plan, set only when it changes (added, removed or other minutes).
 */
data class DayDiff(
    val dayIndex: Int,
    val added: List<PlanExercise>,
    val removed: List<PlanExercise>,
    val modified: List<Pair<PlanExercise, PlanExercise>>,
    val warmupAdded: List<String> = emptyList(),
    val warmupRemoved: List<String> = emptyList(),
    val home: DayDiff? = null,
    val finisherBefore: PlanExercise? = null,
    val finisherAfter: PlanExercise? = null,
) {
    val isEmpty: Boolean
        get() = added.isEmpty() && removed.isEmpty() && modified.isEmpty() && warmupAdded.isEmpty() &&
            warmupRemoved.isEmpty() && home == null && finisherBefore == finisherAfter
}

/** What a replacement plan changes, shown before the user accepts it (the coach never changes a plan silently). */
object PlanDiff {

    /**
     * Per day index, exercises matched by id; days beyond the shorter plan are all added or all removed. A day
     * without a home variant is done at home as its gym day, so that is what the other plan's home variant is
     * compared to.
     */
    fun between(old: Plan, new: Plan): List<DayDiff> =
        (0 until maxOf(old.days.size, new.days.size)).mapNotNull { i ->
            val oldDay = old.days.getOrNull(i)
            val newDay = new.days.getOrNull(i)
            val gym = variantDiff(i, oldDay?.atGym(), newDay?.atGym())
            // Only when a home variant is involved; a day only one plan has: its home variant is all added or removed.
            val home = when {
                oldDay?.home == null && newDay?.home == null -> null
                oldDay != null && newDay != null -> variantDiff(i, oldDay.atHome(), newDay.atHome())
                else -> variantDiff(i, oldDay?.home, newDay?.home)
            }?.takeUnless { it.isEmpty }
            // The finisher walk is gym-only, so it belongs to the gym diff.
            val finisherChanged = oldDay?.finisher != newDay?.finisher
            gym.copy(
                home = home,
                finisherBefore = oldDay?.finisher.takeIf { finisherChanged },
                finisherAfter = newDay?.finisher.takeIf { finisherChanged },
            ).takeUnless { it.isEmpty }
        }

    private fun PlanDay.atGym() = PlanDayVariant(warmup, exercises)

    private fun PlanDay.atHome(): PlanDayVariant = home ?: atGym()

    private fun variantDiff(dayIndex: Int, old: PlanDayVariant?, new: PlanDayVariant?): DayDiff {
        val before = old?.exercises.orEmpty()
        val after = new?.exercises.orEmpty()
        val beforeById = before.associateBy { it.exerciseId }
        val afterIds = after.map { it.exerciseId }.toSet()
        val warmupBefore = old?.warmup.orEmpty()
        val warmupAfter = new?.warmup.orEmpty()
        return DayDiff(
            dayIndex = dayIndex,
            added = after.filter { it.exerciseId !in beforeById },
            removed = before.filter { it.exerciseId !in afterIds },
            modified = after.mapNotNull { a -> beforeById[a.exerciseId]?.takeIf { it != a }?.let { it to a } },
            warmupAdded = warmupAfter.filter { it !in warmupBefore },
            warmupRemoved = warmupBefore.filter { it !in warmupAfter },
        )
    }
}
