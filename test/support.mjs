/** Lets the server run outside Cloudflare: an in-memory database and a stand-in for Google. */
import { DatabaseSync } from "node:sqlite";

const sqlite = new DatabaseSync(":memory:");
const statement = (sql, values = []) => ({
  bind: (...next) => statement(sql, next),
  all: async () => ({ results: sqlite.prepare(sql).all(...numbered(sql, values)) }),
  first: async (column) => {
    const row = sqlite.prepare(sql).get(...numbered(sql, values));
    return row ? (column ? row[column] : row) : null;
  },
  run: async () => ({ meta: { changes: Number(sqlite.prepare(sql).run(...numbered(sql, values)).changes) } }),
});
const numbered = (sql, values) => (/\?1/.test(sql) ? [Object.fromEntries(values.map((v, i) => [`?${i + 1}`, v]))] : values);
export const env = {
  DB: { prepare: statement, batch: async (list) => Promise.all(list.map((s) => s.run())) },
  GOOGLE_CLIENT_ID: "id", GOOGLE_CLIENT_SECRET: "secret", ADMIN_EMAIL: "Owner@example.com",
};

/** The person who "signs in" next. */
export const google = { person: null };
globalThis.fetch = async () => {
  const claims = { aud: "id", email_verified: true, ...google.person };
  return Response.json({ id_token: `x.${Buffer.from(JSON.stringify(claims)).toString("base64url")}.x` });
};
