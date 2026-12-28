/** Everything about the D1 database: its tables, and the settings kept in it. */

const SCHEMA = [
  `CREATE TABLE IF NOT EXISTS settings (name TEXT PRIMARY KEY, value TEXT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT, google_id TEXT NOT NULL UNIQUE, email TEXT NOT NULL, name TEXT NOT NULL,
    tester INTEGER NOT NULL DEFAULT 0, blocked INTEGER NOT NULL DEFAULT 0, trial_used INTEGER NOT NULL DEFAULT 0,
    plan TEXT NOT NULL DEFAULT '', access_until INTEGER NOT NULL DEFAULT 0, message TEXT NOT NULL DEFAULT '',
    phone TEXT NOT NULL DEFAULT '', created INTEGER NOT NULL, seen INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS sessions (
    token_hash TEXT PRIMARY KEY, user_id INTEGER NOT NULL, device TEXT NOT NULL, expires INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS logins (
    id TEXT PRIMARY KEY, challenge TEXT NOT NULL, user_id INTEGER, created INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS trial_devices (device TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS payments (
    id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, plan TEXT NOT NULL, method TEXT NOT NULL,
    reference TEXT NOT NULL, amount TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'waiting',
    created INTEGER NOT NULL, decided INTEGER NOT NULL DEFAULT 0)`,
  `CREATE UNIQUE INDEX IF NOT EXISTS one_use_per_reference ON payments (method, reference)
    WHERE reference <> '' AND status <> 'rejected'`,
  `CREATE UNIQUE INDEX IF NOT EXISTS one_waiting_payment ON payments (user_id) WHERE status = 'waiting'`,
  `CREATE TABLE IF NOT EXISTS invites (
    email TEXT PRIMARY KEY, tester INTEGER NOT NULL, plan TEXT NOT NULL, message TEXT NOT NULL, created INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS reports (
    id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, text TEXT NOT NULL, phone TEXT NOT NULL,
    version TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS history (
    id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, action TEXT NOT NULL, created INTEGER NOT NULL)`,
];

export const DEFAULT_PLANS = [
  { id: "month1", name: "1 month", months: 1, taka: 99, dollar: 1.99 },
  { id: "month3", name: "3 months", months: 3, taka: 249, dollar: 4.99 },
  { id: "month6", name: "6 months", months: 6, taka: 449, dollar: 8.99 },
  { id: "year1", name: "1 year", months: 12, taka: 799, dollar: 14.99 },
  { id: "lifetime", name: "Lifetime", months: 0, taka: 4999, dollar: 89.99 },
];

const DEFAULTS = {
  mode: "testing",
  opened: 0,
  plans: DEFAULT_PLANS,
  payTo: { bkash: "", bank: "", paypal: "", cash: "" },
};

let prepared = null;

/** Creates missing tables once per server start. */
export function prepare(db) {
  prepared ??= db.batch(SCHEMA.map((sql) => db.prepare(sql))).catch((error) => {
    prepared = null;
    throw error;
  });
  return prepared;
}

export async function readSettings(db) {
  const { results } = await db.prepare(`SELECT name, value FROM settings WHERE name <> 'signing_key'`).all();
  const settings = { ...DEFAULTS };
  for (const { name, value } of results) settings[name] = JSON.parse(value);
  return settings;
}

export function writeSetting(db, name, value) {
  return db
    .prepare(`INSERT INTO settings (name, value) VALUES (?, ?) ON CONFLICT (name) DO UPDATE SET value = excluded.value`)
    .bind(name, JSON.stringify(value))
    .run();
}

export function log(db, userId, action) {
  return db.prepare(`INSERT INTO history (user_id, action, created) VALUES (?, ?, ?)`).bind(userId, action, Date.now()).run();
}
