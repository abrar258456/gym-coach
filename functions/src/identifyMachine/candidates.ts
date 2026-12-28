export interface Candidate {
  id: string;
  nameEn: string;
  primaryMuscles: string[];
}

export interface LibraryExercise {
  id: string;
  equipment: string;
  primaryMuscles: string[];
  name: { en: string };
  finisherOnly?: boolean;
}

// Machines and cables are the only equipment a photo can identify; the finisher walk needs no machine to be confirmed.
export function candidates(library: LibraryExercise[]): Candidate[] {
  return library
    .filter((e) => (e.equipment === "MACHINE" || e.equipment === "CABLE") && e.finisherOnly !== true)
    .map((e) => ({ id: e.id, nameEn: e.name.en, primaryMuscles: e.primaryMuscles }));
}
