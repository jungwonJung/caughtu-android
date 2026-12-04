import { test } from "node:test";
import assert from "node:assert/strict";
import { decide, DAY_MS, MAX_PER_24H, Rec } from "./rule";

const T = Date.UTC(2026, 11, 4, 12, 0);
const rec = (id: string, label: string, createdAt: number, status: Rec["status"] = "confirmed"): Rec =>
  ({ id, label, status, createdAt });

test("first snapshot is confirmed", () => {
  assert.equal(decide(rec("a", "June", T, "pending"), []).status, "confirmed");
});

test("same label within 24 h is rejected with a reason, ignoring case and spaces", () => {
  const d = decide(rec("b", " june ", T + 1000, "pending"), [rec("a", "June", T)]);
  assert.equal(d.status, "rejected");
  assert.match((d as { reason: string }).reason, /already saved/);
});

test("boundary: same label exactly 24 h later is confirmed", () => {
  assert.equal(decide(rec("b", "June", T + DAY_MS, "pending"), [rec("a", "June", T)]).status, "confirmed");
});

test("rejected snapshots never block", () => {
  assert.equal(decide(rec("b", "June", T + 1, "pending"), [rec("a", "June", T, "rejected")]).status, "confirmed");
});

test(`boundary: the ${MAX_PER_24H}th snapshot in 24 h is confirmed, the next one is rejected`, () => {
  const earlier = Array.from({ length: MAX_PER_24H - 1 }, (_, i) => rec(`e${i}`, `L${i}`, T + i));
  assert.equal(decide(rec("x", "Fifth", T + 100, "pending"), earlier).status, "confirmed");
  const full = [...earlier, rec("e9", "L9", T + 50)];
  const d = decide(rec("y", "Sixth", T + 100, "pending"), full);
  assert.equal(d.status, "rejected");
  assert.match((d as { reason: string }).reason, /Limit reached/);
});

test("simultaneous duplicates: exactly one wins (earlier id on equal createdAt), whatever the order", () => {
  const a = rec("a", "June", T, "pending");
  const b = rec("b", "June", T, "pending");
  assert.equal(decide(a, [b]).status, "confirmed");
  assert.equal(decide(b, [a]).status, "rejected");
});
