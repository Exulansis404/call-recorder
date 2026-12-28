/** What a signed-in customer can do from the app. */
import { DAY, TRIAL_DAYS, answerFor } from "./access.js";
import { customer } from "./auth.js";
import { log, readSettings } from "./database.js";
import { Problem, body, field, json } from "./http.js";

const METHODS = ["bkash", "bank", "paypal", "cash"];
const REPORTS_PER_DAY = 10;

const answer = async (db, user) => {
  const fresh = await db.prepare(`SELECT * FROM users WHERE id = ?`).bind(user.id).first();
  return json(await answerFor(db, fresh, await readSettings(db), user.device));
};

export async function refresh(context) {
  const user = await customer(context);
  await context.db.prepare(`UPDATE users SET seen = ? WHERE id = ?`).bind(Date.now(), user.id).run();
  return answer(context.db, user);
}

/** One free trial for each account and for each phone. */
export async function trial(context) {
  const { db } = context;
  const user = await customer(context);
  const settings = await readSettings(db);
  if (settings.mode !== "open" || user.blocked) throw new Problem(403, "The free trial is not available.");
  if (user.trial_used || user.access_until) throw new Problem(409, "You have already used your free trial.");
  const now = Date.now();
  const claimed = await db.prepare(`INSERT OR IGNORE INTO trial_devices (device, user_id, created) VALUES (?, ?, ?)`)
    .bind(user.device, user.id, now).run();
  if (!claimed.meta.changes) throw new Problem(409, "This phone has already had its free trial.");
  await db.prepare(`UPDATE users SET trial_used = 1, plan = 'trial', access_until = ? WHERE id = ? AND trial_used = 0`)
    .bind(now + TRIAL_DAYS * DAY, user.id).run();
  await log(db, user.id, "Started the free trial");
  return answer(db, user);
}

export async function pay(context) {
  const { db, request } = context;
  const user = await customer(context);
  const settings = await readSettings(db);
  if (settings.mode !== "open" || user.blocked) throw new Problem(403, "Subscriptions are not open yet.");
  const data = await body(request);
  const plan = settings.plans.find((p) => p.id === data.plan);
  const method = field(data, "method");
  if (!plan || !METHODS.includes(method) || !settings.payTo[method]) throw new Problem(400, "Please choose a plan and a way to pay.");
  const reference = method === "cash" ? "" : field(data, "reference", 60).toUpperCase().replace(/\s/g, "");
  if (method !== "cash" && reference.length < 6) throw new Problem(400, "Please enter the transaction ID.");
  const amount = method === "paypal" ? `$${plan.dollar}` : `৳${plan.taka}`;
  const saved = await db.prepare(
    `INSERT OR IGNORE INTO payments (user_id, plan, method, reference, amount, created) VALUES (?, ?, ?, ?, ?, ?)`,
  ).bind(user.id, plan.id, method, reference, amount, Date.now()).run();
  if (!saved.meta.changes) {
    const waiting = await db.prepare(`SELECT 1 AS yes FROM payments WHERE user_id = ? AND status = 'waiting'`).bind(user.id).first();
    throw new Problem(409, waiting ? "Your last payment is still being checked." : "This transaction ID was already used.");
  }
  await log(db, user.id, `Sent a payment: ${plan.name}, ${amount}, ${method} ${reference}`.trim());
  return answer(db, user);
}

export async function report(context) {
  const { db, request } = context;
  const user = await customer(context);
  const data = await body(request);
  const text = field(data, "text", 3000);
  if (text.length < 5) throw new Problem(400, "Please describe the problem.");
  const { count } = await db.prepare(`SELECT COUNT(*) AS count FROM reports WHERE user_id = ? AND created > ?`)
    .bind(user.id, Date.now() - DAY).first();
  if (count >= REPORTS_PER_DAY) throw new Problem(429, "That's enough reports for today. Thank you!");
  await db.prepare(`INSERT INTO reports (user_id, text, phone, version, created) VALUES (?, ?, ?, ?, ?)`)
    .bind(user.id, text, field(data, "phone", 100), field(data, "version", 40), Date.now()).run();
  return json({ ok: true });
}

export async function signOut(context) {
  const user = await customer(context);
  await context.db.prepare(`DELETE FROM sessions WHERE user_id = ?`).bind(user.id).run();
  return json({ ok: true });
}
