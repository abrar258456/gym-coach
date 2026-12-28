import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { spawnSync } from "node:child_process";
import { strict as assert } from "node:assert";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";

const script = resolve(__dirname, "uploadExercises.ts");
const lib = JSON.parse(readFileSync(resolve(__dirname, "../../library/exercises.json"), "utf8"));

function runUpload(extra: string[] = [], env = process.env) {
  return spawnSync("npx", ["tsx", script, ...extra], { env, encoding: "utf8", shell: true });
}

async function main() {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, "run against the emulator");
  initializeApp({ projectId: "gymme-e8980" });
  const db = getFirestore();
  await db.collection("exercises").doc("old_one").set({ id: "old_one" });

  const r = runUpload();
  assert.equal(r.status, 0, `upload failed: ${r.stdout}${r.stderr}`);

  const snap = await db.collection("exercises").get();
  assert.equal(snap.size, lib.exercises.length, "doc count");
  const first = lib.exercises[0];
  assert.deepEqual((await db.collection("exercises").doc(first.id).get()).data()?.name, first.name);
  assert.equal((await db.collection("exercises").doc("old_one").get()).exists, false, "old_one deleted");
  assert.equal((await db.collection("meta").doc("library").get()).data()?.libraryVersion, lib.libraryVersion);
  assert.ok(snap.docs.every((d) => !("avoidReason" in d.data())), "no avoidReason");

  assert.deepEqual((await db.collection("exercises").doc("dumbbell_bench_press").get()).data()?.requires, ["bench"], "requires uploaded");

  const dir = mkdtempSync(join(tmpdir(), "up-"));
  function rejects(name: string, library: unknown, message: RegExp) {
    const p = join(dir, `${name}.json`);
    writeFileSync(p, JSON.stringify(library));
    const bad = runUpload(["--file", `"${p}"`]);
    assert.equal(bad.status, 1, `${name} must exit 1`);
    assert.match(bad.stderr, message);
  }
  rejects("dup", { ...lib, exercises: [lib.exercises[0], lib.exercises[0]] }, /duplicate id/);
  const typo = { ...lib.exercises[0], avoidIf: ["lower_back_pian"] };
  rejects("typo", { ...lib, exercises: [typo] }, new RegExp(`${typo.id}: unknown avoidIf token 'lower_back_pian'`));

  const badReq = { ...lib.exercises[0], requires: ["rack"] };
  rejects("badreq", { ...lib, exercises: [badReq] }, new RegExp(`${badReq.id}: unknown requires token 'rack'`));

  console.log("upload tests passed");
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
