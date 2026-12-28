import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { candidates } from "./candidates";

const library = JSON.parse(readFileSync(join(__dirname, "../../../library/exercises.json"), "utf8")).exercises;

test("candidates are exactly the MACHINE and CABLE exercises, without the finisher walk", () => {
  const expected = new Set(
    library
      .filter((e: any) => (e.equipment === "MACHINE" || e.equipment === "CABLE") && e.finisherOnly !== true)
      .map((e: any) => e.id),
  );
  const got = candidates(library);
  assert.equal(got.length, expected.size);
  assert.deepEqual(new Set(got.map((c) => c.id)), expected);
  assert.ok(got.length > 0);
  assert.ok(expected.has("lat_pulldown") && expected.has("face_pull"));
  assert.ok(!got.some((c) => c.id === "goblet_squat"));
  assert.ok(!got.some((c) => c.id === "incline_treadmill_walk"));
  const lat = got.find((c) => c.id === "lat_pulldown")!;
  assert.equal(typeof lat.nameEn, "string");
  assert.ok(Array.isArray(lat.primaryMuscles));
});

test("the guided-block machines and cables can be identified", () => {
  const ids = new Set(candidates(library).map((c) => c.id));
  for (const id of [
    "hack_squat", "smith_squat", "smith_hip_thrust", "incline_chest_press_machine", "chest_supported_row_machine",
    "rear_delt_fly_machine", "lying_leg_curl", "preacher_curl_machine", "knee_raise_station", "cable_wood_chop",
    "kneeling_cable_crunch", "overhead_cable_triceps_extension",
  ]) {
    assert.ok(ids.has(id), id);
  }
});
