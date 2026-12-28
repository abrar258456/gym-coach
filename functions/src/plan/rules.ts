import type { AvailableEquipment, Exercise, PlanInputs } from "./library";

export type Archetype = "GLUTES_BACK" | "UPPER_MUSCLE" | "GENERAL";

export const MAX_SETS_PER_DAY = 20;
export const MIN_SETS_PER_DAY = 9;
export const MIN_SETS_PER_EXERCISE = 1;
export const MIN_REST_SEC = 15;
export const MAX_REST_SEC = 300;
export const MAX_SETS_PER_EXERCISE = 5;

export const FOCUS_AREAS = ["CHEST", "SHOULDERS", "BACK", "GLUTES", "LEGS", "ARMS", "CORE"] as const;

/** Muscle token (library) -> focus area (Kotlin Muscle.focusArea). */
const MUSCLE_AREA: Record<string, string> = {
  chest: "CHEST",
  shoulders: "SHOULDERS",
  upper_back: "BACK",
  lats: "BACK",
  lower_back: "BACK",
  glutes: "GLUTES",
  hip_abductors: "GLUTES",
  hip_adductors: "LEGS",
  quads: "LEGS",
  hamstrings: "LEGS",
  calves: "LEGS",
  biceps: "ARMS",
  triceps: "ARMS",
  core: "CORE",
};

/** DUMBBELL exercises that also work with body weight only. */
const BODYWEIGHT_CAPABLE = new Set(["reverse_lunge", "step_up"]);
const GLUTES_BACK_AREAS = ["GLUTES", "BACK"];
const UPPER_AREAS = ["CHEST", "SHOULDERS"];

/** Focus areas of the primary muscles, each once. */
export function areasOf(e: Exercise): Set<string> {
  const out = new Set<string>();
  for (const m of e.primaryMuscles) {
    const a = MUSCLE_AREA[m];
    if (a) out.add(a);
  }
  return out;
}

export function archetypeFor(focusAreas: string[]): Archetype {
  const lower = focusAreas.some((a) => GLUTES_BACK_AREAS.includes(a));
  const upper = focusAreas.some((a) => UPPER_AREAS.includes(a));
  if (lower && !upper) return "GLUTES_BACK";
  if (upper && !lower) return "UPPER_MUSCLE";
  return "GENERAL";
}

/** Areas that must get the most weekly sets; GENERAL has none (the rule is skipped). */
export function priorityAreas(archetype: Archetype): string[] {
  switch (archetype) {
    case "GLUTES_BACK":
      return ["GLUTES", "BACK", "CORE"];
    case "UPPER_MUSCLE":
      return [...UPPER_AREAS];
    case "GENERAL":
      return [];
  }
}

export function isBodyweightCapable(id: string): boolean {
  return BODYWEIGHT_CAPABLE.has(id);
}

/**
 * Whether the gym has what the exercise needs; a null eq means no dumbbells, no bench and no bands.
 * Server plans are gym plans: warm-up cardio is the machine one (the floor one, march in place, is home-only).
 */
export function isAvailable(e: Exercise, eq: AvailableEquipment | null, machineIds: Iterable<string>): boolean {
  if (e.warmupOnly) return e.equipment === "MACHINE" || e.equipment === "CABLE";
  // Like the app: the finisher walk needs no confirmed machine at the gym (the validator keeps it out of slots).
  if (e.finisherOnly === true) return true;
  let hasEquipment: boolean;
  switch (e.equipment) {
    case "MACHINE":
    case "CABLE":
      hasEquipment = new Set(machineIds).has(e.id);
      break;
    case "DUMBBELL":
      hasEquipment = (eq?.dumbbellsMaxKg ?? null) !== null || isBodyweightCapable(e.id);
      break;
    default:
      hasEquipment = true;
  }
  const requires = e.requires ?? [];
  const hasFacilities =
    (!requires.includes("bench") || eq?.hasBench === true) && (!requires.includes("bands") || eq?.hasBands === true);
  return hasEquipment && hasFacilities;
}

/** Injury names are upper-case enum names (SHOULDER_PAIN); avoidIf tokens are lower-case. */
export function injuriesConflicting(e: Exercise, injuries: string[]): string[] {
  const set = new Set(injuries);
  return e.avoidIf.map((t) => t.toUpperCase()).filter((n) => set.has(n));
}

/** Available, not in avoidIf for any injury, and not in avoidExerciseIds. */
export function suits(e: Exercise, inputs: PlanInputs): boolean {
  return (
    isAvailable(e, inputs.availableEquipment, inputs.machineExerciseIds) &&
    injuriesConflicting(e, inputs.injuries).length === 0 &&
    !(inputs.avoidExerciseIds ?? []).includes(e.id)
  );
}

/** Goal class of the plan: heavier main lifts for MUSCLE, lighter and faster for LEAN (Kotlin GoalClass). */
export type GoalClass = "MUSCLE" | "LEAN";
export type BuildClass = "BMI_UNDER_30" | "BMI_30_PLUS";

/** Age band: older users rest longer, do fewer sets per day and start lighter (Kotlin AgeBand). */
export interface AgeBand {
  name: "UNDER_50" | "FROM_50" | "FROM_65";
  extraRestSec: number;
  maxSetsPerDay: number;
  loadFactor: number;
}
const UNDER_50: AgeBand = { name: "UNDER_50", extraRestSec: 0, maxSetsPerDay: MAX_SETS_PER_DAY, loadFactor: 1.0 };
const FROM_50: AgeBand = { name: "FROM_50", extraRestSec: 30, maxSetsPerDay: 16, loadFactor: 0.8 };
const FROM_65: AgeBand = { name: "FROM_65", extraRestSec: 30, maxSetsPerDay: 14, loadFactor: 0.7 };

export const SESSION_MINUTES = [30, 45, 60] as const;
export const DEFAULT_SESSION_MINUTES = 60;
/** Knee-heavy moves, kept for last at BMI 30+. */
export const KNEE_HEAVY = ["reverse_lunge", "step_up", "goblet_squat"];
const OBESE_BMI = 30;

/** The profile turned into plan settings; same classes and numbers as the Kotlin PlanTuning. */
export interface PlanTuning {
  goal: GoalClass;
  age: AgeBand;
  build: BuildClass;
  sessionMinutes: number;
  mainReps: string;
  mainRestSec: number;
  accessoryRestSec: number;
}

export function isSessionMinutes(v: unknown): v is number {
  return (SESSION_MINUTES as readonly unknown[]).includes(v);
}

/** Unknown age reads as under 50, unknown weight or height as BMI under 30, unknown length as 60 minutes. */
export function planTuning(inputs: PlanInputs): PlanTuning {
  const goal: GoalClass = inputs.goals.some((g) => g === "BUILD_MUSCLE" || g === "GET_STRONGER") ? "MUSCLE" : "LEAN";
  const years = inputs.age ?? 0;
  const age = years >= 65 ? FROM_65 : years >= 50 ? FROM_50 : UNDER_50;
  const weight = inputs.weightKg ?? null;
  const heightM = (inputs.heightCm ?? 0) / 100;
  const bmi = weight !== null && heightM > 0 ? weight / (heightM * heightM) : 0;
  return {
    goal,
    age,
    build: bmi >= OBESE_BMI ? "BMI_30_PLUS" : "BMI_UNDER_30",
    sessionMinutes: isSessionMinutes(inputs.sessionMinutes) ? inputs.sessionMinutes : DEFAULT_SESSION_MINUTES,
    mainReps: goal === "MUSCLE" ? "8-12" : "10-15",
    mainRestSec: (goal === "MUSCLE" ? 90 : 75) + age.extraRestSec,
    accessoryRestSec: 60 + age.extraRestSec,
  };
}
