/** Random tokens, hashes and the signature that lets the app trust an answer while offline. */

const KEY_TYPE = { name: "ECDSA", namedCurve: "P-256" };
const text = new TextEncoder();

export function base64url(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "");
}

export const randomToken = () => base64url(crypto.getRandomValues(new Uint8Array(32)));

export const hash = async (value) => base64url(await crypto.subtle.digest("SHA-256", text.encode(value)));

/** The key pair is made on first use and never leaves the database. */
async function signingKey(db) {
  const read = () => db.prepare(`SELECT value FROM settings WHERE name = 'signing_key'`).first("value");
  let stored = await read();
  if (!stored) {
    const pair = await crypto.subtle.generateKey(KEY_TYPE, true, ["sign", "verify"]);
    const jwk = JSON.stringify(await crypto.subtle.exportKey("jwk", pair.privateKey));
    await db.prepare(`INSERT OR IGNORE INTO settings (name, value) VALUES ('signing_key', ?)`).bind(jwk).run();
    stored = await read();
  }
  return JSON.parse(stored);
}

export async function publicKey(db) {
  const { kty, crv, x, y } = await signingKey(db);
  const key = await crypto.subtle.importKey("jwk", { kty, crv, x, y }, KEY_TYPE, true, ["verify"]);
  const bytes = new Uint8Array(await crypto.subtle.exportKey("spki", key));
  return btoa(String.fromCharCode(...bytes));
}

/** Returns "payload.signature", both base64url. */
export async function sign(db, payload) {
  const jwk = await signingKey(db);
  const key = await crypto.subtle.importKey("jwk", jwk, KEY_TYPE, false, ["sign"]);
  const body = base64url(text.encode(JSON.stringify(payload)));
  return `${body}.${base64url(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, text.encode(body)))}`;
}
