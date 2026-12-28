import { readFileSync } from "node:fs";
import { join } from "node:path";

/** Fields of library/exercises.json that the plan rules need. Muscles, avoidIf and requires are lower-case tokens. */
export interface Exercise {
  id: string;
  equipment: "MACHINE" | "CABLE" | "DUMBBELL" | "MAT" | "BODYWEIGHT";
  primaryMuscles: string[];
  measure: "REPS" | "REPS_PER_SIDE" | "DURATION_SEC" | "DURATION_PER_SIDE_SEC";
  warmupOnly: boolean;
  /** The end-of-session walk: never in a slot. Server plans have no finisher (a device addition). */
  finisherOnly?: boolean;
  avoidIf: string[];
  requires?: string[];
  name: { en: string; fr?: string; ar?: string };
}

export interface AvailableEquipment {
  dumbbellsMaxKg: number | null;
  hasMats: boolean;
  hasBench: boolean;
  hasBands: boolean;
}

/** Focus areas and injuries are upper-case enum names (GLUTES, SHOULDER_PAIN). */
export interface PlanInputs {
  focusAreas: string[];
  goals: string[];
  injuries: string[];
  trainingDays: number;
  availableEquipment: AvailableEquipment | null;
  machineExerciseIds: string[];
  avoidExerciseIds: string[];
  /** Years; null or missing = unknown (treated as under 50). */
  age?: number | null;
  heightCm?: number | null;
  /** null or missing = unknown (treated as BMI under 30). */
  weightKg?: number | null;
  /** 30, 45 or 60; anything else reads as 60. */
  sessionMinutes?: number;
}

export interface PlanExerciseOut {
  exerciseId: string;
  sets: number;
  reps: string;
  restSec: number;
}

export interface PlanDayOut {
  warmup: string[];
  exercises: PlanExerciseOut[];
}

/** Loads the library that scripts/copyLibrary.js puts at functions/lib/exercises.json. */
export function loadLibrary(path: string = join(__dirname, "..", "..", "lib", "exercises.json")): Exercise[] {
  return (JSON.parse(readFileSync(path, "utf8")) as { exercises: Exercise[] }).exercises;
}
