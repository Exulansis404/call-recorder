/** Runs the real server code against an in-memory database, with a stand-in for Google. */
import assert from "node:assert/strict";
import test from "node:test";
import { addMonths } from "../server/access.js";
import { hash } from "../server/crypto.js";
import { env, google } from "./support.mjs";
import { onRequest } from "../functions/api/[[route]].js";

const HOST = "https://callshed.pages.dev";

async function call(method, path, { data, token, cookie, origin } = {}) {
  const url = new URL(`${HOST}/api/${path}`);
  const headers = { ...(token && { authorization: `Bearer ${token}` }), ...(cookie && { cookie }), ...(origin && { origin }) };
  const request = new Request(url, { method, headers, body: data && JSON.stringify(data) });
  const response = await onRequest({ request, env, params: { route: url.pathname.split("/").slice(2) } });
  const type = response.headers.get("content-type") ?? "";
  return { status: response.status, headers: response.headers, body: type.includes("json") ? await response.json() : await response.text() };
}

async function browser(query, who) {
  google.person = { sub: who, email: `${who}@example.com`, name: who };
  const begin = await call("GET", `auth/start?${query}`);
  const state = new URL(begin.headers.get("location")).searchParams.get("state");
  return call("GET", `auth/callback?state=${state}&code=x`, { cookie: `login=${state}` });
}

const device = (name) => hash(`device-${name}`);
async function signIn(who, phone = who) {
  const secret = `secret-${who}`;
  const done = await browser(`challenge=${await hash(secret)}`, who);
  const code = /code=([\w-]+)/.exec(done.body)[1];
  const result = await call("POST", "auth/finish", { data: { code, secret, device: await device(phone), phone } });
  assert.equal(result.status, 200, JSON.stringify(result.body));
  return result.body;
}
let adminCookie;
const admin = (data, options = {}) => call("POST", "admin", { data, cookie: adminCookie, origin: HOST, ...options });
const refresh = async (token) => (await call("POST", "account", { token })).body;

test("months end on a real day", () => {
  assert.equal(new Date(addMonths(Date.UTC(2027, 0, 31), 1)).toISOString().slice(0, 10), "2027-02-28");
});

test("only the owner opens the admin panel", async () => {
  assert.match((await browser("for=admin", "stranger")).body, /Not allowed/);
  assert.equal((await call("GET", "admin")).status, 401);
  const ok = await browser("for=admin", "owner");
  adminCookie = ok.headers.getSetCookie().find((c) => c.startsWith("admin=")).split(";")[0];
  assert.equal((await call("GET", "admin", { cookie: adminCookie })).status, 200);
  assert.equal((await admin({ action: "mode", mode: "open" }, { origin: "https://evil.example" })).status, 403);
});

test("a QR code signs a phone in once and keeps both devices signed in", async () => {
  const made = await call("POST", "admin/link", { cookie: adminCookie, origin: HOST });
  assert.equal(made.status, 200, JSON.stringify(made.body));
  const token = new URL(made.body.url).searchParams.get("t");

  const scan = await call("GET", `admin/link?t=${token}`);
  const phoneCookie = scan.headers.getSetCookie().find((c) => c.startsWith("admin=")).split(";")[0];
  assert.notEqual(phoneCookie, adminCookie);
  assert.equal((await call("GET", "admin", { cookie: phoneCookie })).status, 200);
  // The computer stays signed in, and the same code cannot be used a second time.
  assert.equal((await call("GET", "admin", { cookie: adminCookie })).status, 200);
  assert.match((await call("GET", `admin/link?t=${token}`)).body, /expired/i);
  // Only a signed-in admin can make a code.
  assert.equal((await call("POST", "admin/link", { origin: HOST })).status, 401);
});

test("a customer session cannot be used as an admin", async () => {
  const { token } = await signIn("sneaky");
  assert.equal((await call("GET", "admin", { cookie: `admin=${token}` })).status, 401);
});

test("a code cannot be stolen or used twice", async () => {
  const done = await browser(`challenge=${await hash("mine")}`, "victim");
  const code = /code=([\w-]+)/.exec(done.body)[1];
  const steal = await call("POST", "auth/finish", { data: { code, secret: "guess", device: await device("thief") } });
  assert.equal(steal.status, 400);
  assert.equal((await call("POST", "auth/finish", { data: { code, secret: "mine", device: await device("a") } })).status, 400);
  assert.match((await call("GET", "auth/callback?state=abc&code=x")).body, /expired/);
});

test("testing mode: testers need approval and see no prices", async () => {
  const me = await signIn("tina");
  assert.equal(me.state, "approval");
  assert.deepEqual(me.plans, []);
  const website = (await call("GET", "plans")).body;
  assert.deepEqual([website.mode, website.plans.length], ["testing", 5]);
  assert.equal((await call("POST", "account/pay", { token: me.token, data: { plan: "month1", method: "cash" } })).status, 403);
  assert.equal((await call("POST", "account/trial", { token: me.token })).status, 403);
  const { users } = (await call("GET", "admin", { cookie: adminCookie })).body;
  await admin({ action: "tester", user: users.find((u) => u.email.startsWith("tina")).id, on: true });
  assert.deepEqual([(await refresh(me.token)).state, (await refresh(me.token)).plan], ["active", "tester"]);
});

test("the license is signed and tied to the phone", async () => {
  const me = await signIn("tina");
  const [payload, signature] = me.license.split(".");
  const { key } = (await call("GET", "key")).body;
  const type = { name: "ECDSA", namedCurve: "P-256" };
  const spki = await crypto.subtle.importKey("spki", Buffer.from(key, "base64"), type, false, ["verify"]);
  const check = (text) => crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, spki, Buffer.from(signature, "base64url"), Buffer.from(text));
  assert.equal(await check(payload), true);
  assert.equal(await check(`${payload}x`), false);
  const inside = JSON.parse(Buffer.from(payload, "base64url"));
  assert.equal(inside.device, await device("tina"));
  assert.equal(inside.allowed, true);
});

test("one account, one phone", async () => {
  const first = await signIn("tina", "old phone");
  const second = await signIn("tina", "new phone");
  assert.equal(first.account.number, second.account.number);
  assert.equal((await call("POST", "account", { token: first.token })).status, 401);
  assert.equal((await refresh(second.token)).state, "active");
});

test("gifts reach people before and after they sign in, and can be taken back", async () => {
  await admin({ action: "invite", email: "Lucky@Example.com", plan: "lifetime", message: "Enjoy!" });
  const lucky = await signIn("lucky");
  assert.deepEqual([lucky.until, lucky.plan, lucky.message], [-1, "lifetime", "Enjoy!"]);
  const id = Number(lucky.account.number.slice(3)) - 1000;
  await admin({ action: "gift", user: id, plan: "month1" });
  assert.equal((await refresh(lucky.token)).until, -1);
  await admin({ action: "takeBack", user: id });
  assert.equal((await refresh(lucky.token)).state, "approval");
  await admin({ action: "invite", email: "newtester@example.com", plan: "tester" });
  assert.equal((await signIn("newtester")).plan, "tester");
});

test("opening subscriptions: trial once per account and phone, payments once per ID", async () => {
  await admin({ action: "mode", mode: "open" });
  await admin({ action: "payTo", bkash: "01700-000000" });
  const tester = await signIn("tina");
  assert.equal(tester.plan, "tester");
  assert.ok(tester.until > Date.now() + 6 * 864e5);

  const rahim = await signIn("rahim", "phone R");
  assert.deepEqual([rahim.state, rahim.trial, rahim.plans.length], ["none", true, 5]);
  const trial = (await call("POST", "account/trial", { token: rahim.token })).body;
  assert.equal(trial.plan, "trial");
  assert.equal((await call("POST", "account/trial", { token: rahim.token })).status, 409);
  const second = await signIn("rahim2", "phone R");
  assert.match((await call("POST", "account/trial", { token: second.token })).body.error, /phone/);

  const pay = (token, reference) => call("POST", "account/pay", { token, data: { plan: "year1", method: "bkash", reference } });
  assert.equal((await pay(rahim.token, "x")).status, 400);
  assert.equal((await pay(rahim.token, "abc 1234567")).body.payment, "waiting");
  assert.match((await pay(rahim.token, "OTHER12345")).body.error, /still being checked/);
  assert.match((await pay(second.token, "ABC1234567")).body.error, /already used/);

  const { payments } = (await call("GET", "admin", { cookie: adminCookie })).body;
  const before = trial.until;
  await admin({ action: "payment", payment: payments[0].id, approve: true });
  assert.equal((await admin({ action: "payment", payment: payments[0].id, approve: true })).status, 409);
  const paid = await refresh(rahim.token);
  assert.deepEqual([paid.plan, paid.until, paid.payment], ["year1", addMonths(before, 12), ""]);
  assert.match((await pay(second.token, "ABC1234567")).body.error, /already used/);

  assert.equal((await pay(second.token, "WRONG12345")).status, 200);
  const waiting = (await call("GET", "admin", { cookie: adminCookie })).body.payments[0];
  await admin({ action: "payment", payment: waiting.id, approve: false });
  assert.equal((await refresh(second.token)).payment, "rejected");
  assert.equal((await pay(second.token, "WRONG12345")).status, 200);
});

test("blocking, reports, prices and unknown requests", async () => {
  const me = await signIn("bob");
  assert.equal((await call("POST", "account/report", { token: me.token, data: { text: "No sound <b>", phone: "Edge" } })).status, 200);
  await admin({ action: "block", user: Number(me.account.number.slice(3)) - 1000, on: true });
  assert.equal((await refresh(me.token)).state, "blocked");
  assert.equal((await call("POST", "account/trial", { token: me.token })).status, 403);
  assert.equal((await admin({ action: "prices", prices: {} })).status, 400);
  assert.equal((await admin({ action: "constructor" })).status, 400);
  assert.equal((await call("GET", "constructor")).status, 404);
  assert.equal(JSON.stringify((await call("GET", "admin", { cookie: adminCookie })).body).includes("signing_key"), false);
});

test("deleting a customer removes their data and signs them out", async () => {
  const me = await signIn("gone");
  await admin({ action: "remove", user: Number(me.account.number.slice(3)) - 1000 });
  assert.equal((await call("POST", "account", { token: me.token })).status, 401);
  assert.equal(JSON.stringify((await call("GET", "admin", { cookie: adminCookie })).body).includes("gone@example.com"), false);
});
