import { getStore } from "@netlify/blobs";
const PASS = { me: "Sachin@123", rudra: "okay@123" };
export const config = { path: "/api" };
const out = (d, s = 200) => Response.json(d, { status: s, headers: { "cache-control": "no-store" } });
const okPhoto = p => typeof p === "string" && p.length < 400000 && /^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(p);

export default async (req) => {
  if (req.method !== "POST") return out({ error: "Not allowed" }, 405);
  const db = getStore({ name: "medicine", consistency: "strong" });
  const b = await req.json();
  const get = k => db.get(k, { type: "json" });
  if (b.action === "login") {
    if (!Object.hasOwn(PASS, b.role) || b.password !== PASS[b.role]) return out({ error: "Wrong password" }, 401);
    const email = String(b.email || "").trim().toLowerCase();
    if (!email.endsWith("@gmail.com")) return out({ error: "Enter a Gmail address" }, 400);
    let u = await get("user-" + b.role);
    if (u && u.email !== email) return out({ error: "This login is locked to another Gmail" }, 403);
    if (!u) { u = { email, token: crypto.randomUUID() }; await db.setJSON("user-" + b.role, u); }
    return out({ token: u.token });
  }
  const u = await get("user-" + b.role);
  if (!u || u.token !== b.token) return out({ error: "Login again" }, 401);
  // India time, taken from the server so the phone clock cannot cheat
  const now = new Date(Date.now() + 19800000).toISOString();
  const day = now.slice(0, 10), hm = now.slice(11, 16);
  const times = (await get("times")) || [];
  const dueList = async () => {
    const list = [];
    for (const t of times) if (t <= hm && !(await get(`log/${day}_${t}`))) list.push(t);
    return list;
  };
  if (b.action === "times" && b.role === "rudra") {
    const t = [...new Set(b.times)].filter(x => /^([01]\d|2[0-3]):[0-5]\d$/.test(x)).sort();
    await db.setJSON("times", t); await db.setJSON("names", Object.fromEntries(t.map(x => [x, String(b.names?.[x] || "").slice(0, 30)]))); return out({ ok: true });
  }
  if (b.action === "profile" && b.role === "me") {
    if (!b.name || !okPhoto(b.photo)) return out({ error: "Name and photo needed" }, 400);
    await db.setJSON("profile", { name: String(b.name).slice(0, 40), photo: b.photo }); return out({ ok: true });
  }
  if (b.action === "taken" && b.role === "me") {
    if (!okPhoto(b.photo)) return out({ error: "Photo not received. Try again" }, 400);
    const due = await dueList();
    if (!due.length) return out({ error: "No medicine is due now" }, 400);
    for (const t of due) await db.setJSON(`log/${day}_${t}`, { day, time: t, at: hm, photo: b.photo });
    return out({ ok: true });
  }
  const keys = (await db.list({ prefix: "log/" })).blobs.map(x => x.key).sort().reverse().slice(0, 10);
  return out({ names: (await get("names")) || {}, times, due: await dueList(), profile: await get("profile"), logs: await Promise.all(keys.map(get)) });
};
