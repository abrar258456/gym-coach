// Firestore security rules for owners and groups. Run with `npm run test-rules` (starts the emulator).
import { after, before, beforeEach, describe, test } from "node:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import firebase from "firebase/compat/app";
import "firebase/compat/firestore";
import { assertFails, assertSucceeds, initializeTestEnvironment, type RulesTestEnvironment } from "@firebase/rules-unit-testing";

let env: RulesTestEnvironment;
const HOUR = 3600 * 1000;
const CODE = "ABC234";
const NEW_CODE = "XYZ789";

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-gymme",
    firestore: { rules: readFileSync(join(__dirname, "../../firestore.rules"), "utf8") },
  });
});
after(async () => { await env?.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

const db = (uid: string) => env.authenticatedContext(uid).firestore();
const nobody = () => env.unauthenticatedContext().firestore();
const later = (hours = 47) => new Date(Date.now() + hours * HOUR);
const arrayUnion = (uid: string) => firebase.firestore.FieldValue.arrayUnion(uid);
const arrayRemove = (uid: string) => firebase.firestore.FieldValue.arrayRemove(uid);
const challenge = { type: "TOGETHER", target: 20 };
const group = (members: string[], extra: Record<string, unknown> = {}) => ({
  name: "Team", members, createdAt: Date.now(), inviteCode: CODE, inviteExpiresAt: later(), challenge, ...extra,
});
const card = (extra: Record<string, unknown> = {}) => ({
  name: "Sara", streakWeeks: 2, workoutsThisMonth: 5, month: "2026-12", prCount: 1, weekStart: "2026-12-28",
  weekDone: 1, weekPlanned: 3, activeWeeks: ["2026-12-28"], joinedWeek: "2026-12-28", updatedAt: Date.now(), ...extra,
});
const event = (uid: string, type: string, params: Record<string, unknown>, createdAt: unknown = Date.now()) => ({ type, uid, params, createdAt });

async function seed(data: Record<string, Record<string, unknown>>) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    for (const [path, value] of Object.entries(data)) await ctx.firestore().doc(path).set(value);
  });
}
const seedGroup = (members: string[], extra: Record<string, unknown> = {}) =>
  seed({ "groups/g": group(members, extra), [`groupInvites/${CODE}`]: { groupId: "g" } });

/** The batch the app sends: me appended, my card and the JOINED event. */
function joinAs(uid: string, members: string[], code: string | null = CODE) {
  const fs = db(uid);
  const batch = fs.batch();
  batch.update(fs.doc("groups/g"), code ? { members, join: { uid, code } } : { members });
  batch.set(fs.doc(`groups/g/cards/${uid}`), card());
  batch.set(fs.doc(`groups/g/activity/joined-${uid}`), event(uid, "JOINED", {}));
  return batch.commit();
}

describe("owner data", () => {
  test("only the owner reads and writes their data; usage is read-only", async () => {
    await assertSucceeds(db("a").doc("users/a").set({ name: "A" }));
    await assertSucceeds(db("a").doc("users/a/sessions/s").set({ x: 1 }));
    await assertFails(db("b").doc("users/a").get());
    await assertFails(db("b").doc("users/a/sessions/s").get());
    await seed({ "users/a/usage/d": { count: 1 } });
    await assertSucceeds(db("a").doc("users/a/usage/d").get());
    await assertFails(db("a").doc("users/a/usage/d").set({ count: 0 }));
  });

  test("members of my group still cannot read my private data", async () => {
    await seedGroup(["a", "b"]);
    await seed({ "users/a/sessions/s": { x: 1 }, "users/a/bodyMetrics/m": { weightKg: 60 } });
    await assertFails(db("b").doc("users/a/sessions/s").get());
    await assertFails(db("b").doc("users/a/bodyMetrics/m").get());
  });
});

describe("create and read", () => {
  test("group, code, card and event in one batch", async () => {
    const fs = db("a");
    const batch = fs.batch();
    batch.set(fs.doc("groups/g"), group(["a"]));
    batch.set(fs.doc(`groupInvites/${CODE}`), { groupId: "g" });
    batch.set(fs.doc("groups/g/cards/a"), card());
    batch.set(fs.doc("groups/g/activity/joined-a"), event("a", "JOINED", {}));
    await assertSucceeds(batch.commit());
  });

  test("bad groups are refused", async () => {
    const bad = [
      group(["a", "b"]), group(["b"]), group(["a"], { name: "" }), group(["a"], { name: "x".repeat(31) }),
      group(["a"], { inviteExpiresAt: later(60) }), group(["a"], { inviteCode: "abc" }),
      group(["a"], { challenge: { type: "HEAVIEST", target: 1 } }), group(["a"], { extra: 1 }),
    ];
    for (const g of bad) await assertFails(db("a").doc("groups/g").set(g));
    await assertFails(nobody().doc("groups/g").set(group([])));
  });

  test("members read and find the group, strangers do not", async () => {
    await seedGroup(["a", "b"]);
    await assertSucceeds(db("b").doc("groups/g").get());
    await assertSucceeds(db("b").collection("groups").where("members", "array-contains", "b").get());
    await assertFails(db("z").doc("groups/g").get());
    await assertFails(db("z").collection("groups").get());
  });
});

describe("codes", () => {
  test("a signed-in user looks one up but cannot list them", async () => {
    await seedGroup(["a"]);
    await assertSucceeds(db("z").doc(`groupInvites/${CODE}`).get());
    await assertFails(db("z").collection("groupInvites").get());
    await assertFails(nobody().doc(`groupInvites/${CODE}`).get());
  });

  function renew(uid: string, code = NEW_CODE, hours = 47) {
    const fs = db(uid);
    const batch = fs.batch();
    batch.update(fs.doc("groups/g"), { inviteCode: code, inviteExpiresAt: later(hours) });
    batch.set(fs.doc(`groupInvites/${code}`), { groupId: "g" });
    batch.delete(fs.doc(`groupInvites/${CODE}`));
    return batch.commit();
  }

  test("any member replaces the code; the old one stops working", async () => {
    await seedGroup(["a", "b"]);
    await assertSucceeds(renew("b"));
    await assertFails(joinAs("c", ["a", "b", "c"], CODE));
    await assertSucceeds(joinAs("c", ["a", "b", "c"], NEW_CODE));
  });

  test("strangers, long validity and other groups' codes are refused", async () => {
    await seedGroup(["a", "b"]);
    await assertFails(renew("z"));
    await assertFails(renew("a", NEW_CODE, 60));
    await assertFails(db("a").doc(`groupInvites/${NEW_CODE}`).set({ groupId: "g" }));
    await assertFails(db("z").doc(`groupInvites/${CODE}`).set({ groupId: "z" }));
    await assertFails(db("z").doc(`groupInvites/${CODE}`).delete());
  });
});

describe("join", () => {
  test("several people join with one code, up to 8", async () => {
    await seedGroup(["a"]);
    const members = ["a"];
    for (const uid of ["b", "c", "d", "e", "f", "g", "h"]) {
      members.push(uid);
      await assertSucceeds(joinAs(uid, [...members]));
    }
    await assertFails(joinAs("i", [...members, "i"]));
  });

  test("wrong, missing, cancelled or expired codes are refused", async () => {
    await seedGroup(["a"]);
    await assertFails(joinAs("b", ["a", "b"], NEW_CODE));
    await assertFails(joinAs("b", ["a", "b"], null));
    await seedGroup(["a"], { inviteExpiresAt: later(-1) });
    await assertFails(joinAs("b", ["a", "b"]));
    await seedGroup(["a"], { inviteCode: null, inviteExpiresAt: null });
    await assertFails(joinAs("b", ["a", "b"]));
    await assertFails(db("b").doc("groups/g").update({ members: ["a", "b"], join: { uid: "b", code: null } }));
  });

  test("somebody else's join cannot be reused", async () => {
    await seedGroup(["a", "b"], { join: { uid: "b", code: CODE } });
    await assertFails(joinAs("c", ["a", "b", "c"], null));
  });

  test("only myself, at the end, changing nothing else", async () => {
    await seedGroup(["a"]);
    await assertFails(joinAs("b", ["a", "c"]));
    await assertFails(joinAs("b", ["b", "a"]));
    await assertFails(joinAs("b", ["b"]));
    await assertFails(db("b").doc("groups/g").update({ members: ["a", "b"], join: { uid: "b", code: CODE }, name: "Mine" }));
  });
});

describe("leave, remove, delete", () => {
  function leave(uid: string, members: string[]) {
    const fs = db(uid);
    const batch = fs.batch();
    batch.delete(fs.doc(`groups/g/cards/${uid}`));
    batch.update(fs.doc("groups/g"), { members });
    return batch.commit();
  }

  function remove(uid: string, target: string, members: string[]) {
    const fs = db(uid);
    const batch = fs.batch();
    batch.update(fs.doc("groups/g"), { members, inviteCode: null, inviteExpiresAt: null });
    batch.delete(fs.doc(`groupInvites/${CODE}`));
    batch.delete(fs.doc(`groups/g/cards/${target}`));
    return batch.commit();
  }

  test("a member leaves and loses access", async () => {
    await seedGroup(["a", "b", "c"]);
    await seed({ "groups/g/cards/b": card() });
    await assertSucceeds(leave("b", ["a", "c"]));
    await assertFails(db("b").doc("groups/g").get());
    await assertFails(db("b").collection("groups/g/cards").get());
  });

  test("the first member removes somebody, who cannot return with the old code", async () => {
    await seedGroup(["a", "b", "c"]);
    await seed({ "groups/g/cards/b": card() });
    await assertSucceeds(remove("a", "b", ["a", "c"]));
    await assertFails(joinAs("b", ["a", "c", "b"]));
  });

  test("nobody else removes people, and only one at a time", async () => {
    await seedGroup(["a", "b", "c"]);
    await assertFails(remove("b", "c", ["a", "b"]));
    await assertFails(remove("b", "a", ["b", "c"]));
    await assertFails(remove("a", "b", ["a"]));
    await assertFails(remove("a", "b", ["a", "z"]));
    await assertFails(db("a").doc("groups/g").update({ members: ["a", "c"] }));
  });

  test("the last member leaves an empty group that nobody can delete, reopen or read", async () => {
    await seedGroup(["a"]);
    await seed({ "groups/g/activity/old": event("a", "JOINED", {}) });
    await assertFails(db("a").doc("groups/g").delete());
    await assertFails(leave("a", [])); // the code must go too
    const fs = db("a");
    const batch = fs.batch();
    batch.delete(fs.doc("groups/g/cards/a"));
    batch.delete(fs.doc(`groupInvites/${CODE}`));
    batch.update(fs.doc("groups/g"), { members: arrayRemove("a"), inviteCode: null, inviteExpiresAt: null });
    await assertSucceeds(batch.commit());
    await assertFails(db("z").doc("groups/g").set(group(["z"])));
    await assertFails(joinAs("z", ["z"]));
    await assertFails(db("a").doc("groups/g").get());
    await assertFails(db("z").doc("groups/g/activity/old").get());
  });

  test("a code document deleted by a member blocks neither removal, renewal nor the last leave", async () => {
    await seedGroup(["a", "b", "c"]);
    await assertSucceeds(db("b").doc(`groupInvites/${CODE}`).delete());
    const fs = db("a");
    const renewal = fs.batch();
    renewal.update(fs.doc("groups/g"), { inviteCode: NEW_CODE, inviteExpiresAt: later() });
    renewal.set(fs.doc(`groupInvites/${NEW_CODE}`), { groupId: "g" });
    renewal.delete(fs.doc(`groupInvites/${CODE}`));
    await assertSucceeds(renewal.commit());
    await assertSucceeds(remove("a", "b", ["a", "c"])); // its CODE document is already gone
  });

  test("a code taken over by another group does not protect somebody from removal", async () => {
    await seedGroup(["a", "b"]);
    await seed({ "groups/other": group(["b"]), [`groupInvites/${CODE}`]: { groupId: "other" } });
    const fs = db("a");
    const batch = fs.batch();
    batch.update(fs.doc("groups/g"), { members: arrayRemove("b"), inviteCode: null, inviteExpiresAt: null });
    batch.delete(fs.doc("groups/g/cards/b"));
    await assertSucceeds(batch.commit());
    await assertFails(db("b").doc("groups/g").get());
  });

  test("the array operations the app sends are accepted", async () => {
    await seedGroup(["a", "c"]);
    await assertSucceeds(db("b").doc("groups/g").update({ members: arrayUnion("b"), join: { uid: "b", code: CODE } }));
    await assertSucceeds(db("c").doc("groups/g").update({ members: arrayRemove("c") }));
    await assertSucceeds(db("a").doc("groups/g").update({ members: arrayRemove("b"), inviteCode: null, inviteExpiresAt: null }));
  });
});

describe("challenge", () => {
  test("members change it, within limits; strangers cannot", async () => {
    await seedGroup(["a", "b"]);
    await assertSucceeds(db("b").doc("groups/g").update({ challenge: { type: "STREAK", target: 4 } }));
    await assertFails(db("b").doc("groups/g").update({ challenge: { type: "STREAK", target: 0 } }));
    await assertFails(db("b").doc("groups/g").update({ challenge: { type: "X", target: 4 } }));
    await assertFails(db("b").doc("groups/g").update({ challenge, name: "Other" }));
    await assertFails(db("z").doc("groups/g").update({ challenge }));
  });
});

describe("cards", () => {
  test("members read all cards and write only their own", async () => {
    await seedGroup(["a", "b"]);
    await seed({ "groups/g/cards/a": card() });
    await assertSucceeds(db("b").collection("groups/g/cards").get());
    await assertSucceeds(db("b").doc("groups/g/cards/b").set(card()));
    await assertFails(db("b").doc("groups/g/cards/a").set(card()));
    await assertFails(db("b").doc("groups/g/cards/a").delete());
    await assertFails(db("z").collection("groups/g/cards").get());
    await assertFails(db("z").doc("groups/g/cards/z").set(card()));
  });

  test("private or oversized fields are refused", async () => {
    await seedGroup(["a"]);
    await assertFails(db("a").doc("groups/g/cards/a").set(card({ weightKg: 60 })));
    await assertFails(db("a").doc("groups/g/cards/a").set(card({ activeWeeks: Array(27).fill("2026-12-28") })));
    await assertFails(db("a").doc("groups/g/cards/a").set(card({ prCount: "80 kg" })));
  });
});

describe("activity", () => {
  test("members post every known type and nothing can be changed", async () => {
    await seedGroup(["a", "b"]);
    const good: [string, Record<string, unknown>][] = [
      ["WORKOUT_DONE", { exercises: 6, minutes: 42 }], ["RECORD", { exerciseId: "goblet_squat" }],
      ["CHALLENGE_SET", { challenge: "STREAK", target: 4 }], ["CHALLENGE_DONE", { challenge: "TOGETHER", target: 20 }],
      ["CHEER", { toUid: "b", kind: "FIRE" }],
    ];
    for (const [type, params] of good) await assertSucceeds(db("a").doc(`groups/g/activity/${type}`).set(event("a", type, params)));
    await assertSucceeds(db("b").collection("groups/g/activity").orderBy("createdAt", "desc").limit(50).get());
    await assertFails(db("a").doc("groups/g/activity/RECORD").set(event("a", "RECORD", { exerciseId: "x" })));
    await assertFails(db("a").doc("groups/g/activity/RECORD").delete());
  });

  test("weights, other people's names, unknown types and far-future dates are refused", async () => {
    await seedGroup(["a", "b"]);
    const ref = db("a").doc("groups/g/activity/x");
    await assertFails(ref.set(event("a", "RECORD", { exerciseId: "x", weightKg: 80 })));
    await assertFails(ref.set(event("b", "JOINED", {})));
    await assertFails(ref.set(event("a", "CHAT", { text: "hi" })));
    await assertFails(ref.set(event("a", "CHEER", { toUid: "b", kind: "INSULT" })));
    await assertFails(ref.set(event("a", "JOINED", {}, Date.now() + 72 * HOUR)));
    await assertFails(db("z").doc("groups/g/activity/x").set(event("z", "JOINED", {})));
    await assertFails(db("z").collection("groups/g/activity").get());
  });
});
