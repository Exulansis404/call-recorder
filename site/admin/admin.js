/** The admin panel. Everything customers typed is shown as plain text, never as HTML. */
import { qrMatrix } from "./qr.js";

const $ = (id) => document.getElementById(id);
const METHODS = { bkash: "bKash", bank: "Bank transfer", paypal: "PayPal", cash: "Cash" };
const TABS = { customers: "Customers", payments: "Payments", reports: "Reports", history: "History", settings: "Settings" };
let data;
let tab = "customers";
let search = "";

/** Builds an element: h("p", {class: "muted"}, "text", child, …). */
function h(tag, attributes = {}, ...children) {
  const element = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) {
    if (name.startsWith("on")) element.addEventListener(name.slice(2), value);
    else if (value === true) element.setAttribute(name, "");
    else if (value !== false && value != null) element.setAttribute(name, value);
  }
  element.append(...children.flat().filter((child) => child != null && child !== false));
  return element;
}

const day = (time) => new Date(time).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
const moment = (time) => new Date(time).toLocaleString(undefined, { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
const planName = (id) => data.settings.plans.find((plan) => plan.id === id)?.name ?? { trial: "Free trial", tester: "Tester" }[id] ?? id;

function toast(text) {
  $("toast").textContent = text;
  $("toast").classList.add("show");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => $("toast").classList.remove("show"), 3500);
}

async function request(path, options) {
  const response = await fetch(`/api/${path}`, options);
  const result = await response.json().catch(() => ({ error: "The server could not be reached." }));
  if (response.status === 401) showSignIn();
  if (!response.ok) throw new Error(result.error);
  return result;
}

/** Sends one change and shows the result. Returns whether it worked. */
async function send(action, values, done) {
  try {
    data = await request("admin", { method: "POST", body: JSON.stringify({ action, ...values }) });
    show();
    toast(done);
    return true;
  } catch (error) {
    toast(error.message);
    return false;
  }
}

/** A button that cannot be pressed twice while it works. */
function button(text, onPress, look = "") {
  return h("button", { type: "button", class: look, onclick: async ({ currentTarget }) => {
    currentTarget.disabled = true;
    try { await onPress(); } finally { currentTarget.disabled = false; }
  } }, text);
}

function ask(title, text, fields, yes, onYes) {
  const dialog = $("dialog");
  const form = h("form", { method: "dialog", onsubmit: async (event) => {
    event.preventDefault();
    if (await onYes(Object.fromEntries(new FormData(form)))) dialog.close();
  } }, h("h3", {}, title), text && h("p", { class: "muted" }, text), fields,
  h("div", { class: "buttons" }, h("button", { class: "main" }, yes), button("Cancel", () => dialog.close())));
  dialog.replaceChildren(form);
  dialog.showModal();
}

const planChoice = (withTester) => h("label", {}, "Give", h("select", { name: "plan" },
  withTester && h("option", { value: "tester" }, "Tester access"),
  data.settings.plans.map((plan) => h("option", { value: plan.id }, plan.name))));
const messageField = () => h("label", {}, "Message shown in their app (optional)", h("textarea", { name: "message", maxlength: 300 }));

const askGift = (user) => ask(`Gift for ${user.name}`, "The time is added to whatever they already have.",
  [planChoice(false), messageField()], "Send gift", (values) => send("gift", { user: user.id, ...values }, "Gift sent"));

const askInvite = () => ask("Add someone by email", "Use the email of their Google account. It starts when they first sign in.",
  [h("label", {}, "Email", h("input", { name: "email", type: "email", required: true })), planChoice(true), messageField()],
  "Add", (values) => send("invite", values, "Added"));

const askSure = (title, text, yes, action, values, done) => ask(title, text, [], yes, () => send(action, values, done));

function accessBadge({ access }) {
  if (access.state === "blocked") return h("span", { class: "badge bad" }, "Blocked");
  if (access.state === "approval") return h("span", { class: "badge" }, "Waiting for approval");
  if (!access.allowed) return h("span", { class: "badge" }, access.state === "expired" ? "Ended" : "No plan");
  const until = access.until > 0 ? ` until ${day(access.until)}` : "";
  return h("span", { class: "badge good" }, access.until === -1 ? "Lifetime" : planName(access.plan) + until);
}

function customerCard(user) {
  const paid = user.access_until === -1 || user.access_until > Date.now();
  return h("div", { class: "card" },
    h("div", { class: "row" },
      h("div", {}, h("h3", {}, user.name), h("p", { class: "muted" }, `${user.number} · ${user.email}`),
        h("p", { class: "muted" }, `${user.phone || "Unknown phone"} · last seen ${moment(user.seen)}`)),
      accessBadge(user)),
    h("div", { class: "buttons" },
      user.tester
        ? button("Remove as tester", () => send("tester", { user: user.id, on: false }, "Removed as tester"))
        : button("Approve as tester", () => send("tester", { user: user.id, on: true }, "Approved as tester"), data.settings.mode === "testing" && !user.access.allowed ? "main" : ""),
      button("Gift", () => askGift(user)),
      paid && button("Take back", () => askSure("Take back this subscription?", `${user.name} loses the remaining time.`, "Take back", "takeBack", { user: user.id }, "Taken back")),
      user.blocked
        ? button("Unblock", () => send("block", { user: user.id, on: false }, "Unblocked"))
        : button("Block", () => askSure(`Block ${user.name}?`, "Recording stops until you unblock them.", "Block", "block", { user: user.id, on: true }, "Blocked"), "bad"),
      button("Delete", () => askSure(`Delete ${user.name}'s account?`, "Their details, plan, payments and reports are removed. This cannot be undone.", "Delete for good", "remove", { user: user.id }, "Deleted"), "bad")));
}

/** Draws the sign-in link as a QR code, one black square per module, on a white quiet zone. */
function drawQr(canvas, text) {
  const matrix = qrMatrix(text);
  const n = matrix.length;
  const quiet = 4;
  const scale = 8;
  const dim = (n + quiet * 2) * scale;
  canvas.width = canvas.height = dim;
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, dim, dim);
  ctx.fillStyle = "#000";
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (matrix[r][c]) ctx.fillRect((c + quiet) * scale, (r + quiet) * scale, scale, scale);
    }
  }
}

/** Shows a one-time QR code. Scanning it signs the phone in and keeps it signed in. */
async function showPhoneLink() {
  const dialog = $("dialog");
  const canvas = h("canvas", { width: 100, height: 100, role: "img", "aria-label": "QR code to sign in on your phone", style: "width:240px;height:240px;max-width:100%;background:#fff;border-radius:12px" });
  const note = h("p", { class: "muted" }, "Making a code…");
  dialog.replaceChildren(h("div", { style: "display:grid;gap:14px;justify-items:center;text-align:center" },
    h("h3", {}, "Open on your phone"), canvas, note, button("Done", () => dialog.close())));
  dialog.showModal();
  try {
    const { url, minutes } = await request("admin/link", { method: "POST" });
    drawQr(canvas, url);
    note.textContent = `Point your phone's camera at this code within ${minutes} minutes. Your phone then stays signed in.`;
  } catch (error) {
    note.textContent = error.message;
  }
}

const views = {
  customers() {
    const list = h("div");
    const fill = () => {
      const words = search.toLowerCase();
      const found = data.users.filter((user) => `${user.name} ${user.email} ${user.number}`.toLowerCase().includes(words));
      list.replaceChildren(...(found.length ? found.map(customerCard) : [h("p", { class: "card muted" }, search ? "Nobody found." : "Nobody has signed in yet.")]));
    };
    fill();
    const count = (test) => data.users.filter(test).length;
    return [
      h("div", { class: "numbers" },
        [["Customers", data.users.length], ["Can record", count((u) => u.access.allowed)], ["Testers", count((u) => u.tester)], ["Need approval", count((u) => u.access.state === "approval")]]
          .map(([name, value]) => h("div", {}, h("b", {}, value), h("span", { class: "muted" }, name)))),
      h("div", { class: "card" }, h("div", { class: "row" },
        h("div", {}, h("input", { type: "search", placeholder: "Search name, email or number", "aria-label": "Search customers", value: search, style: "width:100%", oninput: (event) => { search = event.target.value; fill(); } })),
        button("Add by email", askInvite, "main"))),
      data.invites.map((invite) => h("div", { class: "card" }, h("div", { class: "row" },
        h("div", {}, h("h3", {}, invite.email), h("p", { class: "muted" }, `${invite.tester ? "Tester access" : planName(invite.plan)} · hasn't signed in yet`)),
        button("Remove", () => send("uninvite", { email: invite.email }, "Removed"))))),
      list,
    ];
  },
  payments() {
    if (!data.payments.length) return h("p", { class: "card muted" }, "No payments yet.");
    return data.payments.map((payment) => h("div", { class: "card" },
      h("div", { class: "row" },
        h("div", {}, h("h3", {}, `${payment.name} · ${payment.amount}`), h("p", { class: "muted" }, `${payment.number} · ${payment.email}`),
          h("p", {}, `${planName(payment.plan)} · ${METHODS[payment.method]} ${payment.reference}`), h("p", { class: "muted" }, moment(payment.created))),
        h("span", { class: `badge ${{ approved: "good", rejected: "bad" }[payment.status] ?? ""}` }, { approved: "Approved", rejected: "Rejected", waiting: "Waiting" }[payment.status])),
      payment.status === "waiting" && [h("p", { class: "muted" }, "Check that the money arrived first."), h("div", { class: "buttons" },
        button("Approve", () => send("payment", { payment: payment.id, approve: true }, "Approved"), "main"),
        button("Reject", () => askSure("Reject this payment?", "They'll be asked to check the details and send them again.", "Reject", "payment", { payment: payment.id, approve: false }, "Rejected"), "bad"))]));
  },
  reports() {
    if (!data.reports.length) return h("p", { class: "card muted" }, "No problems reported.");
    return data.reports.map((report) => h("div", { class: "card" },
      h("div", { class: "row" }, h("div", {}, h("h3", {}, report.name), h("p", { class: "muted" }, `${report.number} · ${report.phone} · ${report.version} · ${moment(report.created)}`)),
        report.done ? h("span", { class: "badge good" }, "Fixed") : null),
      h("p", { style: "white-space:pre-wrap;overflow-wrap:anywhere" }, report.text),
      h("div", { class: "buttons" }, button(report.done ? "Open again" : "Mark as fixed", () => send("report", { report: report.id, done: !report.done }, "Saved")))));
  },
  history() {
    if (!data.history.length) return h("p", { class: "card muted" }, "Nothing has happened yet.");
    return h("div", { class: "card" }, data.history.map((entry) => h("div", {}, h("p", {}, `${entry.name}: ${entry.action}`), h("p", { class: "muted" }, `${entry.number} · ${moment(entry.created)}`))));
  },
  settings() {
    const { mode, plans, payTo } = data.settings;
    const open = mode === "open";
    const prices = h("form", { class: "card", onsubmit: (event) => {
      event.preventDefault();
      const values = new FormData(prices);
      send("prices", { prices: Object.fromEntries(plans.map(({ id }) => [id, { taka: values.get(`${id}-taka`), dollar: values.get(`${id}-dollar`) }])) }, "Prices saved");
    } }, plans.map((plan) => h("div", { class: "price" }, h("h3", { style: "align-self:center" }, plan.name),
      h("label", {}, "Taka", h("input", { name: `${plan.id}-taka`, inputmode: "decimal", value: plan.taka })),
      h("label", {}, "Dollar", h("input", { name: `${plan.id}-dollar`, inputmode: "decimal", value: plan.dollar })))), h("button", { class: "main" }, "Save prices"));
    const details = h("form", { class: "card", onsubmit: (event) => {
      event.preventDefault();
      send("payTo", Object.fromEntries(new FormData(details)), "Payment details saved");
    } }, h("p", { class: "muted" }, "Customers see these when they pay. A way to pay is hidden while its box is empty."),
    Object.entries(METHODS).map(([id, name]) => h("label", {}, name, h("textarea", { name: id, maxlength: 500 }, payTo[id] ?? ""))), h("button", { class: "main" }, "Save payment details"));
    const phone = h("div", { class: "card" }, h("h3", {}, "Open on your phone"),
      h("p", { class: "muted" }, "Show a QR code and scan it with your phone's camera. Your phone signs in and stays signed in."),
      h("div", {}, button("Show QR code", showPhoneLink, "main")));
    return [
      phone,
      h("div", { class: "card" }, h("h3", {}, open ? "Subscriptions are open" : "Testing mode"),
        h("p", { class: "muted" }, open ? "People can start the free trial and buy a plan." : "Only testers and people with a gift can record. The website shows the prices, but nobody can buy yet."),
        open
          ? button("Go back to testing mode", () => askSure("Go back to testing mode?", "Nobody can buy a plan until you open subscriptions again. People who paid keep their time.", "Go back", "mode", { mode: "testing" }, "Testing mode is on"))
          : button("Open subscriptions", () => askSure("Open subscriptions?", "People can start the free trial and buy a plan. Testers keep their access for 7 more days, so give them a gift if you want them to keep it.", "Open now", "mode", { mode: "open" }, "Subscriptions are open"), "main")),
      h("h2", {}, "Prices"), prices, h("h2", {}, "Where people pay"), details,
    ];
  },
};

function show() {
  const waiting = { payments: data.payments.filter((p) => p.status === "waiting").length, reports: data.reports.filter((r) => !r.done).length };
  $("signout").hidden = $("tabs").hidden = false;
  $("tabs").replaceChildren(...Object.entries(TABS).map(([id, name]) =>
    h("button", { "aria-current": String(id === tab), onclick: () => { tab = id; show(); } }, waiting[id] ? `${name} (${waiting[id]})` : name)));
  $("main").replaceChildren(...[views[tab]()].flat(2).filter(Boolean));
}

function showSignIn() {
  data = null;
  $("signout").hidden = $("tabs").hidden = true;
  $("dialog").close();
  $("main").replaceChildren(h("div", { class: "card" }, h("h3", {}, "Sign in as the owner"), h("p", { class: "muted" }, "Use the Google account that was set as the admin."),
    h("p", {}, h("a", { class: "button", href: "/api/auth/start?for=admin" }, "Continue with Google"))));
}

$("signout").addEventListener("click", async () => {
  await request("admin/signout", { method: "POST" }).catch(() => {});
  showSignIn();
});

/** Fresh data when coming back to the page, unless something is being typed. */
async function load() {
  try {
    data = await request("admin");
    show();
  } catch (error) {
    if ($("signout").hidden && !$("main").querySelector("a")) $("main").replaceChildren(h("p", { class: "card" }, error.message));
  }
}
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && data && tab !== "settings" && !$("dialog").open) load();
});
load();
