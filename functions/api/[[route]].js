/** The entry point of the server: finds the right handler for every address under /api. */
import { act, applyInvite, overview } from "../../server/admin.js";
import * as auth from "../../server/auth.js";
import { publicKey } from "../../server/crypto.js";
import * as customer from "../../server/customer.js";
import { prepare, readSettings } from "../../server/database.js";
import { Problem, json } from "../../server/http.js";

const forAdmin = (handler) => async (context) => {
  await auth.requireAdmin(context);
  return handler(context);
};

const routes = {
  "GET key": async ({ db }) => json({ key: await publicKey(db) }),
  "GET plans": async ({ db }) => {
    const { mode, plans } = await readSettings(db);
    return json({ mode, plans });
  },
  "GET auth/start": auth.start,
  "GET auth/callback": auth.callback,
  "POST auth/finish": auth.finish,
  "POST account": customer.refresh,
  "POST account/trial": customer.trial,
  "POST account/pay": customer.pay,
  "POST account/report": customer.report,
  "POST account/signout": customer.signOut,
  "GET admin": forAdmin(overview),
  "POST admin": forAdmin(act),
  "POST admin/signout": forAdmin(auth.adminSignOut),
  "POST admin/link": forAdmin(auth.makeLink),
  "GET admin/link": auth.openLink,
};

export async function onRequest({ request, env, params }) {
  try {
    const route = `${request.method} ${(params.route ?? []).join("/")}`;
    if (!Object.hasOwn(routes, route)) throw new Problem(404, "There is nothing here.");
    if (!env.DB) throw new Problem(503, "The database is not connected yet.");
    await prepare(env.DB);
    return await routes[route]({ request, env, db: env.DB, applyInvite });
  } catch (error) {
    if (error instanceof Problem) return json({ error: error.message }, error.status);
    console.error(error);
    return json({ error: "Something went wrong. Please try again." }, 500);
  }
}
