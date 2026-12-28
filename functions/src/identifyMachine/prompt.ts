import type { Candidate } from "./candidates";

export type Language = "en" | "fr" | "ar";

const LANGUAGE_NAMES: Record<Language, string> = { en: "English", fr: "French", ar: "Arabic" };

export function buildPrompt(language: Language, list: Candidate[], hasSticker: boolean): string {
  const lines = list.map((c) => `${c.id} — ${c.nameEn} — ${c.primaryMuscles.join(", ")}`);
  return [
    "You identify gym machines from photos for a beginner training app.",
    hasSticker
      ? "The first photo shows the machine. The second photo shows its instruction sticker."
      : "The photo shows a gym machine.",
    "Choose only from the exercise ids listed below the ones this machine is used for, best match first, at most 4.",
    `Give the machine's common name in ${LANGUAGE_NAMES[language]}, in sentence case.`,
    "Give a confidence between 0 and 1.",
    "If the photo shows no gym machine, set isGymMachine to false, name to an empty string, exerciseIds to an empty list and confidence to 0.",
    "",
    "Exercise ids (id — English name — muscles):",
    ...lines,
  ].join("\n");
}
