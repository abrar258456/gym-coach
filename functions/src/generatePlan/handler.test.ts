import { test } from "node:test";
import assert from "node:assert/strict";
import { generate, type Deps } from "./handler";
import { PlanError } from "./request";
import { library, validInputs, validDays } from "./testSupport";

const request = { language: "en", inputs: validInputs };
const goodAnswer = { days: validDays, coachNote: "You can do this. Focus on form." };
const badAnswer = { days: [validDays[0]], coachNote: "x" };

function makeDeps(answers: unknown[], over: Partial<Deps> = {}) {
  const calls: { prompt: string }[] = [];
  const deps: Deps = {
    library,
    ask: async (prompt) => {
      calls.push({ prompt });
      const a = answers[calls.length - 1];
      if (a instanceof Error) throw a;
      return a;
    },
    takeDailySlot: async () => true,
    today: () => "2026-11-01",
    ...over,
  };
  return { deps, calls };
}

async function code(p: Promise<unknown>) {
  try {
    await p;
  } catch (e) {
    assert.ok(e instanceof PlanError);
    return e.code;
  }
  assert.fail("did not throw");
}

test("invalid request is invalid-argument and asks nothing", async () => {
  const { deps, calls } = makeDeps([goodAnswer]);
  assert.equal(await code(generate(deps, "u1", { language: "de", inputs: validInputs })), "invalid-argument");
  assert.equal(calls.length, 0);
});

test("cap reached", async () => {
  const { deps, calls } = makeDeps([goodAnswer], { takeDailySlot: async () => false });
  assert.equal(await code(generate(deps, "u1", request)), "resource-exhausted");
  assert.equal(calls.length, 0);
});

test("a valid first answer names the days", async () => {
  const { deps, calls } = makeDeps([goodAnswer]);
  const r: any = await generate(deps, "u1", request);
  assert.equal(r.fallback, false);
  assert.deepEqual(r.days.map((d: any) => d.name), ["Full body A", "Full body B", "Full body C"]);
  assert.deepEqual(r.days[0].warmup, validDays[0].warmup);
  assert.equal(r.coachNote, goodAnswer.coachNote);
  assert.equal(calls.length, 1);
});

test("invalid then valid: the retry gets the errors", async () => {
  const { deps, calls } = makeDeps([badAnswer, goodAnswer]);
  const r: any = await generate(deps, "u1", request);
  assert.equal(r.fallback, false);
  assert.equal(calls.length, 2);
  assert.doesNotMatch(calls[0].prompt, /rejected/);
  assert.match(calls[1].prompt, /plan has 1 days, profile has 3 training days/);
});

test("a structure failure is an invalid answer, not a crash", async () => {
  const { deps, calls } = makeDeps([{ days: "x" }, goodAnswer]);
  const r: any = await generate(deps, "u1", request);
  assert.equal(r.fallback, false);
  assert.equal(calls.length, 2);
  const again = makeDeps([null, 42]);
  assert.deepEqual(await generate(again.deps, "u1", request), { fallback: true });
});

test("invalid twice gives the fallback", async () => {
  const { deps, calls } = makeDeps([badAnswer, badAnswer]);
  assert.deepEqual(await generate(deps, "u1", request), { fallback: true });
  assert.equal(calls.length, 2);
});

test("a refusal gives the fallback at once, without a retry", async () => {
  const { deps, calls } = makeDeps(["refusal", goodAnswer]);
  assert.deepEqual(await generate(deps, "u1", request), { fallback: true });
  assert.equal(calls.length, 1);
});

test("no retry when less than 40 s of the budget remain", async () => {
  let t = 0;
  const { deps, calls } = makeDeps([badAnswer, goodAnswer], { now: () => (t += 75_000) });
  assert.deepEqual(await generate(deps, "u1", request), { fallback: true });
  assert.equal(calls.length, 1);
});

test("attempts get the remaining budget as their timeout", async () => {
  let t = 0;
  const timeouts: number[] = [];
  const { deps, calls } = makeDeps([badAnswer, goodAnswer], {
    now: () => t,
    ask: async (_p, _s, timeoutMs) => {
      timeouts.push(timeoutMs);
      t += 50_000;
      return timeouts.length === 1 ? badAnswer : goodAnswer;
    },
  });
  const r = await generate(deps, "u1", request);
  assert.equal(r.fallback, false);
  assert.deepEqual(timeouts, [100_000, 55_000]);
});

test("a coach note over 600 characters is an invalid answer", async () => {
  const { deps, calls } = makeDeps([{ ...goodAnswer, coachNote: "x".repeat(601) }, goodAnswer]);
  const r = await generate(deps, "u1", request);
  assert.equal(r.fallback, false);
  assert.equal(calls.length, 2);
  assert.match(calls[1].prompt, /coachNote/);
});

test("Claude error on the first call is unavailable", async () => {
  const { deps } = makeDeps([new Error("boom")]);
  assert.equal(await code(generate(deps, "u1", request)), "unavailable");
});

test("Claude error on the retry gives the fallback", async () => {
  const { deps } = makeDeps([badAnswer, new Error("boom")]);
  assert.deepEqual(await generate(deps, "u1", request), { fallback: true });
});

test("no usable exercises gives the fallback without asking", async () => {
  const { deps, calls } = makeDeps([goodAnswer]);
  const none = { ...validInputs, avoidExerciseIds: library.map((e) => e.id) };
  assert.deepEqual(await generate(deps, "u1", { language: "en", inputs: none }), { fallback: true });
  assert.equal(calls.length, 0);
});
