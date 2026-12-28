import assert from "node:assert/strict";
import { test } from "node:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Exercise, PlanDayOut, PlanInputs } from "./library";
import { validatePlan } from "./validator";

const repoLibrary = join(__dirname, "../../../library");
const library = (JSON.parse(readFileSync(join(repoLibrary, "exercises.json"), "utf8")) as { exercises: Exercise[] }).exercises;

interface Case {
  name: string;
  inputs: Omit<PlanInputs, "goals" | "avoidExerciseIds"> & Partial<PlanInputs>;
  plan: { days: PlanDayOut[] };
  expectedErrors: string[];
}
const cases = (JSON.parse(readFileSync(join(repoLibrary, "plan-validation-cases.json"), "utf8")) as { cases: Case[] }).cases;

test("every shared case gives its expected errors", () => {
  assert.ok(cases.length >= 20);
  assert.equal(new Set(cases.map((c) => c.name)).size, cases.length);
  for (const c of cases) {
    const inputs: PlanInputs = { goals: [], avoidExerciseIds: [], ...c.inputs };
    assert.deepEqual(validatePlan(c.plan.days, inputs, library).sort(), [...c.expectedErrors].sort(), c.name);
  }
});

test("a valid shared case yields no errors", () => {
  const c = cases.find((x) => x.expectedErrors.length === 0)!;
  assert.deepEqual(validatePlan(c.plan.days, { goals: [], avoidExerciseIds: [], ...c.inputs }, library), []);
});

test("max working sets per day follows the age band", () => {
  const c = cases.find((x) => x.name.startsWith("valid glutes-back 3 days"))!;
  const base: PlanInputs = { goals: [], avoidExerciseIds: [], ...c.inputs };
  const daySets = c.plan.days.map((d) => d.exercises.reduce((n, pe) => n + pe.sets, 0));
  assert.deepEqual(daySets, [16, 16, 16]);
  const maxErrors = (age: number | null) => validatePlan(c.plan.days, { ...base, age }, library).filter((m) => m.includes("(max "));
  assert.deepEqual(maxErrors(null), []);
  assert.deepEqual(maxErrors(49), []);
  assert.deepEqual(maxErrors(50), []);
  assert.deepEqual(maxErrors(64), []);
  assert.deepEqual(maxErrors(65), ["day 1: 16 working sets (max 14)", "day 2: 16 working sets (max 14)", "day 3: 16 working sets (max 14)"]);
  const bigger = c.plan.days.map((d, i) => (i === 0 ? { ...d, exercises: d.exercises.map((pe, j) => (j === 0 ? { ...pe, sets: pe.sets + 1 } : pe)) } : d));
  assert.deepEqual(validatePlan(bigger, { ...base, age: 50 }, library).filter((m) => m.includes("(max ")), ["day 1: 17 working sets (max 16)"]);
});
