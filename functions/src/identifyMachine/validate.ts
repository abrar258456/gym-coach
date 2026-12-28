export interface Answer {
  isGymMachine: boolean;
  name: string;
  exerciseIds: string[];
  confidence: number;
}

export type Validation = { ok: true; value: Answer } | { ok: false; errors: string[] };

export function validateAnswer(raw: unknown, allowedIds: Set<string>): Validation {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) {
    return { ok: false, errors: ["answer must be a JSON object"] };
  }
  const o = raw as Record<string, unknown>;
  const errors: string[] = [];

  if (typeof o.isGymMachine !== "boolean") errors.push("isGymMachine must be a boolean");
  if (typeof o.name !== "string") errors.push("name must be a string");
  if (typeof o.confidence !== "number" || !(o.confidence >= 0 && o.confidence <= 1)) {
    errors.push("confidence must be a number between 0 and 1");
  }
  let ids: string[] = [];
  if (!Array.isArray(o.exerciseIds) || !o.exerciseIds.every((x) => typeof x === "string")) {
    errors.push("exerciseIds must be an array of strings");
  } else {
    ids = o.exerciseIds as string[];
    if (ids.length > 4) errors.push("exerciseIds must have at most 4 entries");
    for (const id of ids) if (!allowedIds.has(id)) errors.push(`unknown exerciseId: ${id}`);
    if (new Set(ids).size !== ids.length) errors.push("exerciseIds must not contain duplicates");
  }
  if (o.isGymMachine === true && ids.length > 0 && typeof o.name === "string" && o.name.trim() === "") {
    errors.push("name must not be empty when a machine is identified");
  }
  if (errors.length > 0) return { ok: false, errors };
  return {
    ok: true,
    value: { isGymMachine: o.isGymMachine as boolean, name: o.name as string, exerciseIds: ids, confidence: o.confidence as number },
  };
}

const PHOTO_PATH = /^users\/([^/]+)\/gymMachines\/([A-Za-z0-9-]{1,64})\/(machine|sticker)\.jpg$/;

export function isOwnPhotoPath(path: string, uid: string): boolean {
  if (path.includes("..")) return false;
  const m = PHOTO_PATH.exec(path);
  return m !== null && m[1] === uid;
}
