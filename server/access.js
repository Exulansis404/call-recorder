/** Decides who may record, and for how long. */
import { sign } from "./crypto.js";

export const DAY = 24 * 60 * 60 * 1000;
export const LIFETIME = -1;
export const TRIAL_DAYS = 3;
/** How long the app keeps working without reaching the server. */
const OFFLINE_DAYS = 3;
/** Testers keep their access for this long after subscriptions open. */
const TESTER_NOTICE_DAYS = 7;

export const customerNumber = (id) => `CS-${1000 + id}`;

/** The same day of the month, or the month's last day if it is shorter. */
export function addMonths(from, months) {
  const date = new Date(from);
  const day = date.getUTCDate();
  date.setUTCDate(1);
  date.setUTCMonth(date.getUTCMonth() + months);
  const last = new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0)).getUTCDate();
  date.setUTCDate(Math.min(day, last));
  return date.getTime();
}

/** New time is added after whatever the customer still has. */
export function extend(until, plan, now) {
  if (until === LIFETIME || plan.months === 0) return LIFETIME;
  return addMonths(Math.max(until, now), plan.months);
}

/** [until] is a time, or [LIFETIME], or 0 for "as long as testing goes on". */
export function accessOf(user, settings, now) {
  if (user.blocked) return { allowed: false, state: "blocked", plan: "", until: 0 };
  if (user.access_until === LIFETIME || user.access_until > now) {
    return { allowed: true, state: "active", plan: user.plan, until: user.access_until };
  }
  if (settings.mode === "testing") {
    return user.tester
      ? { allowed: true, state: "active", plan: "tester", until: 0 }
      : { allowed: false, state: "approval", plan: "", until: 0 };
  }
  const testerUntil = settings.opened + TESTER_NOTICE_DAYS * DAY;
  if (user.tester && testerUntil > now) return { allowed: true, state: "active", plan: "tester", until: testerUntil };
  return { allowed: false, state: user.access_until ? "expired" : "none", plan: user.plan, until: user.access_until };
}

/** What the app is told. The signed part cannot be changed or used on another phone. */
export async function answerFor(db, user, settings, device) {
  const now = Date.now();
  const access = accessOf(user, settings, now);
  const offlineUntil = now + OFFLINE_DAYS * DAY;
  const validUntil = access.until > 0 ? Math.min(offlineUntil, access.until) : offlineUntil;
  const waiting = await db.prepare(`SELECT 1 AS yes FROM payments WHERE user_id = ? AND status = 'waiting'`).bind(user.id).first();
  const last = await db.prepare(`SELECT status FROM payments WHERE user_id = ? ORDER BY id DESC LIMIT 1`).bind(user.id).first();
  return {
    license: await sign(db, { device, allowed: access.allowed, issued: now, validUntil }),
    account: { name: user.name, email: user.email, number: customerNumber(user.id) },
    state: access.state,
    plan: access.plan,
    until: access.until,
    message: user.message,
    mode: settings.mode,
    trial: settings.mode === "open" && !user.trial_used && !user.access_until,
    payment: waiting ? "waiting" : last?.status === "rejected" ? "rejected" : "",
    plans: settings.mode === "open" ? settings.plans : [],
    payTo: settings.mode === "open" ? settings.payTo : {},
  };
}
