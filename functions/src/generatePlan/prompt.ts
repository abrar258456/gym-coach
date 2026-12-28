import type { PlanInputs } from "../plan/library";
import { FOCUS_AREAS, KNEE_HEAVY, MIN_SETS_PER_DAY, areasOf, planTuning, priorityAreas, type Archetype } from "../plan/rules";
import type { Filtered } from "./filter";
import type { PlanLanguage } from "./request";

const LANGUAGE_NAMES: Record<PlanLanguage, string> = { en: "English", fr: "French", ar: "Arabic" };

function priorityRule(archetype: Archetype): string[] {
  const priority = priorityAreas(archetype);
  if (priority.length === 0) return [];
  const others = FOCUS_AREAS.filter((a) => !priority.includes(a));
  return [
    `- Weekly volume: count each exercise sets once for each of its focus areas, over the whole week, working exercises only (not the warm-up). Every priority area (${priority.join(", ")}) must have at least as many weekly sets as every other area (${others.join(", ")}).`,
  ];
}

function archetypeRules(archetype: Archetype, hasDumbbells: boolean): string[] {
  const dumbbell = hasDumbbells ? ["- At least 1 DUMBBELL exercise per day."] : [];
  switch (archetype) {
    case "GLUTES_BACK":
      return [
        "- This person focuses on glutes and back, so prioritise glutes, back (upper back and back extensors) and core.",
        "- At least 2 MAT exercises per day (working exercises only, the warm-up is not counted).",
        ...dumbbell,
        "- No more than half of the working exercises of each day on MACHINE or CABLE equipment (warm-up not counted).",
      ];
    case "UPPER_MUSCLE":
      return [
        "- This person focuses on chest and shoulders, so prioritise chest and shoulders.",
        "- Use machines and cables for the main lifts.",
        ...dumbbell,
        "- At least 1 MAT/BODYWEIGHT exercise whose primary muscles include core (areas: CORE), e.g. dead_bug, plank, bird_dog, per day.",
      ];
    case "GENERAL":
      return ["- At least 1 MAT/BODYWEIGHT exercise whose primary muscles include core (areas: CORE), e.g. dead_bug, plank, bird_dog, per day."];
  }
}

function lines(title: string, list: Filtered["working"]): string {
  const rows = list.map((e) => {
    const areas = [...areasOf(e)];
    return `${e.id} — ${e.name.en} — ${e.equipment} — ${e.primaryMuscles.join(", ")} — ${e.measure}${areas.length > 0 ? ` — areas: ${areas.join(", ")}` : ""}`;
  });
  return `${title}\n${rows.join("\n")}`;
}

/** Pure; instructions are always English, only the coach note is in the user language. */
export function buildPrompt(
  language: PlanLanguage,
  inputs: PlanInputs,
  archetype: Archetype,
  filtered: Filtered,
  previousErrors?: string[],
): string {
  const n = inputs.trainingDays;
  const hasDumbbells = (inputs.availableEquipment?.dumbbellsMaxKg ?? null) !== null;
  const t = planTuning(inputs);
  const focus = inputs.focusAreas.length > 0 ? inputs.focusAreas.join(", ") : "general fitness";
  const parts = [
    "You are a careful strength coach designing a training plan for one person. They are absolute beginners at the gym: safety and correct form come before intensity.",
    `Goals: ${inputs.goals.length > 0 ? inputs.goals.join(", ") : "general fitness"}. Focus areas: ${focus}. Injuries: ${inputs.injuries.length > 0 ? inputs.injuries.join(", ") : "none"}.`,
    "",
    "Rules:",
    `- Exactly ${n} full-body days, each training the whole body. Never a body-part split (no chest day or arm day).`,
    "- Each day warm-up has exactly 3 entries in this order: 1 warm-up cardio, then 2 different activation moves. Take them only from the warm-up cardio and activation lists. If cat_cow and glute_bridge are listed and the focus is glutes and back, use them as the 2 activation moves.",
    "- Working exercises come only from the working list, each at most once per day.",
    `- Default to 3 sets per exercise. Use 1 to 5 sets per exercise and ${MIN_SETS_PER_DAY} to ${t.age.maxSetsPerDay} working sets per day in total.`,
    `- Main lifts (compound MACHINE, CABLE and DUMBBELL exercises: presses, rows, pulldowns, squats, leg press, hip thrusts, deadlifts): "${t.mainReps}" reps. Smaller accessory moves (raises, curls, extensions, kickbacks) may use "12-15".`,
    `- Each day must fit in about ${t.sessionMinutes} minutes, warm-up and rests included: with less time, use fewer exercises and sets (never under ${MIN_SETS_PER_DAY} working sets).`,
    `- Set \`reps\` by the measure of each exercise: REPS "${t.mainReps}", REPS_PER_SIDE "${t.mainReps}/side", DURATION_SEC "20-30s", DURATION_PER_SIDE_SEC "20-30s/side". Write the range with an ASCII hyphen and no spaces ("${t.mainReps}", never "${t.mainReps.replace("-", "–")}" or "${t.mainReps.replace("-", " - ")}"). The measure column alone decides the format, whatever the equipment: for example glute_bridge (MAT, REPS) uses "${t.mainReps}", not seconds or per side.`,
    `- restSec ${t.mainRestSec} for main lifts; restSec ${t.accessoryRestSec} for the other MACHINE, CABLE and DUMBBELL exercises; restSec ${30 + t.age.extraRestSec} to ${60 + t.age.extraRestSec} for mat and bodyweight exercises.`,
    ...(t.build === "BMI_30_PLUS"
      ? [`- Knee-friendly: prefer other leg exercises to ${KNEE_HEAVY.join(", ")}; use those only when nothing else fits the rules.`]
      : []),
    ...archetypeRules(archetype, hasDumbbells),
    ...priorityRule(archetype),
    "- The first two weeks are a learning phase: light weights, form first. Keep the plan simple and safe.",
    `- coachNote: 2 to 4 short, supportive sentences written in ${LANGUAGE_NAMES[language]}. Mention the focus and the goals. At most 600 characters.${inputs.goals.includes("LOSE_FAT") ? " Because the goal includes losing fat, you may suggest a 30 to 40 minute brisk walk on rest days." : ""} Do not mention weights or kilos.`,
    "- Use only the exercise ids listed below, spelled exactly.",
    "",
    lines("Warm-up cardio (id — name — equipment — primary muscles — measure — focus areas):", filtered.warmupCardio),
    "",
    lines("Activation moves (id — name — equipment — primary muscles — measure — focus areas):", filtered.activation),
    "",
    lines("Working exercises (id — name — equipment — primary muscles — measure — focus areas):", filtered.working),
  ];
  let text = parts.join("\n");
  if (previousErrors && previousErrors.length > 0) {
    text += `\n\nYour previous answer was rejected for these reasons, fix them:\n- ${previousErrors.join("\n- ")}`;
  }
  return text;
}
