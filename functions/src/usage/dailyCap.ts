import type { Firestore } from "firebase-admin/firestore";

/** Counts calls per user and UTC day at users/{uid}/usage/<name>-<yyyy-mm-dd>; false once the cap is reached. */
export function makeTakeDailySlot(db: Firestore, name: string, cap: number) {
  return (uid: string, utcDate: string): Promise<boolean> => {
    const ref = db.doc(`users/${uid}/usage/${name}-${utcDate}`);
    return db.runTransaction(async (tx) => {
      const count = (await tx.get(ref)).get("count") ?? 0;
      if (count >= cap) return false;
      tx.set(ref, { count: count + 1 }, { merge: true });
      return true;
    });
  };
}
