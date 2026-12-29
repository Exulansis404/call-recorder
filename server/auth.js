/** Google sign-in for the app and for the admin panel, and the sessions that follow. */
import { DAY, answerFor } from "./access.js";
import { hash, randomToken } from "./crypto.js";
import { log, readSettings } from "./database.js";
import { Problem, body, cookie, field, json, redirect, setCookie } from "./http.js";

const LOGIN_MINUTES = 10;
const APP_SESSION_DAYS = 400;
const ADMIN_SESSION_DAYS = 7;
const ADMIN = "admin";
const CODE = /^[\w-]{43}$/;

// A one-time code, shown as a QR, that signs a phone into the admin panel and keeps it signed in.
const LINK = "admin-link";
const LINK_MINUTES = 3;
const LINK_SESSION_DAYS = 365;

const callbackUrl = (request) => new URL("/api/auth/callback", request.url).href;

/** The app sends the hash of a secret only it knows, so nobody else can finish its sign-in. */
export async function start({ request, env, db }) {
  if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET) throw new Problem(503, "Google sign-in is not set up yet.");
  const query = new URL(request.url).searchParams;
  const admin = query.get("for") === ADMIN;
  const state = randomToken();
  const challenge = admin ? ADMIN : query.get("challenge") ?? "";
  if (!admin && !CODE.test(challenge)) throw new Problem(400, "Please start the sign-in from the app.");
  await db.prepare(`DELETE FROM logins WHERE created < ?`).bind(Date.now() - LOGIN_MINUTES * 60_000).run();
  await db.prepare(`INSERT INTO logins (id, challenge, created) VALUES (?, ?, ?)`).bind(await hash(state), challenge, Date.now()).run();
  const google = new URL("https://accounts.google.com/o/oauth2/v2/auth");
  google.search = new URLSearchParams({
    client_id: env.GOOGLE_CLIENT_ID,
    redirect_uri: callbackUrl(request),
    response_type: "code",
    scope: "openid email profile",
    prompt: "select_account",
    state,
  });
  return redirect(google.href, [setCookie("login", state, LOGIN_MINUTES * 60)]);
}

export async function callback({ request, env, db }) {
  const query = new URL(request.url).searchParams;
  const state = query.get("state") ?? "";
  if (!state || state !== cookie(request, "login")) return page("Sign-in expired", "Please go back and try again.");
  const login = await db.prepare(`DELETE FROM logins WHERE id = ? AND created > ? RETURNING *`)
    .bind(await hash(state), Date.now() - LOGIN_MINUTES * 60_000).first();
  if (!login) return page("Sign-in expired", "Please go back and try again.");
  if (query.get("error")) return page("Sign-in cancelled", "You can close this page and try again.");
  const person = await askGoogle(request, env, query.get("code") ?? "");

  if (login.challenge === ADMIN) {
    if (!isAdmin(env, person)) return page("Not allowed", "This Google account cannot open the admin panel.");
    const token = randomToken();
    await saveSession(db, token, 0, ADMIN, ADMIN_SESSION_DAYS);
    return redirect("/admin/", [setCookie(ADMIN, token, ADMIN_SESSION_DAYS * 86_400), setCookie("login", "", 0)]);
  }
  const userId = await saveUser(db, person);
  const code = randomToken();
  await db.prepare(`INSERT INTO logins (id, challenge, user_id, created) VALUES (?, ?, ?, ?)`)
    .bind(await hash(code), login.challenge, userId, Date.now()).run();
  return page("You're signed in", "Go back to CallShed to finish.", `callshed://signin?code=${code}`);
}

async function askGoogle(request, env, code) {
  const answer = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    body: new URLSearchParams({
      code,
      client_id: env.GOOGLE_CLIENT_ID,
      client_secret: env.GOOGLE_CLIENT_SECRET,
      redirect_uri: callbackUrl(request),
      grant_type: "authorization_code",
    }),
  });
  if (!answer.ok) {
    console.error("Google refused the sign-in", answer.status, await answer.text());
    throw new Problem(502, "Google did not accept the sign-in. Please try again.");
  }
  // The token comes straight from Google over HTTPS, so its contents can be read as they are.
  const { id_token: idToken } = await answer.json();
  const part = idToken.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
  const claims = JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(part), (c) => c.charCodeAt(0))));
  if (claims.aud !== env.GOOGLE_CLIENT_ID || claims.email_verified !== true) {
    throw new Problem(403, "Please verify this email address with Google first.");
  }
  const email = claims.email.toLowerCase();
  return { googleId: claims.sub, email, name: String(claims.name || email.split("@")[0]).slice(0, 80) };
}

const isAdmin = (env, person) => Boolean(env.ADMIN_EMAIL) && person.email === env.ADMIN_EMAIL.trim().toLowerCase();

/** The same Google account always leads to the same customer. */
async function saveUser(db, person) {
  const now = Date.now();
  const { id } = await db.prepare(
    `INSERT INTO users (google_id, email, name, created, seen) VALUES (?1, ?2, ?3, ?4, ?4)
     ON CONFLICT (google_id) DO UPDATE SET email = ?2, name = ?3, seen = ?4 RETURNING id`,
  ).bind(person.googleId, person.email, person.name, now).first();
  return id;
}

const saveSession = async (db, token, userId, device, days) =>
  db.prepare(`INSERT INTO sessions (token_hash, user_id, device, expires) VALUES (?, ?, ?, ?)`)
    .bind(await hash(token), userId, device, Date.now() + days * DAY).run();

/** The app trades its one-time code for a session. An account works on one phone at a time. */
export async function finish({ request, db, applyInvite }) {
  const data = await body(request);
  const device = field(data, "device", 100);
  if (!CODE.test(device)) throw new Problem(400, "This phone could not be recognised.");
  const login = await db.prepare(`DELETE FROM logins WHERE id = ? AND user_id IS NOT NULL AND created > ? RETURNING *`)
    .bind(await hash(field(data, "code")), Date.now() - LOGIN_MINUTES * 60_000).first();
  if (!login || login.challenge !== (await hash(field(data, "secret")))) throw new Problem(400, "Sign-in expired. Please try again.");
  const token = randomToken();
  await db.prepare(`DELETE FROM sessions WHERE user_id = ?`).bind(login.user_id).run();
  await saveSession(db, token, login.user_id, device, APP_SESSION_DAYS);
  await db.prepare(`UPDATE users SET phone = ? WHERE id = ?`).bind(field(data, "phone", 100), login.user_id).run();
  await log(db, login.user_id, "Signed in");
  await applyInvite(db, login.user_id);
  const user = await db.prepare(`SELECT * FROM users WHERE id = ?`).bind(login.user_id).first();
  return json({ token, ...(await answerFor(db, user, await readSettings(db), device)) });
}

/** The signed-in customer, or a 401 that tells the app to sign out. */
export async function customer({ request, db }) {
  const token = (request.headers.get("authorization") ?? "").replace(/^Bearer /, "");
  const user = await db.prepare(
    `SELECT users.*, sessions.device FROM sessions JOIN users ON users.id = sessions.user_id
     WHERE token_hash = ? AND expires > ?`,
  ).bind(await hash(token), Date.now()).first();
  if (!user) throw new Problem(401, "Please sign in again.");
  return user;
}

export async function requireAdmin({ request, db }) {
  const session = await db.prepare(`SELECT 1 AS yes FROM sessions WHERE token_hash = ? AND device = ? AND user_id = 0 AND expires > ?`)
    .bind(await hash(cookie(request, ADMIN)), ADMIN, Date.now()).first();
  if (!session) throw new Problem(401, "Please sign in.");
  if (request.method !== "GET" && request.headers.get("origin") !== new URL(request.url).origin) {
    throw new Problem(403, "This request came from another website.");
  }
}

export async function adminSignOut({ request, db }) {
  await db.prepare(`DELETE FROM sessions WHERE token_hash = ?`).bind(await hash(cookie(request, ADMIN))).run();
  return json({ ok: true });
}

/** The signed-in admin asks for a one-time code; its QR lets a phone sign in to the same panel. */
export async function makeLink({ request, db }) {
  const token = randomToken();
  await db.prepare(`DELETE FROM logins WHERE challenge = ? AND created < ?`).bind(LINK, Date.now() - LINK_MINUTES * 60_000).run();
  await db.prepare(`INSERT INTO logins (id, challenge, created) VALUES (?, ?, ?)`).bind(await hash(token), LINK, Date.now()).run();
  return json({ url: new URL(`/api/admin/link?t=${token}`, request.url).href, minutes: LINK_MINUTES });
}

/** The phone opens the scanned link. A valid, unused code signs it in and keeps it signed in. */
export async function openLink({ request, db }) {
  const token = new URL(request.url).searchParams.get("t") ?? "";
  const login = token && await db.prepare(`DELETE FROM logins WHERE id = ? AND challenge = ? AND created > ? RETURNING id`)
    .bind(await hash(token), LINK, Date.now() - LINK_MINUTES * 60_000).first();
  if (!login) return page("Code expired", "Open the admin panel on your computer and show a new QR code.");
  const session = randomToken();
  await saveSession(db, session, 0, ADMIN, LINK_SESSION_DAYS);
  return redirect("/admin/", [setCookie(ADMIN, session, LINK_SESSION_DAYS * 86_400), setCookie("login", "", 0)]);
}

/** A small page shown in the browser. [link] leads back into the app. All text here is our own. */
function page(title, text, link) {
  const next = link ? `<a href="${link}">Open CallShed</a><script>location.href=${JSON.stringify(link)}</script>` : "";
  return new Response(
    `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${title}</title>
<style>body{margin:0;min-height:100vh;display:grid;place-content:center;justify-items:center;gap:14px;padding:24px;box-sizing:border-box;text-align:center;background:#050818;color:#eef1ff;font:17px/1.5 system-ui,sans-serif}img{width:88px}h1{margin:0;font-size:26px}p{margin:0;color:#a5aed4}a{margin-top:10px;padding:13px 26px;border-radius:99px;color:#fff;font-weight:600;text-decoration:none;background:linear-gradient(135deg,#1f5ff0,#a31fe8)}</style>
<img src="/icon-512.png" alt=""><h1>${title}</h1><p>${text}</p>${next}</html>`,
    { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "referrer-policy": "no-referrer", "x-frame-options": "DENY" } },
  );
}
