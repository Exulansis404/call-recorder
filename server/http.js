/** Small helpers for answering requests. */

/** An error whose message is safe to show to the user. */
export class Problem extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

export const json = (value, status = 200) =>
  new Response(JSON.stringify(value), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });

export const redirect = (location, cookies = []) => {
  const headers = new Headers({ location, "cache-control": "no-store" });
  for (const cookie of cookies) headers.append("set-cookie", cookie);
  return new Response(null, { status: 302, headers });
};

export async function body(request) {
  const raw = await request.text();
  if (raw.length > 20_000) throw new Problem(413, "That is too long.");
  try {
    const value = JSON.parse(raw || "{}");
    if (value && typeof value === "object") return value;
  } catch {}
  throw new Problem(400, "The request could not be read.");
}

/** Reads a text field, trimmed and cut to a sensible length. */
export const field = (source, name, max = 200) => String(source[name] ?? "").trim().slice(0, max);

export function cookie(request, name) {
  const found = (request.headers.get("cookie") ?? "").split(/;\s*/).find((part) => part.startsWith(`${name}=`));
  return found?.slice(name.length + 1) ?? "";
}

export const setCookie = (name, value, seconds) =>
  `${name}=${value}; Path=/api; Max-Age=${seconds}; HttpOnly; Secure; SameSite=Lax`;
