import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { decide, Rec } from "./rule";

initializeApp();
const db = getFirestore();

const toRec = (id: string, d: FirebaseFirestore.DocumentData): Rec => ({
  id,
  label: String(d.label ?? ""),
  status: d.status,
  createdAt: (d.createdAt as Timestamp | undefined)?.toMillis() ?? 0,
});

/** R4: decides every pending snapshot – confirmed, or rejected with a reason. */
export const checkSnapshotRule = onDocumentWritten("snapshots/{id}", async (event) => {
  const after = event.data?.after;
  if (!after?.exists) return; // deleted
  const d = after.data()!;
  if (d.status !== "pending") return; // our own update (or nothing to check) → no loop

  // ponytail: reads all of this user's snapshots; add a createdAt range + composite index if users reach hundreds.
  const mine = await db.collection("snapshots").where("ownerId", "==", d.ownerId).get();
  const others = mine.docs.filter((x) => x.id !== after.id).map((x) => toRec(x.id, x.data()));
  const decision = decide(toRec(after.id, d), others);

  try {
    // Precondition: only write if the user has not changed the snapshot since this event.
    // A newer edit triggers its own run, so a stale decision is never stored (and never logged twice).
    await after.ref.update(
      decision.status === "confirmed"
        ? { status: "confirmed", rejectReason: FieldValue.delete(), updatedAt: FieldValue.serverTimestamp() }
        : { status: "rejected", rejectReason: decision.reason, updatedAt: FieldValue.serverTimestamp() },
      { lastUpdateTime: after.updateTime },
    );
  } catch (e) {
    logger.info("skipped: snapshot changed before the decision was stored", { snapshotId: after.id });
    return;
  }
  logger.info(`decision ${decision.status}`, { snapshotId: after.id, ownerId: d.ownerId, ...decision });
});
