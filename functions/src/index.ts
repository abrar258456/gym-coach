import { onCall, HttpsError } from "firebase-functions/v2/https";
import { defineSecret, defineString } from "firebase-functions/params";
import { getApps, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { identify, IdentifyError, type Request } from "./identifyMachine/handler";
import { makeAsk } from "./identifyMachine/claudeClient";
import { generate, PlanError } from "./generatePlan/handler";
import { makeAsk as makePlanAsk } from "./generatePlan/claudeClient";
import { makeTakeDailySlot } from "./usage/dailyCap";

// Deploy/emulator wiring check. No auth, no secrets, no AI calls.
export const health = onCall(() => ({ ok: true }));

const anthropicKey = defineSecret("ANTHROPIC_API_KEY");
const identifyModel = defineString("IDENTIFY_MACHINE_MODEL", { default: "claude-opus-5-5" });

// Spec goal 11: 20 identifyMachine calls per user per UTC day.
const DAILY_CAP = 20;

export const identifyMachine = onCall(
  { region: "europe-west1", secrets: [anthropicKey], timeoutSeconds: 60, memory: "512MiB" },
  async (req) => {
    const uid = req.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "Sign in first.");
    if (getApps().length === 0) initializeApp();
    const db = getFirestore();
    const bucket = getStorage().bucket();
    const key = anthropicKey.value();
    if (!key) throw new HttpsError("unavailable", "Machine recognition is not configured.");
    const ask = makeAsk(key, identifyModel.value());
    const library = JSON.parse(readFileSync(join(__dirname, "exercises.json"), "utf8")).exercises;

    try {
      return await identify(
        {
          readPhoto: async (path) => (await bucket.file(path).download())[0],
          ask: async (...args) => {
            try {
              return await ask(...args);
            } catch (e) {
              console.error("identifyMachine: Claude call failed", e instanceof Error ? e.name : "unknown");
              throw new HttpsError("unavailable", "Machine recognition is unavailable right now.");
            }
          },
          takeDailySlot: makeTakeDailySlot(db, "identifyMachine", DAILY_CAP),
          library,
          today: () => new Date().toISOString().slice(0, 10),
        },
        uid,
        req.data as Request,
      );
    } catch (e) {
      if (e instanceof IdentifyError) throw new HttpsError(e.code, e.message);
      throw e;
    }
  },
);

const generatePlanModel = defineString("GENERATE_PLAN_MODEL", { default: "claude-opus-5-5" });

// Spec goal 3: 10 generatePlan calls per user per UTC day.
const PLAN_DAILY_CAP = 10;

export const generatePlan = onCall(
  { region: "europe-west1", secrets: [anthropicKey], timeoutSeconds: 120, memory: "512MiB" },
  async (req) => {
    const uid = req.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "Sign in first.");
    if (getApps().length === 0) initializeApp();
    const db = getFirestore();
    const key = anthropicKey.value();
    if (!key) throw new HttpsError("unavailable", "Plan generation is not configured.");
    const ask = makePlanAsk(key, generatePlanModel.value());
    const library = JSON.parse(readFileSync(join(__dirname, "exercises.json"), "utf8")).exercises;

    try {
      return await generate(
        {
          library,
          ask: async (...args) => {
            try {
              return await ask(...args);
            } catch (e) {
              console.error("generatePlan: Claude call failed", e instanceof Error ? e.name : "unknown");
              throw new HttpsError("unavailable", "Plan generation is unavailable right now.");
            }
          },
          takeDailySlot: makeTakeDailySlot(db, "generatePlan", PLAN_DAILY_CAP),
          today: () => new Date().toISOString().slice(0, 10),
        },
        uid,
        req.data,
      );
    } catch (e) {
      if (e instanceof PlanError) throw new HttpsError(e.code, e.message);
      throw e;
    }
  },
);
