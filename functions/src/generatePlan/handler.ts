import { z } from "zod";
import type { Exercise, PlanDayOut, PlanInputs } from "../plan/library";
import { archetypeFor } from "../plan/rules";
import { validatePlan } from "../plan/validator";
import { filterLibrary } from "./filter";
import { buildPrompt } from "./prompt";
import { parseRequest, PlanError } from "./request";

export { PlanError } from "./request";

export interface SchemaIds {
  warmupIds: string[];
  exerciseIds: string[];
}

export interface Deps {
  library: Exercise[];
  ask(prompt: string, schemaIds: SchemaIds, timeoutMs: number): Promise<unknown | "refusal">;
  takeDailySlot(uid: string, utcDate: string): Promise<boolean>;
  today(): string;
  /** Clock in ms; defaults to Date.now. */
  now?(): number;
}

/** Total time for all attempts; the function itself is limited to 120 s. */
export const TOTAL_BUDGET_MS = 110_000;
/** The first attempt may use nearly all of the budget. */
export const FIRST_ATTEMPT_TIMEOUT_MS = 100_000;
/** Retry only when at least this much of the budget remains. */
export const MIN_RETRY_REMAINING_MS = 40_000;
const RETRY_MARGIN_MS = 5_000;
/** Longest accepted coach note. */
export const MAX_COACH_NOTE = 600;

export interface PlanDayResponse extends PlanDayOut {
  name: string;
}
export type Response = { days: PlanDayResponse[]; coachNote: string; fallback: false } | { fallback: true };

const FALLBACK: Response = { fallback: true };
const DAY_NAMES = ["Full body A", "Full body B", "Full body C"];

const answerSchema = z.object({
  days: z.array(
    z.object({
      warmup: z.array(z.string()),
      exercises: z.array(z.object({ exerciseId: z.string(), sets: z.number(), reps: z.string(), restSec: z.number() })),
    }),
  ),
  coachNote: z.string().trim().min(1).max(MAX_COACH_NOTE),
});

export async function generate(deps: Deps, uid: string, rawRequest: unknown): Promise<Response> {
  const { language, inputs } = parseRequest(rawRequest, deps.library);

  if (!(await deps.takeDailySlot(uid, deps.today()))) {
    throw new PlanError("resource-exhausted", "daily limit reached");
  }

  const filtered = filterLibrary(deps.library, inputs);
  if (filtered.warmupCardio.length < 1 || filtered.activation.length < 2 || filtered.working.length < 1) return FALLBACK;
  const archetype = archetypeFor(inputs.focusAreas);
  const schemaIds: SchemaIds = {
    warmupIds: [...filtered.warmupCardio, ...filtered.activation].map((e) => e.id),
    exerciseIds: filtered.working.map((e) => e.id),
  };

  const now = deps.now ?? Date.now;
  const started = now();
  let previousErrors: string[] | undefined;
  for (let attempt = 0; attempt < 2; attempt++) {
    const remaining = TOTAL_BUDGET_MS - (now() - started);
    if (attempt === 1 && remaining < MIN_RETRY_REMAINING_MS) return FALLBACK;
    const timeoutMs = attempt === 0 ? FIRST_ATTEMPT_TIMEOUT_MS : remaining - RETRY_MARGIN_MS;
    const prompt = buildPrompt(language, inputs, archetype, filtered, previousErrors);
    let raw: unknown;
    try {
      raw = await deps.ask(prompt, schemaIds, timeoutMs);
    } catch (e) {
      if (attempt === 0) {
        if (e instanceof PlanError) throw e;
        throw new PlanError("unavailable", "Plan generation is unavailable right now.");
      }
      return FALLBACK;
    }
    if (raw === "refusal") return FALLBACK;
    const result = check(raw, inputs, deps.library);
    if (result.ok) return { days: result.days, coachNote: result.coachNote, fallback: false };
    previousErrors = result.errors;
  }
  return FALLBACK;
}

type Checked = { ok: true; days: PlanDayResponse[]; coachNote: string } | { ok: false; errors: string[] };

function check(raw: unknown, inputs: PlanInputs, library: Exercise[]): Checked {
  const parsed = answerSchema.safeParse(raw);
  if (!parsed.success) {
    return { ok: false, errors: parsed.error.issues.slice(0, 5).map((i) => `invalid structure at ${i.path.join(".") || "root"}: ${i.message}`) };
  }
  const errors = validatePlan(parsed.data.days, inputs, library);
  if (errors.length > 0) return { ok: false, errors };
  const days = parsed.data.days.map((d, i) => ({ name: DAY_NAMES[i], warmup: d.warmup, exercises: d.exercises }));
  return { ok: true, days, coachNote: parsed.data.coachNote };
}
