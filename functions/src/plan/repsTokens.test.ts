import assert from "node:assert/strict";
import { test } from "node:test";
import { parseReps, repsFit } from "./repsTokens";

test("parses every grammar form", () => {
  assert.deepEqual(parseReps("8-12"), { kind: "reps", min: 8, max: 12, perSide: false });
  assert.deepEqual(parseReps("10"), { kind: "reps", min: 10, max: 10, perSide: false });
  assert.deepEqual(parseReps("10-12/side"), { kind: "reps", min: 10, max: 12, perSide: true });
  assert.deepEqual(parseReps("20-30s"), { kind: "seconds", min: 20, max: 30, perSide: false });
  assert.deepEqual(parseReps("30s"), { kind: "seconds", min: 30, max: 30, perSide: false });
  assert.deepEqual(parseReps("20-30s/side"), { kind: "seconds", min: 20, max: 30, perSide: true });
  assert.deepEqual(parseReps("5min"), { kind: "minutes", n: 5 });
});

test("rejects invalid tokens", () => {
  for (const s of [
    "12-8", "0", "abc", "", " 8-12", "8-12 ", "8 - 12", "-5", "8-", "101", "1-101",
    "4s", "3601s", "0min", "61min", "5min/side", "8-12/SIDE", "8-12x", "08-12", "8-12\n",
  ]) {
    assert.equal(parseReps(s), null, JSON.stringify(s));
  }
});

test("accepts boundaries", () => {
  assert.deepEqual(parseReps("1-100"), { kind: "reps", min: 1, max: 100, perSide: false });
  assert.deepEqual(parseReps("5-3600s"), { kind: "seconds", min: 5, max: 3600, perSide: false });
  assert.deepEqual(parseReps("60min"), { kind: "minutes", n: 60 });
});

test("fits per measure", () => {
  const tokenFor = {
    REPS: "8-12",
    REPS_PER_SIDE: "10-12/side",
    DURATION_SEC: "20-30s",
    DURATION_PER_SIDE_SEC: "20-30s/side",
  } as const;
  for (const [measure, text] of Object.entries(tokenFor)) {
    const token = parseReps(text)!;
    for (const m of Object.keys(tokenFor) as (keyof typeof tokenFor)[]) {
      assert.equal(repsFit(token, m, false), m === measure, `${text} vs ${m}`);
      assert.equal(repsFit(token, m, true), false, `${text} vs warm-up ${m}`);
    }
  }
});

test("minutes only fits warm-up only", () => {
  const minutes = parseReps("5min")!;
  for (const m of ["REPS", "REPS_PER_SIDE", "DURATION_SEC", "DURATION_PER_SIDE_SEC"] as const) {
    assert.equal(repsFit(minutes, m, false), false);
  }
  assert.equal(repsFit(minutes, "DURATION_SEC", true), true);
});
