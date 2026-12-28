import type { Exercise } from "./library";

export type RepsToken =
  | { kind: "reps"; min: number; max: number; perSide: boolean }
  | { kind: "seconds"; min: number; max: number; perSide: boolean }
  | { kind: "minutes"; n: number };

// No leading zeros or spaces; at most 4 digits.
const RANGE = /^([1-9]\d{0,3})(?:-([1-9]\d{0,3}))?(s)?(\/side)?$/;
const MINUTES = /^([1-9]\d{0,3})min$/;

/** Parses "8-12", "10", "10-12/side", "20-30s", "30s", "20-30s/side" or "5min"; null when invalid. */
export function parseReps(s: string): RepsToken | null {
  const mm = MINUTES.exec(s);
  if (mm) {
    const n = Number(mm[1]);
    return n * 60 >= 5 && n * 60 <= 3600 ? { kind: "minutes", n } : null;
  }
  const m = RANGE.exec(s);
  if (!m) return null;
  const min = Number(m[1]);
  const max = m[2] ? Number(m[2]) : min;
  const seconds = !!m[3];
  const perSide = !!m[4];
  const [lo, hi] = seconds ? [5, 3600] : [1, 100];
  if (min > max || min < lo || min > hi || max < lo || max > hi) return null;
  return seconds ? { kind: "seconds", min, max, perSide } : { kind: "reps", min, max, perSide };
}

/** Whether the token is a valid target for the measure; warm-up cardio takes minutes only. */
export function repsFit(token: RepsToken, measure: Exercise["measure"], warmupOnly: boolean): boolean {
  if (warmupOnly) return token.kind === "minutes";
  switch (token.kind) {
    case "reps":
      return measure === (token.perSide ? "REPS_PER_SIDE" : "REPS");
    case "seconds":
      return measure === (token.perSide ? "DURATION_PER_SIDE_SEC" : "DURATION_SEC");
    case "minutes":
      return false;
  }
}
