import type { AvailableEquipment, Exercise, PlanInputs } from "../plan/library";
import { DEFAULT_SESSION_MINUTES, FOCUS_AREAS, isSessionMinutes } from "../plan/rules";

export type PlanErrorCode = "invalid-argument" | "resource-exhausted" | "unavailable";
export type PlanLanguage = "en" | "fr" | "ar";

export class PlanError extends Error {
  constructor(public readonly code: PlanErrorCode, message: string = code) {
    super(message);
  }
}

const LANGUAGES: PlanLanguage[] = ["en", "fr", "ar"];
const GOALS = ["BUILD_MUSCLE", "LOSE_FAT", "TONE", "GET_STRONGER"];
const INJURIES = ["LOWER_BACK_PAIN", "KNEE_PAIN", "SHOULDER_PAIN", "WRIST_PAIN", "NECK_PAIN"];
const MAX_IDS = 200;

const bad = (message: string): never => {
  throw new PlanError("invalid-argument", message);
};
const isObject = (v: unknown): v is Record<string, unknown> => typeof v === "object" && v !== null && !Array.isArray(v);

function tokens(v: unknown, allowed: readonly string[], name: string): string[] {
  if (!Array.isArray(v) || v.length > MAX_IDS) return bad(`invalid ${name}`);
  for (const t of v) if (typeof t !== "string" || !allowed.includes(t)) bad(`invalid ${name}`);
  return v as string[];
}

function equipment(v: unknown): AvailableEquipment | null {
  if (v === null) return null;
  if (!isObject(v)) return bad("invalid availableEquipment");
  const kg = v.dumbbellsMaxKg;
  if (kg !== null && (typeof kg !== "number" || !Number.isFinite(kg) || kg <= 0 || kg > 200)) bad("invalid dumbbellsMaxKg");
  for (const k of ["hasMats", "hasBench", "hasBands"]) if (typeof v[k] !== "boolean") bad(`invalid ${k}`);
  return { dumbbellsMaxKg: kg as number | null, hasMats: v.hasMats as boolean, hasBench: v.hasBench as boolean, hasBands: v.hasBands as boolean };
}

/**
 * Values that only tune the plan never reject a request. Missing, null, non-number or non-finite = unknown;
 * out of [min, max] (the Android ProfileRules ranges) = unknown too (an unknown height or weight only weakens
 * the BMI ordering).
 */
function tuningNumber(v: unknown, min: number, max: number, integer: boolean): number | null {
  if (typeof v !== "number" || !Number.isFinite(v)) return null;
  if (v < min || v > max || (integer && !Number.isInteger(v))) return null;
  return v;
}

/**
 * Age: an unknown age reads as under 50, the least cautious band, so a number out of range is clamped to
 * 16..80 (85 still reads as 65+) rather than dropped; a non-number is unknown.
 */
function tuningAge(v: unknown): number | null {
  if (typeof v !== "number" || !Number.isFinite(v)) return null;
  return Math.min(80, Math.max(16, Math.trunc(v)));
}

/** Validates the callable payload; throws invalid-argument. Returns only the known fields. */
export function parseRequest(raw: unknown, library: Exercise[]): { language: PlanLanguage; inputs: PlanInputs } {
  if (!isObject(raw)) return bad("invalid request");
  const language = raw.language as PlanLanguage;
  if (!LANGUAGES.includes(language)) bad("unsupported language");
  const i = raw.inputs;
  if (!isObject(i)) return bad("invalid inputs");

  const ids = library.map((e) => e.id);
  const trainingDays = i.trainingDays;
  if (trainingDays !== 2 && trainingDays !== 3) bad("trainingDays must be 2 or 3");
  return {
    language,
    inputs: {
      focusAreas: tokens(i.focusAreas, FOCUS_AREAS, "focusAreas"),
      goals: tokens(i.goals, GOALS, "goals"),
      injuries: tokens(i.injuries, INJURIES, "injuries"),
      trainingDays: trainingDays as number,
      availableEquipment: equipment(i.availableEquipment),
      machineExerciseIds: tokens(i.machineExerciseIds, ids, "machineExerciseIds"),
      avoidExerciseIds: tokens(i.avoidExerciseIds ?? [], ids, "avoidExerciseIds"),
      age: tuningAge(i.age),
      heightCm: tuningNumber(i.heightCm, 120, 220, true),
      weightKg: tuningNumber(i.weightKg, 30, 250, false),
      sessionMinutes: isSessionMinutes(i.sessionMinutes) ? i.sessionMinutes : DEFAULT_SESSION_MINUTES,
    },
  };
}
