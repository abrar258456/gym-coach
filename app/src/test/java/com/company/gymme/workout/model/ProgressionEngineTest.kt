package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure
import com.company.gymme.plan.model.RepsToken
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProgressionEngineTest {
    private val machine = exercise("m", Equipment.MACHINE, Measure.REPS)
    private val dumbbell = exercise("db", Equipment.DUMBBELL, Measure.REPS)
    private val mat = exercise("crunch", Equipment.MAT, Measure.REPS)
    private val plank = exercise("plank", Equipment.MAT, Measure.DURATION_SEC)
    private val perSide = exercise("clam", Equipment.MAT, Measure.REPS_PER_SIDE)
    private val bike = exercise("bike", Equipment.MACHINE, Measure.DURATION_SEC, warmupOnly = true)

    private fun set(w: Double?, reps: Int?, effort: Effort = Effort.GOOD, dur: Int? = null) = LoggedSet(
        id = "s", sessionId = "x", exerciseId = "e", slot = 0, setNumber = 1,
        weightKg = w, reps = reps, durationSec = dur, effort = effort, loggedAt = 1L,
    )

    private fun past(vararg sets: LoggedSet, ts: Int? = null, tr: RepsToken? = null) = PastSession(sets.toList(), ts, tr)

    private fun hit(w: Double = 20.0, reps: Int = 12) =
        past(*Array(3) { set(w, reps, if (it == 1) Effort.EASY else Effort.GOOD) })

    private fun next(
        e: Exercise,
        inSession: List<LoggedSet> = emptyList(),
        history: List<PastSession> = emptyList(),
        target: RepsToken? = null,
        warmup: Boolean = false,
        bodyweight: Boolean = false,
        max: Int? = null,
        learning: Boolean = false,
        startingKg: Double? = null,
        lighter: Boolean = false,
    ) = ProgressionEngine.next(e, inSession, history, target, null, warmup, bodyweight, max, learning, startingKg, lighter)

    private fun lighterPast(vararg sets: LoggedSet) = PastSession(sets.toList(), null, null, lighterWeek = true)

    @Test
    fun theFinisherWalkNeverProgresses() {
        val walk = exercise("walk", Equipment.MACHINE, Measure.DURATION_SEC, finisherOnly = true)
        val fifteen = RepsToken.Minutes(15)
        // The plan's minutes are the first time; no weight.
        assertThat(next(walk, target = fifteen).input).isEqualTo(SetInput(null, null, 900))
        // An EASY walk keeps its time, and two walks at the top never start longer.
        val easy = next(walk, listOf(set(null, null, Effort.EASY, dur = 900)), target = fifteen)
        assertThat(easy.input).isEqualTo(SetInput(null, null, 900))
        assertThat(easy.reason).isNull()
        val done = past(set(null, null, Effort.EASY, dur = 900), ts = 1, tr = fifteen)
        val again = next(walk, history = listOf(done, done), target = fifteen)
        assertThat(again.input).isEqualTo(SetInput(null, null, 900))
        assertThat(again.reason).isNull()
    }

    @Test
    fun theFinisherWalkStartsWithThePlanMinutesNotLastTime() {
        val walk = exercise("walk", Equipment.MACHINE, Measure.DURATION_SEC, finisherOnly = true)
        // Stage 2 plans 20 minutes; last block's 15-minute walk does not win over the plan.
        val last = past(set(null, null, Effort.GOOD, dur = 900), ts = 1, tr = RepsToken.Minutes(15))
        assertThat(next(walk, history = listOf(last), target = RepsToken.Minutes(20)).input).isEqualTo(SetInput(null, null, 1200))
        // Without a usable target, last time's walk is still the pre-fill.
        assertThat(next(walk, history = listOf(last), target = null).input).isEqualTo(SetInput(null, null, 900))
    }

    @Test
    fun lighterWeekStartsAt65PercentRoundedDownToTheStep() {
        val m = next(machine, history = listOf(past(set(40.0, 10))), lighter = true)
        // 40 x 0.65 = 26 -> 25 on the 2.5 kg grid.
        assertThat(m.input).isEqualTo(SetInput(25.0, 10, null))
        assertThat(m.reason).isEqualTo(ProgressionReason.LIGHTER_WEEK)
        assertThat(m.step).isNull()
        // 13 x 0.65 = 8.45 -> 8 on the 1 kg dumbbell grid.
        assertThat(next(dumbbell, history = listOf(past(set(13.0, 10))), lighter = true).input.weightKg).isEqualTo(8.0)
    }

    @Test
    fun lighterWeekNeverGoesBelowTheMinimumLoadNorAboveTheUsualOne() {
        // 6 x 0.65 = 3.9 -> 2.5, below the 5 kg machine minimum: 5.
        assertThat(next(machine, history = listOf(past(set(6.0, 10))), lighter = true).input.weightKg).isEqualTo(5.0)
        // Already under the minimum: kept, never raised.
        val low = next(machine, history = listOf(past(set(4.0, 10))), lighter = true)
        assertThat(low.input.weightKg).isEqualTo(4.0)
        assertThat(low.reason).isNull()
        assertThat(next(dumbbell, history = listOf(past(set(3.0, 10))), lighter = true).input.weightKg).isEqualTo(2.0)
    }

    @Test
    fun lighterWeekTakes65PercentOfTheUsualStartIncludingAStepUp() {
        // The usual start would be 22.5 (two hits at 20): 22.5 x 0.65 = 14.6 -> 12.5.
        val s = next(machine, history = listOf(hit(), hit()), target = RepsToken.Reps(8, 12, false), lighter = true)
        assertThat(s.input.weightKg).isEqualTo(12.5)
        assertThat(s.reason).isEqualTo(ProgressionReason.LIGHTER_WEEK)
    }

    @Test
    fun lighterWeekOnlyChangesTheFirstWeightedSet() {
        val second = next(machine, listOf(set(25.0, 10)), history = listOf(past(set(40.0, 10))), lighter = true)
        assertThat(second.input.weightKg).isEqualTo(25.0)
        assertThat(second.reason).isNull()
        assertThat(next(mat, history = listOf(past(set(null, 12))), lighter = true).input).isEqualTo(SetInput(null, 12, null))
        assertThat(next(dumbbell, history = listOf(past(set(0.0, 12))), bodyweight = true, lighter = true).input.weightKg)
            .isEqualTo(0.0)
        assertThat(next(machine, history = listOf(past(set(40.0, 10))), warmup = true, lighter = true).input.weightKg)
            .isEqualTo(40.0)
        // A first-time weight from the profile is already cautious: kept.
        val first = next(machine, startingKg = 30.0, lighter = true)
        assertThat(first.input.weightKg).isEqualTo(30.0)
        assertThat(first.reason).isEqualTo(ProgressionReason.STARTING_LOAD)
    }

    @Test
    fun lighterWeekSessionsNeitherSetTheWeightNorCountForTheIncrease() {
        // After the lighter week the usual weight comes back, and the two hits before it still count.
        val after = next(machine, history = listOf(lighterPast(set(25.0, 12, Effort.EASY)), hit(), hit()), target = RepsToken.Reps(8, 12, false))
        assertThat(after.input.weightKg).isEqualTo(22.5)
        assertThat(after.reason).isEqualTo(ProgressionReason.START_HEAVIER)
        // Lighter sessions that hit every target never raise the next start.
        val easyLight = lighterPast(*Array(3) { set(25.0, 12, Effort.EASY) })
        val onlyLight = next(machine, history = listOf(easyLight, easyLight), target = RepsToken.Reps(8, 12, false))
        assertThat(onlyLight.input.weightKg).isEqualTo(25.0)
        assertThat(onlyLight.reason).isNull()
        // In the lighter week, a lighter session's weight is not lightened again.
        val again = next(machine, history = listOf(lighterPast(set(25.0, 10))), lighter = true)
        assertThat(again.input.weightKg).isEqualTo(25.0)
        assertThat(again.reason).isNull()
        // The second lighter session goes back to 65 % of the usual weight, not of the light one.
        val second = next(machine, history = listOf(lighterPast(set(25.0, 10)), past(set(40.0, 10))), lighter = true)
        assertThat(second.input.weightKg).isEqualTo(25.0)
        assertThat(second.reason).isEqualTo(ProgressionReason.LIGHTER_WEEK)
    }

    @Test
    fun machineEasyAddsTwoAndAHalf() {
        val s = next(machine, listOf(set(20.0, 10, Effort.EASY)))
        assertThat(s.input).isEqualTo(SetInput(22.5, 10, null))
        assertThat(s.reason).isEqualTo(ProgressionReason.EASY_STEP)
        assertThat(s.step).isEqualTo(SetInput(2.5, null, null))
    }

    @Test
    fun dumbbellEasyAddsOneCappedAtRack() {
        assertThat(next(dumbbell, listOf(set(10.0, 10, Effort.EASY)), max = 20).input.weightKg).isEqualTo(11.0)
        val atMax = next(dumbbell, listOf(set(20.0, 10, Effort.EASY)), max = 20)
        assertThat(atMax.input.weightKg).isEqualTo(20.0)
        assertThat(atMax.reason).isNull()
        assertThat(next(dumbbell, listOf(set(20.0, 10, Effort.EASY)), max = null).input.weightKg).isEqualTo(21.0)
    }

    @Test
    fun bodyweightDumbbellMoveProgressesReps() {
        val s = next(dumbbell, listOf(set(0.0, 10, Effort.EASY)), bodyweight = true)
        assertThat(s.input).isEqualTo(SetInput(0.0, 11, null))
        assertThat(s.step).isEqualTo(SetInput(null, 1, null))
    }

    @Test
    fun matRepsDurationAndPerSideProgress() {
        assertThat(next(mat, listOf(set(null, 12, Effort.EASY))).input).isEqualTo(SetInput(null, 13, null))
        val d = next(plank, listOf(set(null, null, Effort.EASY, dur = 30)))
        assertThat(d.input).isEqualTo(SetInput(null, null, 35))
        assertThat(d.step).isEqualTo(SetInput(null, null, 5))
        assertThat(next(perSide, listOf(set(null, 15, Effort.EASY))).input.reps).isEqualTo(16)
    }

    @Test
    fun capsHold() {
        assertThat(next(machine, listOf(set(300.0, 10, Effort.EASY))).input.weightKg).isEqualTo(300.0)
        assertThat(next(mat, listOf(set(null, 100, Effort.EASY))).input.reps).isEqualTo(100)
        assertThat(next(plank, listOf(set(null, null, Effort.EASY, dur = 3600))).input.durationSec).isEqualTo(3600)
        assertThat(next(machine, listOf(set(299.0, 10, Effort.EASY))).input.weightKg).isEqualTo(300.0)
    }

    @Test
    fun goodAndHardKeep() {
        for (ef in listOf(Effort.GOOD, Effort.HARD)) {
            val s = next(machine, listOf(set(20.0, 10, ef)))
            assertThat(s.input).isEqualTo(SetInput(20.0, 10, null))
            assertThat(s.reason).isNull()
            assertThat(s.step).isNull()
        }
    }

    @Test
    fun warmupNeverProgresses() {
        assertThat(next(machine, listOf(set(20.0, 10, Effort.EASY)), warmup = true).input.weightKg).isEqualTo(20.0)
        assertThat(next(bike, listOf(set(null, null, Effort.EASY, dur = 300))).input.durationSec).isEqualTo(300)
    }

    @Test
    fun firstSetUsesPreviousFirstSetNotItsEasyLast() {
        val h = past(set(20.0, 10), set(20.0, 10), set(22.5, 10, Effort.EASY))
        val s = next(machine, history = listOf(h))
        assertThat(s.input).isEqualTo(SetInput(20.0, 10, null))
        assertThat(s.reason).isNull()
    }

    @Test
    fun startHeavierWhenTwoSessionsHit() {
        val s = next(machine, history = listOf(hit(), hit()))
        assertThat(s.input).isEqualTo(SetInput(22.5, 8, null))
        assertThat(s.reason).isEqualTo(ProgressionReason.START_HEAVIER)
        assertThat(s.step).isEqualTo(SetInput(2.5, null, null))
    }

    @Test
    fun startHeavierResetsRepsToTheBottomOfTheTarget() {
        val t = RepsToken.Reps(10, 12, false)
        val s = next(machine, history = listOf(hit(), hit()), target = t)
        assertThat(s.input).isEqualTo(SetInput(22.5, 10, null))
    }

    @Test
    fun startHeavierKeepsRepStepForNoWeightMoves() {
        val h = past(*Array(3) { set(null, 12) })
        assertThat(next(mat, history = listOf(h, h)).input).isEqualTo(SetInput(null, 13, null))
    }

    @Test
    fun noStartHeavierAfterAStepUp() {
        // Hit at 20, then hit at 22.5: the load changed, so no new step.
        assertThat(next(machine, history = listOf(hit(22.5), hit(20.0))).reason).isNull()
        assertThat(next(machine, history = listOf(hit(22.5), hit(22.5))).input.weightKg).isEqualTo(25.0)
        // Reps for a no-weight move and seconds for a duration move.
        val r12 = past(*Array(3) { set(null, 12) })
        val r13 = past(*Array(3) { set(null, 13) })
        assertThat(next(mat, history = listOf(r13, r12)).reason).isNull()
        val d30 = past(*Array(3) { set(null, null, dur = 30) })
        val d35 = past(*Array(3) { set(null, null, dur = 35) })
        assertThat(next(plank, history = listOf(d35, d30)).reason).isNull()
        assertThat(next(plank, history = listOf(d35, d35)).reason).isEqualTo(ProgressionReason.START_HEAVIER)
    }

    @Test
    fun warmupWithTwoHitSessionsDoesNotStartHeavier() {
        val s = next(machine, history = listOf(hit(), hit()), warmup = true)
        assertThat(s.input).isEqualTo(SetInput(20.0, 12, null))
        assertThat(s.reason).isNull()
    }

    @Test
    fun startHeavierAtTheRackMaxStaysWithoutReason() {
        val s = next(dumbbell, history = listOf(hit(20.0), hit(20.0)), max = 20)
        assertThat(s.input).isEqualTo(SetInput(20.0, 12, null))
        assertThat(s.reason).isNull()
    }

    @Test
    fun painLastSetKeepsTheNumbers() {
        val s = next(machine, listOf(set(20.0, 10, Effort.PAIN)))
        assertThat(s.input).isEqualTo(SetInput(20.0, 10, null))
        assertThat(s.reason).isNull()
    }

    @Test
    fun learningCapIsRelativeToLastSessionsFirstSet() {
        // Start-heavier gave +2.5 (22.5); an EASY there stays at 22.5, never more than +2.5 above last time.
        val hist = listOf(past(set(20.0, 10)))
        val s = next(machine, listOf(set(22.5, 8, Effort.EASY)), hist, learning = true)
        assertThat(s.input.weightKg).isEqualTo(22.5)
        assertThat(s.reason).isEqualTo(ProgressionReason.LEARNING_CAP)
    }

    @Test
    fun learningCapNeverLowersAWeightTheUserChose() {
        val hist = listOf(past(set(20.0, 10)))
        val s = next(machine, listOf(set(40.0, 8, Effort.GOOD)), hist, learning = true)
        assertThat(s.input.weightKg).isEqualTo(40.0)
        assertThat(s.reason).isNull()
    }

    @Test
    fun learningCapStaysOnTheDumbbellGrid() {
        val hist = listOf(past(set(10.0, 10)))
        val s = next(dumbbell, listOf(set(10.0, 10, Effort.EASY), set(11.0, 10, Effort.EASY), set(12.0, 10, Effort.EASY)), hist, learning = true)
        assertThat(s.input.weightKg).isEqualTo(12.0)
    }

    @Test
    fun noStartHeavierWhenNotAllHit() {
        val withHard = past(set(20.0, 12), set(20.0, 12, Effort.HARD), set(20.0, 12))
        val twoSets = past(set(20.0, 12), set(20.0, 12))
        val short = past(set(20.0, 12), set(20.0, 12), set(20.0, 11))
        assertThat(next(machine, history = listOf(hit(), withHard)).reason).isNull()
        assertThat(next(machine, history = listOf(twoSets, hit())).reason).isNull()
        assertThat(next(machine, history = listOf(hit(), short)).reason).isNull()
        assertThat(next(machine, history = listOf(hit())).reason).isNull()
    }

    @Test
    fun startHeavierOnlyOnFirstSet() {
        val s = next(machine, inSession = listOf(set(22.5, 12)), history = listOf(hit(), hit()))
        assertThat(s.reason).isNull()
        assertThat(s.input.weightKg).isEqualTo(22.5)
    }

    @Test
    fun ownTargetsDecideHit() {
        val t = RepsToken.Reps(6, 8, false)
        val eights = past(*Array(3) { set(20.0, 8) }, ts = 3, tr = t)
        assertThat(next(machine, history = listOf(eights, eights)).reason).isEqualTo(ProgressionReason.START_HEAVIER)
        val twoSetTarget = past(set(20.0, 8), set(20.0, 8), ts = 2, tr = t)
        assertThat(next(machine, history = listOf(twoSetTarget, twoSetTarget)).reason)
            .isEqualTo(ProgressionReason.START_HEAVIER)
    }

    @Test
    fun durationTargetTopIsUsed() {
        val t = RepsToken.Seconds(20, 30, false)
        val ok = past(*Array(3) { set(null, null, dur = 30) }, tr = t)
        val s = next(plank, history = listOf(ok, ok))
        assertThat(s.reason).isEqualTo(ProgressionReason.START_HEAVIER)
        assertThat(s.input.durationSec).isEqualTo(35)
        val low = past(*Array(3) { set(null, null, dur = 25) }, tr = t)
        assertThat(next(plank, history = listOf(low, ok)).reason).isNull()
    }

    @Test
    fun freeWorkoutDefaultsAndMismatchedTarget() {
        assertThat(next(machine).input).isEqualTo(SetInput(null, 10, null))
        assertThat(next(machine, target = RepsToken.Reps(8, 12, false)).input.reps).isEqualTo(8)
        assertThat(next(plank, target = RepsToken.Seconds(20, 30, false)).input.durationSec).isEqualTo(20)
        // A mismatched past target counts as no target: default 3 x 8-12.
        val odd = past(*Array(3) { set(20.0, 12) }, tr = RepsToken.Seconds(20, 30, false))
        assertThat(next(machine, history = listOf(odd, odd)).reason).isEqualTo(ProgressionReason.START_HEAVIER)
    }

    @Test
    fun learningPhaseCapsEasyChain() {
        val first = set(20.0, 10, Effort.EASY)
        val a = next(machine, listOf(first), learning = true)
        assertThat(a.input.weightKg).isEqualTo(22.5)
        assertThat(a.reason).isEqualTo(ProgressionReason.EASY_STEP)
        val b = next(machine, listOf(first, set(22.5, 10, Effort.EASY)), learning = true)
        assertThat(b.input.weightKg).isEqualTo(22.5)
        assertThat(b.reason).isEqualTo(ProgressionReason.LEARNING_CAP)
        assertThat(b.step).isNull()
    }

    @Test
    fun learningCapPartialStep() {
        val s = next(machine, listOf(set(20.0, 10), set(21.0, 10, Effort.EASY)), learning = true)
        assertThat(s.input.weightKg).isEqualTo(22.5)
        assertThat(s.reason).isEqualTo(ProgressionReason.LEARNING_CAP)
        assertThat(s.step).isEqualTo(SetInput(1.5, null, null))
    }

    @Test
    fun learningPhaseStartHeavierStillApplies() {
        val s = next(machine, history = listOf(hit(), hit()), learning = true)
        assertThat(s.input.weightKg).isEqualTo(22.5)
        assertThat(s.reason).isEqualTo(ProgressionReason.START_HEAVIER)
    }

    @Test
    fun emptyPastSessionIsNoReference() {
        val empty = PastSession(emptyList(), 3, null)
        assertThat(next(machine, history = listOf(empty)).input).isEqualTo(SetInput(null, 10, null))
        val s = next(machine, history = listOf(empty, empty))
        assertThat(s.input).isEqualTo(SetInput(null, 10, null))
        assertThat(s.reason).isNull()
        // Even a zero-set target does not make an empty session count as hit.
        val zero = PastSession(emptyList(), 0, null)
        assertThat(next(machine, history = listOf(hit(), zero)).reason).isNull()
    }

    @Test
    fun inSessionWinsOverHistory() {
        assertThat(next(machine, listOf(set(25.0, 8)), listOf(past(set(20.0, 10)))).input).isEqualTo(SetInput(25.0, 8, null))
    }

    @Test
    fun historyFromOtherShapeIgnoresMissingFields() {
        assertThat(next(plank, history = listOf(past(set(null, 10)))).input).isEqualTo(SetInput(null, null, 30))
    }

    @Test
    fun targetLowerBoundWithoutHistoryAndHistoryWins() {
        assertThat(next(bike, target = RepsToken.Minutes(5)).input).isEqualTo(SetInput(null, null, 300))
        assertThat(next(machine, history = listOf(past(set(20.0, 10))), target = RepsToken.Reps(8, 12, false)).input)
            .isEqualTo(SetInput(20.0, 10, null))
        assertThat(next(machine, target = RepsToken.Seconds(20, 30, false)).input).isEqualTo(SetInput(null, 10, null))
    }

    @Test
    fun bodyweightDumbbellMoveStartsAtZeroKilograms() {
        val lunge = exercise("reverse_lunge", Equipment.DUMBBELL, Measure.REPS_PER_SIDE)
        assertThat(next(lunge, bodyweight = true).input).isEqualTo(SetInput(0.0, 10, null))
        assertThat(next(lunge, bodyweight = false).input).isEqualTo(SetInput(null, 10, null))
        assertThat(next(lunge, history = listOf(past(set(4.0, 12))), bodyweight = true).input)
            .isEqualTo(SetInput(4.0, 12, null))
    }

    @Test
    fun startingLoadUsedWithoutHistory() {
        val s = next(machine, target = RepsToken.Reps(8, 12, false), startingKg = 17.5, learning = true)
        assertThat(s.input).isEqualTo(SetInput(17.5, 8, null))
        assertThat(s.reason).isEqualTo(ProgressionReason.STARTING_LOAD)
        assertThat(s.step).isNull()
    }

    @Test
    fun startingLoadIgnoredWithHistoryOrInSession() {
        val past = next(machine, history = listOf(past(set(20.0, 10))), startingKg = 17.5)
        assertThat(past.input).isEqualTo(SetInput(20.0, 10, null))
        assertThat(past.reason).isNull()
        val now = next(machine, listOf(set(25.0, 10)), startingKg = 17.5)
        assertThat(now.input.weightKg).isEqualTo(25.0)
        assertThat(now.reason).isNull()
    }

    @Test
    fun startingLoadIgnoredInBodyweightModeAndWithoutWeight() {
        val lunge = exercise("reverse_lunge", Equipment.DUMBBELL, Measure.REPS_PER_SIDE)
        val bw = next(lunge, bodyweight = true, startingKg = 3.0)
        assertThat(bw.input).isEqualTo(SetInput(0.0, 10, null))
        assertThat(bw.reason).isNull()
        val m = next(mat, startingKg = 5.0)
        assertThat(m.input).isEqualTo(SetInput(null, 10, null))
        assertThat(m.reason).isNull()
    }
}
