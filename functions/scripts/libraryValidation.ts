// Mirrors LibraryValidator.kt (requireVideos = true) plus the token checks that ExerciseLibraryJson.kt does on parse.
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

// Shared with the app: TokensMatchEnumsTest keeps library/tokens.json equal to the Kotlin enums.
const tokens: { equipment: string[]; measure: string[]; muscles: string[]; injuries: string[]; requires: string[] } = JSON.parse(
  readFileSync(resolve(__dirname, "../../library/tokens.json"), "utf8"),
);
const equipmentTokens = new Set(tokens.equipment);
const measureTokens = new Set(tokens.measure);
const muscleTokens = new Set(tokens.muscles);
const injuryTokens = new Set(tokens.injuries);
const requiresTokens = new Set(tokens.requires);

const idRegex = /^[a-z][a-z0-9_]*$/;
const videoRegex = /^[A-Za-z0-9_-]{11}$/;
const langs = ["en", "fr", "ar"] as const;

/* eslint-disable @typescript-eslint/no-explicit-any */
export function validateLibrary(library: any, requireVideos = true): string[] {
  const errors: string[] = [];
  const seen = new Set<string>();
  for (const e of library.exercises ?? []) {
    const id: string = e.id;
    if (seen.has(id)) errors.push(`${id}: duplicate id`);
    seen.add(id);
    if (!idRegex.test(id ?? "")) errors.push(`${id}: id must be lower snake_case`);

    const blank = (s: unknown) => typeof s !== "string" || s.trim() === "";
    if (langs.some((l) => blank(e.name?.[l]))) errors.push(`${id}: blank name`);
    const steps: string[][] = langs.map((l) => e.setupSteps?.[l] ?? []);
    const mistakes: string[][] = langs.map((l) => e.commonMistakes?.[l] ?? []);
    if (steps.some((l) => l.some(blank))) errors.push(`${id}: blank setup step`);
    if (mistakes.some((l) => l.some(blank))) errors.push(`${id}: blank common mistake`);
    if (steps.some((l) => l.length < 3 || l.length > 5)) errors.push(`${id}: setupSteps must have 3..5 items`);
    if (new Set(steps.map((l) => l.length)).size > 1) errors.push(`${id}: setupSteps count differs across languages`);
    if (mistakes.some((l) => l.length < 2 || l.length > 3)) errors.push(`${id}: commonMistakes must have 2..3 items`);
    if (new Set(mistakes.map((l) => l.length)).size > 1) errors.push(`${id}: commonMistakes count differs across languages`);

    if (!e.primaryMuscles || e.primaryMuscles.length === 0) errors.push(`${id}: primaryMuscles is empty`);

    if (!equipmentTokens.has(e.equipment)) errors.push(`${id}: unknown equipment '${e.equipment}'`);
    if (!measureTokens.has(e.measure)) errors.push(`${id}: unknown measure '${e.measure}'`);
    for (const field of ["primaryMuscles", "secondaryMuscles"] as const) {
      for (const m of e[field] ?? []) {
        if (!muscleTokens.has(m)) errors.push(`${id}: unknown muscle '${m}' in ${field}`);
      }
    }
    for (const injury of e.avoidIf ?? []) {
      if (!injuryTokens.has(injury)) errors.push(`${id}: unknown avoidIf token '${injury}'`);
    }
    for (const r of e.requires ?? []) {
      if (!requiresTokens.has(r)) errors.push(`${id}: unknown requires token '${r}'`);
    }

    const videoIds: Record<string, string> = e.videoIds ?? {};
    const en = videoIds["en"];
    if (requireVideos && (en === undefined || !videoRegex.test(en))) {
      errors.push(`${id}: missing or malformed English video id`);
    }
    for (const [lang, v] of Object.entries(videoIds)) {
      if (!videoRegex.test(v)) errors.push(`${id}: malformed video id for '${lang}'`);
    }

    if (e.warmupOnly && e.equipment !== "MACHINE" && e.equipment !== "BODYWEIGHT") {
      errors.push(`${id}: warmupOnly requires MACHINE or BODYWEIGHT equipment`);
    }
    if (e.warmupOnly && e.measure !== "DURATION_SEC") errors.push(`${id}: warmupOnly requires DURATION_SEC measure`);
    if (e.finisherOnly) {
      if (e.equipment !== "MACHINE") errors.push(`${id}: finisherOnly requires MACHINE equipment`);
      if (e.measure !== "DURATION_SEC") errors.push(`${id}: finisherOnly requires DURATION_SEC measure`);
      if (e.warmupOnly) errors.push(`${id}: finisherOnly and warmupOnly cannot both be set`);
    }
    if (!e.beginnerSafe) errors.push(`${id}: not beginner safe`);
  }
  return errors;
}
