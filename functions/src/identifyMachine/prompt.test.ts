import { test } from "node:test";
import assert from "node:assert/strict";
import { buildPrompt } from "./prompt";

const cands = [
  { id: "lat_pulldown", nameEn: "Lat pulldown", primaryMuscles: ["lats", "biceps"] },
  { id: "face_pull", nameEn: "Face pull", primaryMuscles: ["rear_delts"] },
];

test("prompt lists every candidate and the language", () => {
  const p = buildPrompt("fr", cands, false);
  assert.ok(p.includes("lat_pulldown — Lat pulldown — lats, biceps"));
  assert.ok(p.includes("face_pull — Face pull — rear_delts"));
  assert.ok(p.includes("French"));
  assert.ok(buildPrompt("ar", cands, false).includes("Arabic"));
  assert.ok(buildPrompt("en", cands, false).includes("English"));
});

test("prompt mentions the sticker only with two photos", () => {
  assert.ok(buildPrompt("en", cands, true).toLowerCase().includes("sticker"));
  assert.ok(!buildPrompt("en", cands, false).toLowerCase().includes("sticker"));
});
