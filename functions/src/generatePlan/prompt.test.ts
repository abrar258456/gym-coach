import { test } from "node:test";
import assert from "node:assert/strict";
import { buildPrompt } from "./prompt";
import { filterLibrary } from "./filter";
import { archetypeFor } from "../plan/rules";
import { library, validInputs } from "./testSupport";

const filtered = filterLibrary(library, validInputs);
const build = (language: "en" | "fr" | "ar" = "fr", inputs = validInputs, prev?: string[]) =>
  buildPrompt(language, inputs, archetypeFor(inputs.focusAreas), filterLibrary(library, inputs), prev);

test("lists every candidate line", () => {
  const p = build();
  for (const e of [...filtered.warmupCardio, ...filtered.activation, ...filtered.working]) {
    assert.ok(p.includes(`${e.id} — ${e.name.en} — ${e.equipment} — ${e.primaryMuscles.join(", ")} — ${e.measure}`), e.id);
  }
});

test("names the language", () => {
  assert.match(build("fr"), /French/);
  assert.match(build("ar"), /Arabic/);
  assert.match(build("en"), /English/);
});

test("states the numbers and the archetype rules", () => {
  const p = build();
  assert.match(p, /exactly 3 /i);
  assert.match(p, /absolute beginners/i);
  assert.match(p, /10-15\/side/);
  assert.match(p, /20-30s\/side/);
  assert.match(p, /cat_cow/);
  assert.match(p, /at least 2 MAT/i);
  assert.match(p, /half/);
  const upper = build("en", { ...validInputs, focusAreas: ["CHEST", "SHOULDERS"] });
  assert.match(upper, /chest and shoulders/i);
  const general = build("en", { ...validInputs, focusAreas: ["LEGS"] });
  assert.match(general, /at least 1 MAT\/BODYWEIGHT exercise whose primary muscles include core \(areas: CORE\), e\.g\. dead_bug, plank, bird_dog/i);
});

test("omits the dumbbell rule when there are no dumbbells", () => {
  const p = build("en", { ...validInputs, availableEquipment: { dumbbellsMaxKg: null, hasMats: true, hasBench: false, hasBands: false } });
  assert.doesNotMatch(p, /at least 1 DUMBBELL/i);
  assert.match(build(), /at least 1 DUMBBELL/i);
});

test("previous errors appear only when given", () => {
  assert.doesNotMatch(build(), /rejected/);
  const p = build("en", validInputs, ["day 1: 3 working sets (min 9)"]);
  assert.match(p, /rejected/);
  assert.ok(p.includes("day 1: 3 working sets (min 9)"));
});

test("reps rule follows the measure column, priority rule lists areas", () => {
  const p = build();
  assert.match(p, /measure column alone/);
  assert.match(p, /glute_bridge \(MAT, REPS\) uses "10-15"/);
  assert.doesNotMatch(p, /Mat and core exercises use/);
  assert.match(p, /priority area \(GLUTES, BACK, CORE\) must have at least as many weekly sets as every other area \(CHEST, SHOULDERS, LEGS, ARMS\)/);
  assert.match(p, /warm-up is not counted/);
  assert.match(p, /glute_bridge — .* — areas: GLUTES/);
  const upper = build("en", { ...validInputs, focusAreas: ["CHEST", "SHOULDERS"] });
  assert.match(upper, /\(CHEST, SHOULDERS\) must have at least as many weekly sets as every other area \(BACK, GLUTES, LEGS, ARMS, CORE\)/);
});

test("mentions goals and the rest-day walk only for LOSE_FAT", () => {
  assert.match(build("en", { ...validInputs, goals: ["TONE"] }), /Goals: TONE/);
  assert.doesNotMatch(build("en", { ...validInputs, goals: ["TONE"] }), /brisk walk/);
  assert.match(build("en", { ...validInputs, goals: ["LOSE_FAT"] }), /brisk walk/);
});

test("core rule names real library ids; reps use an ASCII hyphen; rest covers bodyweight", () => {
  for (const id of ["dead_bug", "plank", "bird_dog"]) assert.ok(library.some((e) => e.id === id), id);
  const p = build("en", { ...validInputs, focusAreas: ["CHEST", "SHOULDERS"] });
  assert.match(p, /ASCII hyphen and no spaces/);
  assert.match(p, /mat and bodyweight exercises/);
});

const tuned = (over: Partial<typeof validInputs>) => build("en", { ...validInputs, ...over });

test("states this user's main reps, rests, max sets per day and session minutes", () => {
  const young = tuned({ goals: ["BUILD_MUSCLE"], age: 30, sessionMinutes: 45 });
  assert.match(young, /Main lifts .*: "8-12" reps/);
  assert.match(young, /REPS_PER_SIDE "8-12\/side"/);
  assert.match(young, /restSec 90 for main lifts/);
  assert.match(young, /restSec 60 for the other MACHINE, CABLE and DUMBBELL exercises/);
  assert.match(young, /9 to 20 working sets per day/);
  assert.match(young, /about 45 minutes/);
  assert.doesNotMatch(young, /8-12 reps/);

  const older = tuned({ goals: ["TONE"], age: 65, sessionMinutes: 30 });
  assert.match(older, /Main lifts .*: "10-15" reps/);
  assert.match(older, /restSec 105 for main lifts/);
  assert.match(older, /restSec 90 for the other MACHINE, CABLE and DUMBBELL exercises/);
  assert.match(older, /restSec 60 to 90 for mat and bodyweight exercises/);
  assert.match(older, /9 to 14 working sets per day/);
  assert.match(older, /about 30 minutes/);
  assert.doesNotMatch(older, /9 to 20 working sets/);
  // The format example uses this user's range, never another goal's.
  assert.match(older, /\("10-15", never/);
  assert.doesNotMatch(older, /8-12/);

  assert.match(tuned({ age: 50 }), /9 to 16 working sets per day/);
  assert.match(tuned({}), /about 60 minutes/);
  assert.match(tuned({}), /restSec 30 to 60 for mat and bodyweight exercises/);
});

test("knee-friendly rule only at BMI 30+", () => {
  const heavy = tuned({ heightCm: 160, weightKg: 90 });
  assert.match(heavy, /knee-friendly/i);
  assert.match(heavy, /reverse_lunge, step_up, goblet_squat/);
  assert.doesNotMatch(tuned({ heightCm: 200, weightKg: 119.9 }), /knee-friendly/i);
  assert.doesNotMatch(tuned({ weightKg: null }), /knee-friendly/i);
});
