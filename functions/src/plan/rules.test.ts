import assert from "node:assert/strict";
import { test } from "node:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { AvailableEquipment, Exercise, PlanInputs } from "./library";
import { KNEE_HEAVY, archetypeFor, areasOf, isAvailable, planTuning, priorityAreas, suits } from "./rules";

const library = (JSON.parse(readFileSync(join(__dirname, "../../../library/exercises.json"), "utf8")) as { exercises: Exercise[] }).exercises;
const byId = new Map(library.map((e) => [e.id, e]));
const ex = (id: string): Exercise => byId.get(id)!;

const eq = (dumbbells = true, bench = true): AvailableEquipment => ({
  dumbbellsMaxKg: dumbbells ? 12 : null, hasMats: true, hasBench: bench, hasBands: false,
});
const inputs = (over: Partial<PlanInputs> = {}): PlanInputs => ({
  focusAreas: ["GLUTES", "BACK"], goals: [], injuries: [], trainingDays: 3,
  availableEquipment: eq(), machineExerciseIds: [], avoidExerciseIds: [], ...over,
});

test("archetype mapping", () => {
  assert.equal(archetypeFor(["GLUTES"]), "GLUTES_BACK");
  assert.equal(archetypeFor(["BACK", "LEGS", "CORE"]), "GLUTES_BACK");
  assert.equal(archetypeFor(["CHEST"]), "UPPER_MUSCLE");
  assert.equal(archetypeFor(["SHOULDERS", "ARMS"]), "UPPER_MUSCLE");
  assert.equal(archetypeFor(["GLUTES", "CHEST"]), "GENERAL");
  assert.equal(archetypeFor(["LEGS", "ARMS", "CORE"]), "GENERAL");
  assert.equal(archetypeFor([]), "GENERAL");
});

test("priority areas", () => {
  assert.deepEqual([...priorityAreas("GLUTES_BACK")].sort(), ["BACK", "CORE", "GLUTES"]);
  assert.deepEqual([...priorityAreas("UPPER_MUSCLE")].sort(), ["CHEST", "SHOULDERS"]);
  assert.deepEqual(priorityAreas("GENERAL"), []);
});

test("muscles map to focus areas", () => {
  assert.deepEqual([...areasOf(ex("lat_pulldown"))], ["BACK"]);
  assert.ok(areasOf(ex("glute_bridge")).has("GLUTES"));
});

test("machines and cables need their machine confirmed", () => {
  for (const id of ["leg_press", "lat_pulldown", "seated_cable_row", "pallof_press"]) {
    const e = ex(id);
    assert.equal(isAvailable(e, eq(), []), false, id);
    assert.equal(isAvailable(e, eq(), [id]), true, id);
    assert.equal(isAvailable(e, eq(), ["other_machine"]), false, id);
    assert.equal(isAvailable(e, null, [id]), true, id);
  }
});

test("warm-up cardio is always available", () => {
  for (const id of ["bike_5min", "treadmill_walk_5min", "elliptical_5min"]) assert.equal(isAvailable(ex(id), null, []), true);
});

test("the finisher walk is available at the gym without a confirmed machine", () => {
  assert.equal(isAvailable(ex("incline_treadmill_walk"), null, []), true);
  assert.equal(isAvailable(ex("incline_treadmill_walk"), eq(), ["lat_pulldown"]), true);
});

test("the home warm-up cardio is never offered at the gym", () => {
  assert.equal(isAvailable(ex("march_in_place_5min"), null, []), false);
  assert.equal(isAvailable(ex("march_in_place_5min"), eq(), []), false);
});

test("bands requirement", () => {
  const withBands: AvailableEquipment = { ...eq(), hasBands: true };
  for (const id of ["band_row", "band_pull_apart", "band_chest_press", "band_lateral_raise", "band_biceps_curl", "banded_side_walk"]) {
    assert.equal(isAvailable(ex(id), withBands, []), true, id);
    assert.equal(isAvailable(ex(id), eq(), []), false, id);
    assert.equal(isAvailable(ex(id), null, []), false, id);
  }
});

test("dumbbell exercises need dumbbells, except lunge and step-up", () => {
  const curl = ex("dumbbell_curl");
  assert.equal(isAvailable(curl, eq(true), []), true);
  assert.equal(isAvailable(curl, eq(false), []), false);
  assert.equal(isAvailable(curl, null, []), false);
  assert.equal(isAvailable(ex("reverse_lunge"), eq(false), []), true);
  assert.equal(isAvailable(ex("reverse_lunge"), null, []), true);
  assert.equal(isAvailable(ex("step_up"), eq(false, true), []), true);
});

test("bench requirement", () => {
  for (const id of ["dumbbell_hip_thrust", "one_arm_dumbbell_row", "step_up"]) {
    assert.equal(isAvailable(ex(id), eq(true, true), []), true, id);
    assert.equal(isAvailable(ex(id), eq(true, false), []), false, id);
    assert.equal(isAvailable(ex(id), null, []), false, id);
  }
});

test("mat and bodyweight are always available", () => {
  for (const id of ["glute_bridge", "dead_bug", "incline_push_up", "bodyweight_squat"]) {
    assert.equal(isAvailable(ex(id), null, []), true, id);
    assert.equal(isAvailable(ex(id), eq(false, false), []), true, id);
  }
});

test("suits follows machines and injuries", () => {
  const pulldown = ex("lat_pulldown");
  assert.equal(suits(pulldown, inputs({ machineExerciseIds: ["lat_pulldown"] })), true);
  assert.equal(suits(pulldown, inputs()), false);
  assert.equal(suits(pulldown, inputs({ machineExerciseIds: ["lat_pulldown"], injuries: ["SHOULDER_PAIN"] })), false);
});

test("suits excludes avoidExerciseIds", () => {
  const base = inputs({ machineExerciseIds: ["lat_pulldown"] });
  assert.equal(suits(ex("lat_pulldown"), { ...base, avoidExerciseIds: ["lat_pulldown"] }), false);
  assert.equal(suits(ex("lat_pulldown"), { ...base, avoidExerciseIds: ["other"] }), true);
  assert.equal(suits(ex("glute_bridge"), { ...base, avoidExerciseIds: ["lat_pulldown"] }), true);
});

test("tuning: goal class is MUSCLE for BUILD_MUSCLE or GET_STRONGER, else LEAN", () => {
  assert.equal(planTuning(inputs({ goals: ["BUILD_MUSCLE"] })).goal, "MUSCLE");
  assert.equal(planTuning(inputs({ goals: ["GET_STRONGER"] })).goal, "MUSCLE");
  assert.equal(planTuning(inputs({ goals: ["LOSE_FAT", "BUILD_MUSCLE"] })).goal, "MUSCLE");
  assert.equal(planTuning(inputs({ goals: ["LOSE_FAT"] })).goal, "LEAN");
  assert.equal(planTuning(inputs({ goals: ["TONE"] })).goal, "LEAN");
  assert.equal(planTuning(inputs({ goals: [] })).goal, "LEAN");
});

test("tuning: age band edges and values", () => {
  const band = (age: number | null | undefined) => planTuning(inputs({ age })).age;
  assert.equal(band(18).name, "UNDER_50");
  assert.equal(band(49).name, "UNDER_50");
  assert.equal(band(50).name, "FROM_50");
  assert.equal(band(64).name, "FROM_50");
  assert.equal(band(65).name, "FROM_65");
  assert.equal(band(80).name, "FROM_65");
  assert.equal(band(null).name, "UNDER_50");
  assert.equal(band(undefined).name, "UNDER_50");
  assert.deepEqual([band(30), band(55), band(70)].map((b) => [b.extraRestSec, b.maxSetsPerDay, b.loadFactor]), [
    [0, 20, 1.0],
    [30, 16, 0.8],
    [30, 14, 0.7],
  ]);
});

test("tuning: BMI class edges, unknown weight is under 30", () => {
  const build = (heightCm: number | null | undefined, weightKg: number | null | undefined) => planTuning(inputs({ heightCm, weightKg })).build;
  assert.equal(build(200, 120), "BMI_30_PLUS");
  assert.equal(build(200, 119.9), "BMI_UNDER_30");
  assert.equal(build(200, 100), "BMI_UNDER_30");
  assert.equal(build(160, 90), "BMI_30_PLUS");
  assert.equal(build(170, null), "BMI_UNDER_30");
  assert.equal(build(170, undefined), "BMI_UNDER_30");
  assert.equal(build(undefined, 120), "BMI_UNDER_30");
  assert.deepEqual(KNEE_HEAVY, ["reverse_lunge", "step_up", "goblet_squat"]);
});

test("tuning: main reps and rests follow goal and age; session minutes default to 60", () => {
  const t = (goals: string[], age?: number) => planTuning(inputs({ goals, age }));
  assert.deepEqual([t(["BUILD_MUSCLE"]).mainReps, t(["BUILD_MUSCLE"]).mainRestSec, t(["BUILD_MUSCLE"]).accessoryRestSec], ["8-12", 90, 60]);
  assert.deepEqual([t(["TONE"]).mainReps, t(["TONE"]).mainRestSec, t(["TONE"]).accessoryRestSec], ["10-15", 75, 60]);
  assert.equal(t(["BUILD_MUSCLE"], 50).mainRestSec, 120);
  assert.equal(t(["TONE"], 50).mainRestSec, 105);
  assert.equal(t(["TONE"], 65).accessoryRestSec, 90);
  assert.equal(planTuning(inputs()).sessionMinutes, 60);
  assert.equal(planTuning(inputs({ sessionMinutes: 30 })).sessionMinutes, 30);
  assert.equal(planTuning(inputs({ sessionMinutes: 45 })).sessionMinutes, 45);
  assert.equal(planTuning(inputs({ sessionMinutes: 50 })).sessionMinutes, 60);
});
