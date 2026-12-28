import { test } from "node:test";
import assert from "node:assert/strict";
import { makeTakeDailySlot } from "./dailyCap";

function fakeDb() {
  const store = new Map<string, number>();
  const paths: string[] = [];
  const db = {
    doc: (path: string) => ({ path }),
    runTransaction: async (fn: (tx: any) => Promise<boolean>) =>
      fn({
        get: async (ref: { path: string }) => ({ get: () => store.get(ref.path) }),
        set: (ref: { path: string }, data: { count: number }) => {
          paths.push(ref.path);
          store.set(ref.path, data.count);
        },
      }),
  };
  return { db: db as any, store, paths };
}

test("counts per user, name and date up to the cap", async () => {
  const { db, paths } = fakeDb();
  const take = makeTakeDailySlot(db, "generatePlan", 2);
  assert.equal(await take("u1", "2026-11-01"), true);
  assert.equal(await take("u1", "2026-11-01"), true);
  assert.equal(await take("u1", "2026-11-01"), false);
  assert.equal(await take("u1", "2026-11-02"), true);
  assert.equal(await take("u2", "2026-11-01"), true);
  assert.equal(paths[0], "users/u1/usage/generatePlan-2026-11-01");
});

test("different counter names do not share a count", async () => {
  const { db } = fakeDb();
  const a = makeTakeDailySlot(db, "a", 1);
  const b = makeTakeDailySlot(db, "b", 1);
  assert.equal(await a("u1", "d"), true);
  assert.equal(await b("u1", "d"), true);
  assert.equal(await a("u1", "d"), false);
});
