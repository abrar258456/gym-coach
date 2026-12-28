import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Exercise, PlanDayOut, PlanInputs } from "../plan/library";

const repoLibrary = join(__dirname, "../../../library");
export const library = (JSON.parse(readFileSync(join(repoLibrary, "exercises.json"), "utf8")) as { exercises: Exercise[] }).exercises;

interface Case {
  name: string;
  inputs: Omit<PlanInputs, "goals" | "avoidExerciseIds"> & Partial<PlanInputs>;
  plan: { days: PlanDayOut[] };
  expectedErrors: string[];
}
const cases = (JSON.parse(readFileSync(join(repoLibrary, "plan-validation-cases.json"), "utf8")) as { cases: Case[] }).cases;

/** A valid 3-day glutes/back request and a plan the validator accepts. */
export const validCase = cases.find((c) => c.name.startsWith("valid glutes-back 3 days"))!;
export const validInputs: PlanInputs = { goals: [], avoidExerciseIds: [], ...validCase.inputs };
export const validDays: PlanDayOut[] = validCase.plan.days;
