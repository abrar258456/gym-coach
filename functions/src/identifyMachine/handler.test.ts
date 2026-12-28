import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { identify, IdentifyError, type Deps } from "./handler";

const library = JSON.parse(readFileSync(join(__dirname, "../../../library/exercises.json"), "utf8")).exercises;
const P1 = "users/u1/gymMachines/m1/machine.jpg";
const P2 = "users/u1/gymMachines/m1/sticker.jpg";
const NONE = { name: "", exerciseIds: [], confidence: 0, needsConfirmation: true };
const goodAnswer = { isGymMachine: true, name: "Lat pulldown", exerciseIds: ["face_pull", "lat_pulldown"], confidence: 0.8 };

function makeDeps(answers: unknown[], over: Partial<Deps> = {}) {
  const calls: { previousErrors?: string[]; n: number }[] = [];
  const deps: Deps = {
    readPhoto: async () => Buffer.from("jpg"),
    ask: async (images, _l, _c, previousErrors) => {
      calls.push({ previousErrors, n: images.length });
      return answers[calls.length - 1];
    },
    takeDailySlot: async () => true,
    library,
    today: () => "2026-10-31",
    ...over,
  };
  return { deps, calls };
}

async function code(p: Promise<unknown>) {
  try {
    await p;
  } catch (e) {
    assert.ok(e instanceof IdentifyError);
    return e.code;
  }
  assert.fail("did not throw");
}

test("invalid input is invalid-argument", async () => {
  const { deps, calls } = makeDeps([goodAnswer]);
  assert.equal(await code(identify(deps, "u1", { photoPaths: ["users/u2/gymMachines/m1/machine.jpg"], language: "en" })), "invalid-argument");
  assert.equal(await code(identify(deps, "u1", { photoPaths: [], language: "en" })), "invalid-argument");
  assert.equal(await code(identify(deps, "u1", { photoPaths: [P1, P2, P1], language: "en" })), "invalid-argument");
  assert.equal(await code(identify(deps, "u1", { photoPaths: [P1], language: "de" as any })), "invalid-argument");
  assert.equal(await code(identify(deps, "u1", { photoPaths: "x" as any, language: "en" })), "invalid-argument");
  assert.equal(calls.length, 0);
});

test("cap reached", async () => {
  const { deps, calls } = makeDeps([goodAnswer], { takeDailySlot: async () => false });
  assert.equal(await code(identify(deps, "u1", { photoPaths: [P1], language: "en" })), "resource-exhausted");
  assert.equal(calls.length, 0);
});

test("photo over 5 MB", async () => {
  const { deps, calls } = makeDeps([goodAnswer], { readPhoto: async () => Buffer.alloc(5 * 1024 * 1024 + 1) });
  assert.equal(await code(identify(deps, "u1", { photoPaths: [P1], language: "en" })), "invalid-argument");
  assert.equal(calls.length, 0);
});

test("valid answer keeps model order", async () => {
  const { deps, calls } = makeDeps([goodAnswer]);
  const r = await identify(deps, "u1", { photoPaths: [P1, P2], language: "en" });
  assert.deepEqual(r, { name: "Lat pulldown", exerciseIds: ["face_pull", "lat_pulldown"], confidence: 0.8, needsConfirmation: true });
  assert.equal(calls[0].n, 2);
});

test("invalid then valid retries once with errors", async () => {
  const { deps, calls } = makeDeps([{ ...goodAnswer, exerciseIds: ["bench_press_barbell"] }, goodAnswer]);
  const r = await identify(deps, "u1", { photoPaths: [P1], language: "en" });
  assert.equal(r.exerciseIds.length, 2);
  assert.equal(calls.length, 2);
  assert.equal(calls[0].previousErrors, undefined);
  assert.ok(calls[1].previousErrors && calls[1].previousErrors.length > 0);
});

test("invalid twice is not recognised", async () => {
  const bad = { ...goodAnswer, confidence: 5 };
  const { deps, calls } = makeDeps([bad, bad]);
  assert.deepEqual(await identify(deps, "u1", { photoPaths: [P1], language: "en" }), NONE);
  assert.equal(calls.length, 2);
});

test("refusal and non-machine are not recognised", async () => {
  const a = makeDeps(["refusal"]);
  assert.deepEqual(await identify(a.deps, "u1", { photoPaths: [P1], language: "en" }), NONE);
  assert.equal(a.calls.length, 1);
  const b = makeDeps([{ isGymMachine: false, name: "", exerciseIds: [], confidence: 0.9 }]);
  assert.deepEqual(await identify(b.deps, "u1", { photoPaths: [P1], language: "en" }), NONE);
});
