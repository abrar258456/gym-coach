import type { Exercise, PlanDayOut, PlanInputs } from "./library";
import { parseReps, repsFit } from "./repsTokens";
import {
  FOCUS_AREAS, MAX_REST_SEC, MAX_SETS_PER_EXERCISE, MIN_SETS_PER_DAY, MIN_REST_SEC, MIN_SETS_PER_EXERCISE,
  archetypeFor, areasOf, injuriesConflicting, isAvailable, planTuning, priorityAreas, suits, type Archetype,
} from "./rules";

const WARMUP_SIZE = 3;
const isFloor = (e: Exercise) => e.equipment === "MAT" || e.equipment === "BODYWEIGHT";
const isMachineOrCable = (e: Exercise) => e.equipment === "MACHINE" || e.equipment === "CABLE";

/** One message per violation; empty = valid. Same rules and strings as the Kotlin PlanValidator (AI plan). */
export function validatePlan(days: PlanDayOut[], inputs: PlanInputs, library: Exercise[]): string[] {
  const byId = new Map(library.map((e) => [e.id, e]));
  const archetype = archetypeFor(inputs.focusAreas);
  const errors: string[] = [];
  if (days.length !== inputs.trainingDays) {
    errors.push(`plan has ${days.length} days, profile has ${inputs.trainingDays} training days`);
  }
  days.forEach((day, i) => {
    for (const m of validateDay(day, inputs, archetype, byId)) errors.push(`day ${i + 1}: ${m}`);
  });
  errors.push(...validatePriority(days, inputs, archetype, library, byId));
  return errors;
}

function validateDay(day: PlanDayOut, inputs: PlanInputs, archetype: Archetype, byId: Map<string, Exercise>): string[] {
  const errors: string[] = [];
  const checkSuits = (e: Exercise) => {
    const conflicts = injuriesConflicting(e, inputs.injuries);
    if (conflicts.length > 0) errors.push(`${e.id} is unsafe with ${[...conflicts].sort().join(", ")}`);
    if (!isAvailable(e, inputs.availableEquipment, inputs.machineExerciseIds)) errors.push(`${e.id} needs equipment the gym lacks`);
  };

  for (const id of day.warmup) {
    const e = byId.get(id);
    if (!e) {
      errors.push(`unknown warm-up exercise ${id}`);
      continue;
    }
    if (!e.warmupOnly && !isFloor(e)) errors.push(`warm-up ${id} must be warm-up cardio or MAT/BODYWEIGHT`);
    checkSuits(e);
  }
  // Structure: one warm-up cardio entry first, then exactly 2 distinct activation moves.
  const cardioFirst = day.warmup.length > 0 && byId.get(day.warmup[0])?.warmupOnly === true;
  const cardioCount = day.warmup.filter((id) => byId.get(id)?.warmupOnly === true).length;
  if (day.warmup.length !== WARMUP_SIZE || !cardioFirst || cardioCount !== 1) {
    errors.push("warm-up must be 1 warm-up cardio then 2 activation moves");
  }
  const counts = new Map<string, number>();
  for (const id of day.warmup) counts.set(id, (counts.get(id) ?? 0) + 1);
  for (const [id, n] of counts) if (n > 1) errors.push(`warm-up repeats ${id}`);

  const working: Exercise[] = [];
  const seen = new Set<string>();
  for (const pe of day.exercises) {
    if (seen.has(pe.exerciseId)) errors.push(`${pe.exerciseId} appears twice`);
    seen.add(pe.exerciseId);
    const e = byId.get(pe.exerciseId);
    if (!e) {
      errors.push(`unknown exercise ${pe.exerciseId}`);
      continue;
    }
    working.push(e);
    if (e.warmupOnly) errors.push(`${e.id} is warm-up only`);
    if (e.finisherOnly === true) errors.push(`${e.id} is finisher only`);
    if (!Number.isInteger(pe.sets) || pe.sets < MIN_SETS_PER_EXERCISE || pe.sets > MAX_SETS_PER_EXERCISE) {
      errors.push(`${e.id} has ${pe.sets} sets (${MIN_SETS_PER_EXERCISE}-${MAX_SETS_PER_EXERCISE})`);
    }
    if (!Number.isFinite(pe.restSec) || pe.restSec < MIN_REST_SEC || pe.restSec > MAX_REST_SEC) {
      errors.push(`${e.id} rest ${pe.restSec}s (${MIN_REST_SEC}-${MAX_REST_SEC})`);
    }
    const token = parseReps(pe.reps);
    if (token === null || !repsFit(token, e.measure, e.warmupOnly)) {
      errors.push(`${e.id} reps "${pe.reps}" do not fit ${e.measure}`);
    }
    checkSuits(e);
  }

  const sets = day.exercises.reduce((n, pe) => n + pe.sets, 0);
  const maxSets = planTuning(inputs).age.maxSetsPerDay;
  if (sets > maxSets) errors.push(`${sets} working sets (max ${maxSets})`);
  if (sets < MIN_SETS_PER_DAY) errors.push(`${sets} working sets (min ${MIN_SETS_PER_DAY})`);

  errors.push(...validateMix(working, archetype, (inputs.availableEquipment?.dumbbellsMaxKg ?? null) !== null));
  return errors;
}

function validateMix(working: Exercise[], archetype: Archetype, hasDumbbells: boolean): string[] {
  const errors: string[] = [];
  const dumbbell = working.filter((e) => e.equipment === "DUMBBELL").length;
  const floorCore = working.filter((e) => isFloor(e) && e.primaryMuscles.includes("core")).length;
  switch (archetype) {
    case "GLUTES_BACK": {
      const mat = working.filter((e) => e.equipment === "MAT").length;
      if (mat < 2) errors.push(`${mat} MAT exercises (min 2)`);
      if (hasDumbbells && dumbbell === 0) errors.push("no DUMBBELL exercise");
      const machine = working.filter(isMachineOrCable).length;
      if (machine * 2 > working.length) errors.push(`${machine} of ${working.length} exercises on MACHINE/CABLE (max half)`);
      break;
    }
    case "UPPER_MUSCLE":
      if (hasDumbbells && dumbbell === 0) errors.push("no DUMBBELL exercise");
      if (floorCore === 0) errors.push("no MAT/BODYWEIGHT core exercise");
      break;
    case "GENERAL":
      if (floorCore === 0) errors.push("no MAT/BODYWEIGHT core exercise");
      break;
  }
  return errors;
}

/** Every usable priority area must get at least the weekly working sets of every non-priority area. */
function validatePriority(days: PlanDayOut[], inputs: PlanInputs, archetype: Archetype, library: Exercise[], byId: Map<string, Exercise>): string[] {
  const priority = priorityAreas(archetype);
  if (priority.length === 0) return [];

  const weekly = new Map<string, number>(FOCUS_AREAS.map((a) => [a, 0]));
  for (const day of days) {
    for (const pe of day.exercises) {
      const e = byId.get(pe.exerciseId);
      if (e) for (const a of areasOf(e)) weekly.set(a, weekly.get(a)! + pe.sets);
    }
  }
  // Usable (AI plan): every library exercise that may fill a slot (not warm-up, not finisher) and suits the inputs.
  const usableAreas = new Set<string>();
  for (const e of library) {
    if (!e.warmupOnly && e.finisherOnly !== true && suits(e, inputs)) for (const a of areasOf(e)) usableAreas.add(a);
  }

  const errors: string[] = [];
  for (const p of FOCUS_AREAS.filter((a) => priority.includes(a) && usableAreas.has(a))) {
    for (const other of FOCUS_AREAS.filter((a) => !priority.includes(a))) {
      if (weekly.get(p)! < weekly.get(other)!) errors.push(`weekly sets: ${p} ${weekly.get(p)} < ${other} ${weekly.get(other)}`);
    }
  }
  return errors;
}
