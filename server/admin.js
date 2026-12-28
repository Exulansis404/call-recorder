/** The owner's side: testers, gifts, payments, prices and problem reports. */
import { LIFETIME, accessOf, customerNumber, extend } from "./access.js";
import { log, readSettings, writeSetting } from "./database.js";
import { Problem, body, field, json } from "./http.js";

const RECENT = 200;
const TESTER = "tester";

export async function overview({ db }) {
  const settings = await readSettings(db);
  const now = Date.now();
  const all = async (sql) => (await db.prepare(sql).all()).results;
  const users = await all(`SELECT * FROM users ORDER BY id DESC LIMIT 2000`);
  const withNumber = (row) => ({ ...row, number: customerNumber(row.user_id) });
  const joined = (table, order) =>
    all(`SELECT ${table}.*, users.name, users.email FROM ${table} JOIN users ON users.id = user_id ORDER BY ${order} LIMIT ${RECENT}`);
  return json({
    settings,
    users: users.map(({ google_id, ...user }) => ({ ...user, number: customerNumber(user.id), access: accessOf(user, settings, now) })),
    payments: (await joined("payments", "status = 'waiting' DESC, payments.id DESC")).map(withNumber),
    reports: (await joined("reports", "done, reports.id DESC")).map(withNumber),
    history: (await joined("history", "history.id DESC")).map(withNumber),
    invites: await all(`SELECT * FROM invites ORDER BY created DESC`),
  });
}

async function findUser(db, id) {
  const user = await db.prepare(`SELECT * FROM users WHERE id = ?`).bind(Number(id) || 0).first();
  if (!user) throw new Problem(404, "This customer no longer exists.");
  return user;
}

async function findPlan(db, id) {
  const plan = (await readSettings(db)).plans.find((p) => p.id === id);
  if (!plan) throw new Problem(400, "Please choose a plan.");
  return plan;
}

const setAccess = (db, user, plan) =>
  db.prepare(`UPDATE users SET plan = ?, access_until = ? WHERE id = ?`)
    .bind(user.access_until === LIFETIME ? user.plan : plan.id, extend(user.access_until, plan, Date.now()), user.id).run();

async function gift(db, user, plan, message) {
  await setAccess(db, user, plan);
  await db.prepare(`UPDATE users SET message = ? WHERE id = ?`).bind(message, user.id).run();
  await log(db, user.id, `Received a gift: ${plan.name}`);
}

/** Gives a new customer whatever was prepared for their email address. */
export async function applyInvite(db, userId) {
  const user = await findUser(db, userId);
  const invite = await db.prepare(`DELETE FROM invites WHERE email = ? RETURNING *`).bind(user.email).first();
  if (!invite) return;
  if (invite.tester) {
    await db.prepare(`UPDATE users SET tester = 1, message = ? WHERE id = ?`).bind(invite.message, userId).run();
    await log(db, userId, "Became a tester");
  } else {
    await gift(db, user, await findPlan(db, invite.plan), invite.message);
  }
}

const actions = {
  async tester(db, data) {
    const user = await findUser(db, data.user);
    await db.prepare(`UPDATE users SET tester = ? WHERE id = ?`).bind(data.on ? 1 : 0, user.id).run();
    await log(db, user.id, data.on ? "Became a tester" : "Is no longer a tester");
  },
  async gift(db, data) {
    await gift(db, await findUser(db, data.user), await findPlan(db, data.plan), field(data, "message", 300));
  },
  async takeBack(db, data) {
    const user = await findUser(db, data.user);
    // 1 is a time long ago: the customer had access before, so the free trial does not come back.
    await db.prepare(`UPDATE users SET access_until = 1, message = '' WHERE id = ?`).bind(user.id).run();
    await log(db, user.id, "Subscription was taken back");
  },
  async block(db, data) {
    const user = await findUser(db, data.user);
    await db.prepare(`UPDATE users SET blocked = ? WHERE id = ?`).bind(data.on ? 1 : 0, user.id).run();
    await log(db, user.id, data.on ? "Was blocked" : "Was unblocked");
  },
  /** Removes everything about a customer. The phone's trial stays used. */
  async remove(db, data) {
    const user = await findUser(db, data.user);
    await db.batch([
      ...["sessions", "logins", "payments", "reports", "history"].map((table) => db.prepare(`DELETE FROM ${table} WHERE user_id = ?`).bind(user.id)),
      db.prepare(`DELETE FROM users WHERE id = ?`).bind(user.id),
    ]);
  },
  async payment(db, data) {
    const payment = await db.prepare(
      `UPDATE payments SET status = ?, decided = ? WHERE id = ? AND status = 'waiting' RETURNING *`,
    ).bind(data.approve ? "approved" : "rejected", Date.now(), Number(data.payment) || 0).first();
    if (!payment) throw new Problem(409, "This payment was already handled.");
    const user = await findUser(db, payment.user_id);
    if (data.approve) await setAccess(db, user, await findPlan(db, payment.plan));
    await log(db, user.id, `Payment ${data.approve ? "approved" : "rejected"}: ${payment.amount}`);
  },
  async invite(db, data) {
    const email = field(data, "email").toLowerCase();
    if (!/^\S+@\S+\.\S+$/.test(email)) throw new Problem(400, "Please enter an email address.");
    const tester = data.plan === TESTER;
    const plan = tester ? { id: TESTER } : await findPlan(db, data.plan);
    const message = field(data, "message", 300);
    const user = await db.prepare(`SELECT id FROM users WHERE email = ?`).bind(email).first();
    if (user) return tester ? actions.tester(db, { user: user.id, on: true }) : actions.gift(db, { user: user.id, plan: plan.id, message });
    await db.prepare(
      `INSERT INTO invites (email, tester, plan, message, created) VALUES (?1, ?2, ?3, ?4, ?5)
       ON CONFLICT (email) DO UPDATE SET tester = ?2, plan = ?3, message = ?4, created = ?5`,
    ).bind(email, tester ? 1 : 0, plan.id, message, Date.now()).run();
  },
  async uninvite(db, data) {
    await db.prepare(`DELETE FROM invites WHERE email = ?`).bind(field(data, "email").toLowerCase()).run();
  },
  async report(db, data) {
    await db.prepare(`UPDATE reports SET done = ? WHERE id = ?`).bind(data.done ? 1 : 0, Number(data.report) || 0).run();
  },
  async mode(db, data) {
    if (!["testing", "open"].includes(data.mode)) throw new Problem(400, "Unknown setting.");
    await writeSetting(db, "opened", data.mode === "open" ? Date.now() : 0);
    await writeSetting(db, "mode", data.mode);
  },
  async prices(db, data) {
    const { plans } = await readSettings(db);
    for (const plan of plans) {
      for (const money of ["taka", "dollar"]) {
        const value = Number(data.prices?.[plan.id]?.[money]);
        if (!(value > 0 && value < 1_000_000)) throw new Problem(400, `Please check the price of ${plan.name}.`);
        plan[money] = Math.round(value * 100) / 100;
      }
    }
    await writeSetting(db, "plans", plans);
  },
  async payTo(db, data) {
    const payTo = {};
    for (const method of ["bkash", "bank", "paypal", "cash"]) payTo[method] = field(data, method, 500);
    await writeSetting(db, "payTo", payTo);
  },
};

export async function act(context) {
  const data = await body(context.request);
  if (!Object.hasOwn(actions, data.action)) throw new Problem(400, "Unknown action.");
  await actions[data.action](context.db, data);
  return overview(context);
}
