package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile

/**
 * Builds a starter plan from the templates, on device, tuned to the whole profile and using the
 * confirmed machines, for a stage of the guided progression.
 */
object PlanBuilder {

    /** Used when fewer than 2 of the template's activation moves suit the user. */
    private val ACTIVATION_FALLBACKS = listOf("dead_bug", "glute_bridge")
    private const val ACTIVATION_COUNT = 2
    private const val MIN_SETS_PER_EXERCISE = 2
    private val MACHINE_OR_CABLE = setOf(Equipment.MACHINE, Equipment.CABLE)
    private val PULL_MUSCLES = setOf(Muscle.UPPER_BACK, Muscle.LATS)

    /** Equipment of a loaded main lift: only these take the phase's reps, sets and rest. */
    private val LOADED = setOf(Equipment.MACHINE, Equipment.CABLE, Equipment.DUMBBELL)

    /** Minutes of the finisher walk: [FINISHER_FIRST_MINUTES] at stage 1 (and always from 65), then [FINISHER_MINUTES]. */
    const val FINISHER_FIRST_MINUTES = 15
    const val FINISHER_MINUTES = 20

    /** A picked slot: its index in the template day, whether trimming may drop it ([optional]), and the exercise. */
    private data class Pick(val slotIndex: Int, val optional: Boolean, val exercise: Exercise, val item: PlanExercise)

    /**
     * The plan for [profile] at [stage]: the gym days with [machineIds], each with its home variant
     * ([homeVariants]) and, for the fat-loss goal, the finisher walk ([finisher]). [onHomeFallback] gets the
     * errors when the home days had to fall back to the floor.
     * @throws IllegalStateException if the templates cannot serve this profile (a template bug).
     */
    fun build(
        profile: Profile,
        library: List<Exercise>,
        templates: TemplatesFile,
        id: String,
        now: Long,
        machineIds: Set<String>,
        stage: Int = 1,
        onHomeFallback: (errors: List<String>) -> Unit = {},
    ): Plan {
        val archetype = PlanRules.archetypeFor(profile.focusAreas)
        val names = DayNames.numbered(templateDays(profile, templates, stage).map { it.name })
        val gym = buildDays(profile, library, templates, machineIds, Place.GYM, stage)
        val home = homeVariants(profile, library, templates, stage, onHomeFallback)
        val finisher = finisher(profile, library, stage)
        val days = gym.mapIndexed { index, variant ->
            PlanDay(name = names[index], warmup = variant.warmup, exercises = variant.exercises, home = home[index], finisher = finisher)
        }
        return Plan(
            id = id,
            uid = profile.uid,
            blockNumber = 1,
            startDate = null,
            endDate = null,
            status = PlanStatus.PROPOSED,
            source = PlanSource.TEMPLATE,
            archetype = archetype,
            inputsSignature = PlanRules.signature(profile, machineIds),
            days = days,
            coachNote = null,
            coachNoteKey = archetype.name,
            createdAt = now,
            updatedAt = now,
            stage = stage,
        )
    }

    /**
     * The finisher walk of every gym day: only with the LOSE_FAT goal and when the walk suits
     * [profile] at the gym (knee pain rules it out); [FINISHER_FIRST_MINUTES] at stage 1 and from 65, else
     * [FINISHER_MINUTES]. Not counted in the session length.
     */
    fun finisher(profile: Profile, library: List<Exercise>, stage: Int): PlanExercise? {
        if (Goal.LOSE_FAT !in profile.goals) return null
        val walk = library.firstOrNull { it.finisherOnly && PlanRules.suits(it, profile, emptySet(), Place.GYM) } ?: return null
        return PlanExercise(walk.id, sets = 1, reps = "${finisherMinutes(profile, stage)}min", restSec = 0)
    }

    /** The finisher walk's minutes for [profile] at [stage]: 15 at stage 1 and from 65, else 20. */
    fun finisherMinutes(profile: Profile, stage: Int): Int =
        if (stage == 1 || PlanTuning.of(profile).age == AgeBand.FROM_65) FINISHER_FIRST_MINUTES else FINISHER_MINUTES

    /**
     * The template days of [profile]'s plan at [stage] ([TemplatesFile.select]), one per training day.
     * @throws IllegalStateException if the archetype has no template.
     */
    fun templateDays(profile: Profile, templates: TemplatesFile, stage: Int): List<TemplateDay> =
        template(profile, templates, stage).daysFor(profile.trainingDays.size)

    private fun template(profile: Profile, templates: TemplatesFile, stage: Int): Template {
        val archetype = PlanRules.archetypeFor(profile.focusAreas)
        return templates.select(archetype, profile.trainingDays.size, stage) ?: error("no ${archetype.name} template")
    }

    /**
     * The home version of every template day: the same slots, tuning and trimming with the
     * home equipment and no machines. When they break a [PlanValidator] rule, [onFallback] gets the errors and
     * the floor-only version (no dumbbells, bench or bands) is returned instead; never throws for that.
     * @throws IllegalStateException if the templates cannot serve this profile (a template bug).
     */
    fun homeVariants(
        profile: Profile,
        library: List<Exercise>,
        templates: TemplatesFile,
        stage: Int = 1,
        onFallback: (errors: List<String>) -> Unit = {},
    ): List<PlanDayVariant> {
        val archetype = PlanRules.archetypeFor(profile.focusAreas)
        val home = buildDays(profile, library, templates, emptySet(), Place.HOME, stage)
        val errors = PlanValidator.validateHome(home, archetype, profile, library, templates, stage)
        if (errors.isEmpty()) return home
        onFallback(errors)
        return buildDays(profile.copy(homeEquipment = null), library, templates, emptySet(), Place.HOME, stage)
    }

    /** The template days for [profile] at [place] and [stage], with that place's equipment and [machineIds]. */
    private fun buildDays(
        profile: Profile,
        library: List<Exercise>,
        templates: TemplatesFile,
        machineIds: Set<String>,
        place: Place,
        stage: Int,
    ): List<PlanDayVariant> {
        val archetype = PlanRules.archetypeFor(profile.focusAreas)
        val template = template(profile, templates, stage)
        val byId = library.associateBy { it.id }
        val tuning = PlanTuning.of(profile)
        val phase = Phase.of(stage)
        val hasDumbbells = PlanRules.equipmentAt(profile, place)?.dumbbellsMaxKg != null
        fun suits(exerciseId: String) = byId[exerciseId]?.let { PlanRules.suits(it, profile, machineIds, place) } == true
        fun mixErrors(picks: List<Pick>) = PlanRules.mixErrors(picks.map { it.exercise }, archetype, hasDumbbells)

        val cardio = template.warmupCardio.firstOrNull(::suits) ?: error("no warm-up cardio fits")
        val activation = (template.warmupActivation + ACTIVATION_FALLBACKS).distinct().filter(::suits)
            .take(ACTIVATION_COUNT)
        val warmup = listOf(cardio) + activation

        /**
         * The planned item for [slot] with [exercise]: the phase's main lift for a main slot that picked a loaded
         * exercise (machine, cable, dumbbell), else today's tuning (a body-weight or mat fallback keeps it).
         */
        fun item(slot: Slot, exercise: Exercise): PlanExercise {
            val reps = RepsTokens.forMeasure(slot.reps, exercise.measure)
            if (!slot.main || exercise.equipment !in LOADED) return PlanExercise(exercise.id, slot.sets, tuning.reps(reps), tuning.rest(slot.restSec))
            val lift = tuning.mainLift(phase, slot.restSec)
            val mainReps = if (RepsTokens.parse(reps) is RepsToken.Reps) RepsTokens.forMeasure(lift.reps, exercise.measure) else reps
            return PlanExercise(exercise.id, lift.sets ?: slot.sets, mainReps, lift.restSec)
        }

        /**
         * One pass over the day's slots, each from its candidate list for the stage ([Slot.candidatesAt]) and then,
         * when nothing there fits, its base list; slots in [noMachineSlots] skip MACHINE/CABLE candidates (an
         * optional one is then dropped if nothing else fits; a required or main one keeps its machine rather than
         * fail or lose the day's main lift).
         */
        fun pickDay(templateDay: TemplateDay, noMachineSlots: Set<Int>): List<Pick> {
            val used = mutableSetOf<String>()
            return templateDay.slots.mapIndexedNotNull { index, slot ->
                val fitting = listOf(slot.candidatesAt(stage), slot.candidates).distinct()
                    .map { list -> ordered(list, tuning).filter { it !in used && suits(it) } }
                val pick = if (index in noMachineSlots) {
                    fitting.firstNotNullOfOrNull { list -> list.firstOrNull { byId.getValue(it).equipment !in MACHINE_OR_CABLE } }
                        ?: fitting.firstNotNullOfOrNull { it.firstOrNull() }?.takeUnless { slot.optional && !slot.main }
                } else {
                    fitting.firstNotNullOfOrNull { it.firstOrNull() }
                }
                if (pick == null) {
                    check(slot.optional) { "${templateDay.name}: no candidate fits required slot ${slot.candidates}" }
                    return@mapIndexedNotNull null
                }
                used += pick
                val exercise = byId.getValue(pick)
                // A main lift is never dropped by trimming, even from an optional slot (its sets can still go).
                Pick(index, slot.optional && !slot.main, exercise, item(slot, exercise))
            }
        }

        /**
         * Mix rules: while the day breaks one, the last slot that picked a machine or cable falls back to its
         * other candidates and the day is picked again. Without any machine the day is today's template day.
         */
        fun mixSafeDay(templateDay: TemplateDay): List<Pick> {
            val noMachineSlots = mutableSetOf<Int>()
            while (true) {
                val picks = pickDay(templateDay, noMachineSlots)
                if (mixErrors(picks).isEmpty()) return picks
                val last = picks.lastOrNull { it.slotIndex !in noMachineSlots && it.exercise.equipment in MACHINE_OR_CABLE }
                    ?: return picks
                noMachineSlots += last.slotIndex
            }
        }

        val week = template.daysFor(profile.trainingDays.size).map { mixSafeDay(it).toMutableList() }
        val priority = PlanRules.priorityAreas(archetype)

        /** (priority area, other area) pairs where the priority area gets fewer weekly sets: the validator's rule. */
        fun priorityGaps(): Set<Pair<FocusArea, FocusArea>> {
            val weekly = FocusArea.entries.associateWith { 0 }.toMutableMap()
            week.flatten().forEach { pick -> pick.exercise.areas().forEach { weekly[it] = weekly.getValue(it) + pick.item.sets } }
            return priority.flatMap { p ->
                FocusArea.entries.filter { it !in priority && weekly.getValue(p) < weekly.getValue(it) }.map { p to it }
            }.toSet()
        }

        /** Applies [change] to [items] unless it opens a new priority gap; returns whether it was kept. */
        fun tryChange(items: MutableList<Pick>, change: (MutableList<Pick>) -> Unit): Boolean {
            val before = items.toList()
            val gaps = priorityGaps()
            change(items)
            if (gaps.containsAll(priorityGaps())) return true
            items.clear()
            items += before
            return false
        }

        /**
         * Length and age cap, one step at a time: (1) drop the last optional exercise without a priority area
         * that keeps the mix rules and the day's minimum sets, never the day's last pull (upper back or lats);
         * else (2) take one set off the exercise with the most sets (ties: the last one; with [priorityLast],
         * exercises without a priority area before those with one), never below
         * [MIN_SETS_PER_EXERCISE] or [PlanRules.MIN_SETS_PER_DAY]; else (3) drop the last optional exercise with
         * a priority area, on the same terms. A step that would give a priority area fewer weekly sets than
         * another area is skipped. A day still long when nothing can go is kept.
         */
        fun trim(items: MutableList<Pick>, priorityLast: Boolean) {
            fun sets(list: List<Pick>) = list.sumOf { it.item.sets }
            fun minutes() = PlanEstimate.minutes(PlanDay(name = "", warmup = warmup, exercises = items.map { it.item }), byId)
            fun drop(priorityArea: Boolean): Boolean = items.indices.reversed().any { i ->
                val pick = items[i]
                val rest = items.filterIndexed { j, _ -> j != i }
                // The day's last pull stays (its sets can still go): pressing without pulling strains shoulders.
                val lastPull = pick.exercise.isPull() && rest.none { it.exercise.isPull() }
                pick.optional && pick.exercise.areas().any { it in priority } == priorityArea && !lastPull &&
                    sets(rest) >= PlanRules.MIN_SETS_PER_DAY && mixErrors(rest).isEmpty() &&
                    tryChange(items) { it.removeAt(i) }
            }
            fun reduce(): Boolean {
                if (sets(items) <= PlanRules.MIN_SETS_PER_DAY) return false
                // With [priorityLast], exercises without a priority area go first, so the priority sets stay for
                // the days that need them.
                val order = items.indices.sortedWith(
                    compareBy<Int> { priorityLast && items[it].exercise.areas().any { a -> a in priority } }
                        .thenByDescending { items[it].item.sets }.thenByDescending { it },
                )
                return order.any { i ->
                    val item = items[i].item
                    item.sets > MIN_SETS_PER_EXERCISE &&
                        tryChange(items) { it[i] = it[i].copy(item = item.copy(sets = item.sets - 1)) }
                }
            }
            while (minutes() > tuning.sessionMinutes || sets(items) > tuning.age.maxSetsPerDay) {
                if (!drop(priorityArea = false) && !reduce() && !drop(priorityArea = true)) break
            }
        }

        /**
         * How far the priority areas that get any sets fall behind the other areas, in weekly sets (0: the
         * validator's priority rule holds for them). An area with no sets at all is left out: nothing in the
         * plan can feed it, and the validator only judges areas the user can train.
         */
        fun deficit(): Int {
            val weekly = FocusArea.entries.associateWith { 0 }.toMutableMap()
            week.flatten().forEach { pick -> pick.exercise.areas().forEach { weekly[it] = weekly.getValue(it) + pick.item.sets } }
            return priority.filter { weekly.getValue(it) > 0 }.sumOf { p ->
                FocusArea.entries.filter { it !in priority }.sumOf { maxOf(0, weekly.getValue(it) - weekly.getValue(p)) }
            }
        }

        /**
         * Priority balance (splits): while a priority area that gets sets is behind another area, (1) drop
         * the last optional exercise without a priority area, or else (2) take one set off the exercise without a
         * priority area with the most sets, on the trim's terms (mix rules, the day's last pull, minimum sets),
         * keeping a step only when it shrinks [deficit]. A plan that already keeps the rule is never changed.
         */
        fun balance() {
            fun sets(list: List<Pick>) = list.sumOf { it.item.sets }
            fun Pick.feedsPriority() = exercise.areas().any { it in priority }
            fun keep(items: MutableList<Pick>, change: (MutableList<Pick>) -> Unit): Boolean {
                val before = items.toList()
                val deficit = deficit()
                change(items)
                if (deficit() < deficit) return true
                items.clear()
                items += before
                return false
            }
            fun dropOne(): Boolean = week.any { items ->
                items.indices.reversed().any { i ->
                    val pick = items[i]
                    val rest = items.filterIndexed { j, _ -> j != i }
                    val lastPull = pick.exercise.isPull() && rest.none { it.exercise.isPull() }
                    pick.optional && !pick.feedsPriority() && !lastPull && sets(rest) >= PlanRules.MIN_SETS_PER_DAY &&
                        mixErrors(rest).isEmpty() && keep(items) { it.removeAt(i) }
                }
            }
            fun reduceOne(): Boolean = week.any { items ->
                sets(items) > PlanRules.MIN_SETS_PER_DAY &&
                    items.indices.sortedByDescending { items[it].item.sets }.any { i ->
                        val item = items[i].item
                        !items[i].feedsPriority() && item.sets > MIN_SETS_PER_EXERCISE &&
                            keep(items) { it[i] = it[i].copy(item = item.copy(sets = item.sets - 1)) }
                    }
            }
            while (deficit() > 0) {
                if (!dropOne() && !reduceOne()) break
            }
        }

        balance()
        // A week the first trim leaves over the age's set cap (an earlier day took the priority sets a later
        // day needed to go) is trimmed again from the start, keeping priority sets for last.
        val untrimmed = week.map { it.toList() }
        week.forEach { trim(it, priorityLast = false) }
        if (week.any { day -> day.sumOf { it.item.sets } > tuning.age.maxSetsPerDay }) {
            week.forEachIndexed { i, day -> day.clear(); day += untrimmed[i] }
            week.forEach { trim(it, priorityLast = true) }
        }
        return week.map { picks -> PlanDayVariant(warmup = warmup, exercises = picks.map { it.item }) }
    }

    /**
     * [build], checked by [PlanValidator]. When the plan with [machineIds] breaks a rule (some partial machine
     * sets make an area usable that the slots cannot feed enough), the plan without machines is used instead:
     * [onFallback] gets the errors, and the plan keeps the real signature, so it is not out of date at once.
     * @throws IllegalStateException if no valid plan can be built (a template bug).
     */
    fun buildValid(
        profile: Profile,
        library: List<Exercise>,
        templates: TemplatesFile,
        id: String,
        now: Long,
        machineIds: Set<String>,
        stage: Int = 1,
        onHomeFallback: (errors: List<String>) -> Unit = {},
        onFallback: (errors: List<String>) -> Unit = {},
    ): Plan {
        val plan = build(profile, library, templates, id, now, machineIds, stage, onHomeFallback)
        val errors = PlanValidator.validate(plan, profile, machineIds, library, templates)
        if (errors.isEmpty()) return plan
        check(machineIds.isNotEmpty()) { "Starter plan is invalid: ${errors.joinToString("; ")}" }
        onFallback(errors)
        val fallback = build(profile, library, templates, id, now, emptySet(), stage)
            .copy(inputsSignature = PlanRules.signature(profile, machineIds))
        val fallbackErrors = PlanValidator.validate(fallback, profile, emptySet(), library, templates)
        check(fallbackErrors.isEmpty()) { "Starter plan is invalid: ${fallbackErrors.joinToString("; ")}" }
        return fallback
    }

    /** A pull: upper back or lats among the primary muscles. */
    private fun Exercise.isPull(): Boolean = primaryMuscles.any { it in PULL_MUSCLES }

    /** Focus areas of the primary muscles, each counted once (as [PlanValidator] counts them). */
    private fun Exercise.areas(): Set<FocusArea> = primaryMuscles.map { it.focusArea }.toSet()

    /** [candidates] in template order; at BMI 30+ the knee-heavy moves go last (stable). */
    private fun ordered(candidates: List<String>, tuning: PlanTuning): List<String> =
        if (tuning.build == BuildClass.BMI_30_PLUS) candidates.sortedBy { it in PlanTuning.KNEE_HEAVY } else candidates
}
