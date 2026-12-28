import { test } from "node:test";
import assert from "node:assert/strict";
import { filterLibrary } from "./filter";
import { library, validInputs } from "./testSupport";

const ids = (l: { id: string }[]) => l.map((e) => e.id);

test("warm-up cardio is warmupOnly and never in working or activation", () => {
  const f = filterLibrary(library, validInputs);
  assert.ok(f.warmupCardio.length > 0);
  assert.ok(f.warmupCardio.every((e) => e.warmupOnly));
  assert.ok(f.working.every((e) => !e.warmupOnly));
  assert.ok(f.activation.every((e) => !e.warmupOnly && (e.equipment === "MAT" || e.equipment === "BODYWEIGHT")));
  assert.ok(ids(f.activation).includes("cat_cow"));
});

test("only confirmed machines are offered", () => {
  const f = filterLibrary(library, validInputs);
  const machines = f.working.filter((e) => e.equipment === "MACHINE" || e.equipment === "CABLE");
  assert.deepEqual(ids(machines).sort(), ["hip_abduction_machine", "lat_pulldown"]);
  const none = filterLibrary(library, { ...validInputs, machineExerciseIds: [] });
  assert.ok(none.working.every((e) => e.equipment !== "MACHINE" && e.equipment !== "CABLE"));
});

test("injury avoids and avoidExerciseIds are excluded", () => {
  const withInjury = filterLibrary(library, { ...validInputs, injuries: ["LOWER_BACK_PAIN"] });
  const without = filterLibrary(library, { ...validInputs, injuries: [] });
  const avoided = library.filter((e) => e.avoidIf.includes("lower_back_pain") && !e.warmupOnly).map((e) => e.id);
  assert.ok(avoided.length > 0);
  for (const id of avoided) assert.ok(!ids(withInjury.working).includes(id));
  assert.ok(ids(without.working).length > ids(withInjury.working).length);
  const f = filterLibrary(library, { ...validInputs, avoidExerciseIds: ["clamshell"] });
  assert.ok(!ids(f.working).includes("clamshell"));
  assert.ok(!ids(f.activation).includes("clamshell"));
});

test("the finisher walk is never offered, even with a confirmed treadmill", () => {
  const f = filterLibrary(library, { ...validInputs, machineExerciseIds: [...validInputs.machineExerciseIds, "incline_treadmill_walk"] });
  for (const list of [f.warmupCardio, f.activation, f.working]) assert.ok(!ids(list).includes("incline_treadmill_walk"));
});
