/**
 * Business rule (pure, no Firebase – unit-tested in rule.test.ts):
 * a user may create at most MAX_PER_24H snapshots in 24 hours,
 * and may not reuse the same label (case-insensitive) within 24 hours.
 */
export const MAX_PER_24H = 5;
export const DAY_MS = 24 * 60 * 60 * 1000;

export type Status = "pending" | "confirmed" | "rejected";

export interface Rec {
  id: string;
  label: string;
  status: Status;
  createdAt: number; // epoch millis (server timestamp)
}

export type Decision =
  | { status: "confirmed" }
  | { status: "rejected"; reason: string };

/** Earlier createdAt wins; the document id breaks ties, so simultaneous writes get one fixed order. */
export const precedes = (a: Rec, b: Rec) =>
  a.createdAt < b.createdAt || (a.createdAt === b.createdAt && a.id < b.id);

const norm = (s: string) => s.trim().toLowerCase();

export function decide(me: Rec, others: Rec[]): Decision {
  // A record blocks `me` if it is confirmed, or still pending but ahead of `me` in the order.
  // Rejected records never block. Evaluation order does not change the result.
  const blocking = others.filter(
    (o) => o.id !== me.id && (o.status === "confirmed" || (o.status === "pending" && precedes(o, me))),
  );

  const duplicate = blocking.find(
    (o) => norm(o.label) === norm(me.label) && Math.abs(o.createdAt - me.createdAt) < DAY_MS,
  );
  if (duplicate) {
    return { status: "rejected", reason: `You already saved a snapshot named "${me.label.trim()}" in the last 24 hours. Use a different label.` };
  }

  const earlierIn24h = blocking.filter((o) => precedes(o, me) && o.createdAt > me.createdAt - DAY_MS).length;
  if (earlierIn24h >= MAX_PER_24H) {
    return { status: "rejected", reason: `Limit reached: at most ${MAX_PER_24H} new snapshots per 24 hours. Try again tomorrow.` };
  }

  return { status: "confirmed" };
}
