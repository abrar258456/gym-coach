import { test } from "node:test";
import assert from "node:assert/strict";
import { parseRequest, PlanError } from "./request";
import { library, validInputs } from "./testSupport";

const good = () => ({ language: "fr", inputs: JSON.parse(JSON.stringify(validInputs)) });

function bad(raw: unknown) {
  try {
    parseRequest(raw, library);
  } catch (e) {
    assert.ok(e instanceof PlanError);
    assert.equal(e.code, "invalid-argument");
    return;
  }
  assert.fail("did not throw");
}

test("a good request parses", () => {
  const r = parseRequest(good(), library);
  assert.equal(r.language, "fr");
  assert.deepEqual(r.inputs.focusAreas, ["GLUTES", "BACK"]);
  assert.deepEqual(r.inputs.avoidExerciseIds, []);
});

test("null equipment is allowed", () => {
  const g = good();
  g.inputs.availableEquipment = null;
  assert.equal(parseRequest(g, library).inputs.availableEquipment, null);
});

test("rejects bad shapes", () => {
  bad(null);
  bad("x");
  bad({ language: "fr" });
  bad({ ...good(), language: "de" });
  bad({ ...good(), language: "EN" });
});

test("rejects unknown or lower-case enum tokens", () => {
  for (const [key, value] of [
    ["focusAreas", ["chest"]],
    ["focusAreas", ["WINGS"]],
    ["goals", ["FLY"]],
    ["injuries", ["lower_back_pain"]],
    ["injuries", ["HEAD_PAIN"]],
    ["focusAreas", "GLUTES"],
    ["goals", [1]],
  ] as const) {
    const g = good();
    (g.inputs as any)[key] = value;
    bad(g);
  }
});

test("rejects bad training days", () => {
  for (const d of [1, 4, "3", 2.5, null, undefined]) {
    const g = good();
    g.inputs.trainingDays = d as any;
    bad(g);
  }
});

test("rejects unknown ids and too many ids", () => {
  const g1 = good();
  g1.inputs.machineExerciseIds = ["nope"];
  bad(g1);
  const g2 = good();
  g2.inputs.avoidExerciseIds = ["nope"];
  bad(g2);
  const g3 = good();
  g3.inputs.machineExerciseIds = Array(201).fill("lat_pulldown");
  bad(g3);
});

test("rejects malformed equipment", () => {
  const ok = { dumbbellsMaxKg: 12, hasMats: true, hasBench: true, hasBands: false };
  for (const eq of [{}, { ...ok, dumbbellsMaxKg: "12" }, { ...ok, dumbbellsMaxKg: -1 }, { ...ok, hasMats: 1 }, "x", []]) {
    const g = good();
    g.inputs.availableEquipment = eq as any;
    bad(g);
  }
});

test("session minutes: 30, 45 or 60; missing or invalid reads as 60", () => {
  const minutes = (v: unknown) => {
    const g = good();
    if (v !== undefined) g.inputs.sessionMinutes = v;
    return parseRequest(g, library).inputs.sessionMinutes;
  };
  assert.equal(minutes(undefined), 60);
  assert.equal(minutes(30), 30);
  assert.equal(minutes(45), 45);
  assert.equal(minutes(60), 60);
  assert.equal(minutes(50), 60);
  assert.equal(minutes("30"), 60);
  assert.equal(minutes(null), 60);
});

test("age, height and weight are optional; missing reads as unknown", () => {
  const r = parseRequest(good(), library).inputs;
  assert.equal(r.age, null);
  assert.equal(r.heightCm, null);
  assert.equal(r.weightKg, null);
  const g = good();
  Object.assign(g.inputs, { age: 52, heightCm: 170, weightKg: 81.5 });
  const p = parseRequest(g, library).inputs;
  assert.deepEqual([p.age, p.heightCm, p.weightKg], [52, 170, 81.5]);
  const nulls = good();
  Object.assign(nulls.inputs, { age: null, heightCm: null, weightKg: null });
  assert.deepEqual([parseRequest(nulls, library).inputs.age, parseRequest(nulls, library).inputs.weightKg], [null, null]);
});

test("bad height or weight reads as unknown; nothing is rejected for them", () => {
  for (const [k, v] of [
    ["heightCm", 119], ["heightCm", 221], ["heightCm", "170"], ["heightCm", Number.NaN], ["heightCm", 170.5],
    ["weightKg", 29.9], ["weightKg", 250.1], ["weightKg", Number.POSITIVE_INFINITY], ["weightKg", "80"], ["weightKg", {}],
  ] as const) {
    const g = good();
    g.inputs[k] = v;
    assert.equal(parseRequest(g, library).inputs[k], null, `${k}=${String(v)}`);
  }
});

test("age out of range is clamped to 16-80; a non-number age reads as unknown", () => {
  for (const [v, expected] of [
    [15, 16], [85, 80], [81, 80], [40.5, 40], ["52", null], [Number.NaN, null], [Number.POSITIVE_INFINITY, null], [true, null],
  ] as const) {
    const g = good();
    g.inputs.age = v;
    assert.equal(parseRequest(g, library).inputs.age, expected, `age=${String(v)}`);
  }
});
