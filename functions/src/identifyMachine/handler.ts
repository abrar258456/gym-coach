import { candidates, type Candidate, type LibraryExercise } from "./candidates";
import { validateAnswer, isOwnPhotoPath } from "./validate";
import type { Language } from "./prompt";

export type ErrorCode = "invalid-argument" | "resource-exhausted";

export class IdentifyError extends Error {
  constructor(public readonly code: ErrorCode, message: string = code) {
    super(message);
  }
}

export interface Request {
  photoPaths: string[];
  language: Language;
}

export interface Response {
  name: string;
  exerciseIds: string[];
  confidence: number;
  needsConfirmation: true;
}

export interface Deps {
  readPhoto(path: string): Promise<Buffer>;
  ask(images: Buffer[], language: Language, candidates: Candidate[], previousErrors?: string[]): Promise<unknown | "refusal">;
  takeDailySlot(uid: string, utcDate: string): Promise<boolean>;
  library: LibraryExercise[];
  today(): string;
}

const MAX_PHOTO_BYTES = 5 * 1024 * 1024;
const NOT_RECOGNISED: Response = { name: "", exerciseIds: [], confidence: 0, needsConfirmation: true };
const LANGUAGES = ["en", "fr", "ar"];

export async function identify(deps: Deps, uid: string, request: Request): Promise<Response> {
  const { photoPaths, language } = request ?? ({} as Request);
  if (!Array.isArray(photoPaths) || photoPaths.length < 1 || photoPaths.length > 2) {
    throw new IdentifyError("invalid-argument", "send one or two photos");
  }
  if (!photoPaths.every((p) => typeof p === "string" && isOwnPhotoPath(p, uid))) {
    throw new IdentifyError("invalid-argument", "invalid photo path");
  }
  if (!LANGUAGES.includes(language)) throw new IdentifyError("invalid-argument", "unsupported language");

  const images: Buffer[] = [];
  for (const p of photoPaths) {
    const bytes = await deps.readPhoto(p);
    if (bytes.length > MAX_PHOTO_BYTES) throw new IdentifyError("invalid-argument", "photo too large");
    images.push(bytes);
  }

  if (!(await deps.takeDailySlot(uid, deps.today()))) {
    throw new IdentifyError("resource-exhausted", "daily limit reached");
  }

  const list = candidates(deps.library);
  const allowed = new Set(list.map((c) => c.id));

  let previousErrors: string[] | undefined;
  for (let attempt = 0; attempt < 2; attempt++) {
    const raw = await deps.ask(images, language, list, previousErrors);
    if (raw === "refusal") return NOT_RECOGNISED;
    const result = validateAnswer(raw, allowed);
    if (result.ok) {
      const a = result.value;
      if (!a.isGymMachine) return NOT_RECOGNISED;
      return { name: a.name, exerciseIds: a.exerciseIds, confidence: a.confidence, needsConfirmation: true };
    }
    previousErrors = result.errors;
  }
  return NOT_RECOGNISED;
}
