import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { initializeApp, cert } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { validateLibrary } from "./libraryValidation";

const PROJECT_ID = "gymme-e8980";
const BATCH_SIZE = 400;

async function main(): Promise<void> {
  const args = process.argv.slice(2);
  const prod = args.includes("--prod");
  const fileIdx = args.indexOf("--file");
  const file = fileIdx >= 0 ? resolve(args[fileIdx + 1]) : resolve(__dirname, "../../library/exercises.json");
  const emulator = process.env.FIRESTORE_EMULATOR_HOST;

  if (!emulator && !prod) {
    console.error("Refusing to run: FIRESTORE_EMULATOR_HOST is not set. Pass --prod to write to the real project.");
    process.exit(1);
  }

  const library = JSON.parse(readFileSync(file, "utf8"));
  const errors = validateLibrary(library, true);
  if (errors.length > 0) {
    errors.forEach((e) => console.error(e));
    console.error(`${errors.length} validation error(s); nothing uploaded.`);
    process.exit(1);
  }

  initializeApp(emulator ? { projectId: PROJECT_ID } : { projectId: PROJECT_ID, credential: cert(require("../service-account.json")) });
  const db = getFirestore();

  const writes: Array<(b: FirebaseFirestore.WriteBatch) => void> = [];
  const ids = new Set<string>();
  for (const { avoidReason: _avoidReason, ...doc } of library.exercises) {
    ids.add(doc.id);
    writes.push((b) => b.set(db.collection("exercises").doc(doc.id), doc));
  }
  writes.push((b) => b.set(db.collection("meta").doc("library"), { libraryVersion: library.libraryVersion }));
  const existing = await db.collection("exercises").listDocuments();
  let deleted = 0;
  for (const ref of existing) {
    if (!ids.has(ref.id)) {
      deleted++;
      writes.push((b) => b.delete(ref));
    }
  }

  for (let i = 0; i < writes.length; i += BATCH_SIZE) {
    const batch = db.batch();
    writes.slice(i, i + BATCH_SIZE).forEach((w) => w(batch));
    await batch.commit();
  }
  console.log(`Uploaded ${ids.size} exercises (libraryVersion ${library.libraryVersion}), deleted ${deleted} stale.`);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
