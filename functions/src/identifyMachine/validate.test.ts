import { test } from "node:test";
import assert from "node:assert/strict";
import { validateAnswer, isOwnPhotoPath } from "./validate";

const allowed = new Set(["lat_pulldown", "face_pull", "leg_press", "chest_press_machine", "seated_row", "x5"]);
const good = { isGymMachine: true, name: "Lat pulldown", exerciseIds: ["lat_pulldown", "face_pull"], confidence: 0.9 };

test("accepts a good answer", () => {
  const r = validateAnswer(good, allowed);
  assert.equal(r.ok, true);
  if (r.ok) assert.deepEqual(r.value, good);
});

test("rejects bad answers", () => {
  const bad: unknown[] = [
    { ...good, exerciseIds: ["bench_press_barbell"] },
    { ...good, exerciseIds: ["lat_pulldown", "lat_pulldown"] },
    { ...good, exerciseIds: ["lat_pulldown", "face_pull", "leg_press", "chest_press_machine", "seated_row"] },
    { ...good, confidence: 1.2 },
    { ...good, confidence: -0.1 },
    { ...good, exerciseIds: "lat_pulldown" },
    { ...good, name: "" },
    { ...good, isGymMachine: "yes" },
    "just a string",
    null,
    {},
  ];
  for (const b of bad) {
    const r = validateAnswer(b, allowed);
    assert.equal(r.ok, false, JSON.stringify(b));
    if (!r.ok) assert.ok(r.errors.length > 0);
  }
});

test("empty name is fine when not a gym machine", () => {
  const r = validateAnswer({ isGymMachine: false, name: "", exerciseIds: [], confidence: 0.1 }, allowed);
  assert.equal(r.ok, true);
});

test("isOwnPhotoPath", () => {
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/abc-123/machine.jpg", "u1"), true);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/abc-123/sticker.jpg", "u1"), true);
  assert.equal(isOwnPhotoPath("users/u2/gymMachines/abc-123/machine.jpg", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/../machine.jpg", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/abc/../x/machine.jpg", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/abc-123/photo.png", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/abc-123/x/machine.jpg", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/a_b/machine.jpg", "u1"), false);
  assert.equal(isOwnPhotoPath("users/u1/gymMachines/" + "a".repeat(65) + "/machine.jpg", "u1"), false);
});
