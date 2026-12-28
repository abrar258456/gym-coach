import type { Exercise, PlanInputs } from "../plan/library";
import { suits } from "../plan/rules";

export interface Filtered {
  warmupCardio: Exercise[];
  activation: Exercise[];
  working: Exercise[];
}

/** The only exercises the model may use (never the finisher walk); the validator re-checks every id against the same rules. */
export function filterLibrary(library: Exercise[], inputs: PlanInputs): Filtered {
  const usable = library.filter((e) => e.finisherOnly !== true && suits(e, inputs));
  const floor = (e: Exercise) => e.equipment === "MAT" || e.equipment === "BODYWEIGHT";
  return {
    warmupCardio: usable.filter((e) => e.warmupOnly),
    activation: usable.filter((e) => !e.warmupOnly && floor(e)),
    working: usable.filter((e) => !e.warmupOnly),
  };
}
