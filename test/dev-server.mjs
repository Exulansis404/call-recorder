import { createServer } from "node:http";
import { readFileSync } from "node:fs";
import { onRequest } from "../functions/api/[[route]].js";
import { env, google } from "./support.mjs";
import { prepare } from "../server/database.js";
await prepare(env.DB);
await env.DB.prepare("INSERT INTO settings (name,value) VALUES ('signing_key', ?)").bind(readFileSync("test-key.json","utf8")).run();
createServer(async (q, r) => {
  const who = /who=(\w+)/.exec(q.url)?.[1]; if (who) google.person = { sub: who, email: `${who}@example.com`, name: "Rahim Uddin" };
  const chunks = []; for await (const c of q) chunks.push(c);
  const url = new URL(q.url, "http://10.0.2.2:8787");
  const a = await onRequest({ request: new Request(url, { method: q.method, headers: q.headers, body: chunks.length ? Buffer.concat(chunks) : undefined }), env, params: { route: url.pathname.split("/").slice(2) } });
  const body = Buffer.from(await a.arrayBuffer()); console.log(q.method, url.pathname, a.status, q.method==="POST" ? body.toString().slice(0,300) : "");
  r.writeHead(a.status, [...a.headers].flat()); r.end(body);
}).listen(8787, () => console.log("up"));
