import { getStore } from "@netlify/blobs";
const PASS = { me: "Sachin@123", rudra: "okay@123" };
export const config = { path: "/api" };
const out = (d, s = 200) => Response.json(d, { status: s, headers: { "cache-control": "no-store" } });
const okPhoto = p => typeof p === "string" && p.length < 400000 && /^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(p);
const REFS = ["hand-blue", "hand-white", "table-white", "side"];
let refCache, geminiModel;
const INTRO = "REFERENCE photos (4) of the correct medicine tablet. It is ONE small round flat tablet: one face is blue with a score line, the opposite face is white or pale blue and plain.";
const TASK = "NEW photo from the patient follows. Ignore the background completely. Judge only tablet shape and colour. Approve if a real tablet is reasonably visible, held in a person's open hand or fingers (not lying on a table), and it matches the reference tablet in shape, size and colour. The white face looks white, pale grey or pale blue, plain and flat with a thin raised rim, and counts as a match. Slightly blurry photos are fine if the tablet is still recognisable. Reject if there is no tablet, a different shape or colour, or it is unclear. Reply with JSON only: {\"in_hand\":true or false,\"matches\":true or false,\"reason\":\"short reason\"}";
async function verify1(photo, origin) {
  const gk = process.env.GEMINI_API_KEY_9112 || process.env.GEMINI_API_KEY, ak = process.env.ANTHROPIC_API_KEY;
  if (!gk && !ak) return { ok: false, err: true, reason: "Photo check is not set up yet" };
  try {
    refCache ||= await Promise.all(REFS.map(async n => Buffer.from(await (await fetch(`${origin}/ref/${n}.jpg`)).arrayBuffer()).toString("base64")));
    const all = [...refCache, photo.split(",")[1]];
    let text;
    if (gk) { // free Google Gemini
      const parts = [{ text: INTRO }, ...refCache.map(d => ({ inline_data: { mime_type: "image/jpeg", data: d } })), { text: TASK }, { inline_data: { mime_type: "image/jpeg", data: all.at(-1) } }];
      const call = async m => {
        const r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${m}:generateContent`, { method: "POST", signal: AbortSignal.timeout(12000),
          headers: { "x-goog-api-key": gk, "content-type": "application/json" },
          body: JSON.stringify({ contents: [{ parts }], generationConfig: { responseMimeType: "application/json" } }) });
        const j = await r.json();
        if (!j.candidates?.[0]?.content) throw new Error(j.error?.message || `no answer from ${m}`);
        return j.candidates[0].content.parts[0].text;
      };
      try { text = await call(geminiModel || process.env.GEMINI_MODEL || "gemini-3.5-flash-lite"); }
      catch (e1) { // that model may not be free for this key: ask Google which ones this key can use
        const lm = await (await fetch("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", { headers: { "x-goog-api-key": gk }, signal: AbortSignal.timeout(8000) })).json();
        if (!lm.models) throw new Error(lm.error?.message || e1.message);
        const names = lm.models.filter(x => (x.supportedGenerationMethods || []).includes("generateContent")).map(x => x.name.replace("models/", "")).filter(n => /flash/.test(n) && !/image|tts|live|audio|embed|robot|computer|thinking/.test(n));
        const pick = [...names.filter(n => /lite/.test(n)).sort().reverse(), ...names.filter(n => !/lite/.test(n)).sort().reverse()]; // lite models have the biggest free limits
        let last = e1;
        for (const m of pick.slice(0, 3)) { try { text = await call(m); geminiModel = m; break; } catch (e) { last = e; } }
        if (!text) throw last;
      }
    } else {
      const img = d => ({ type: "image", source: { type: "base64", media_type: "image/jpeg", data: d } });
      const r = await fetch("https://api.anthropic.com/v1/messages", { method: "POST",
        headers: { "x-api-key": ak, "anthropic-version": "2023-06-01", "content-type": "application/json" },
        body: JSON.stringify({ model: process.env.MODEL || "claude-sonnet-5-5", max_tokens: 200, messages: [{ role: "user", content: [{ type: "text", text: INTRO }, ...refCache.map(img), { type: "text", text: TASK }, img(all.at(-1))] }] }) });
      text = (await r.json()).content[0].text;
    }
    const j = JSON.parse(text.match(/\{[\s\S]*\}/)[0]);
    return { ok: j.in_hand === true && j.matches === true, reason: String(j.reason || "").slice(0, 120) };
  } catch (e) {
    if (/quota|exceed|exhaust|429/i.test(String(e.message))) return { ok: false, err: true, quota: true, reason: "The free photo-check limit is finished for now. Ask Admin to stop the siren, or try again later." };
    return { ok: false, err: true, reason: "Could not check the photo. Try again (" + String(e.message).slice(0, 140) + ")" };
  }
}
async function verify(photo, origin) { let v = await verify1(photo, origin); if (v.err && !v.quota && !v.reason.includes("not set up")) v = await verify1(photo, origin); return v; }
const mins = t => +t.slice(0, 2) * 60 + +t.slice(3);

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
  const [u, tm, st0, nm0] = await Promise.all([get("user-" + b.role), get("times"), get("starts"), get("names")]);
  if (!u || u.token !== b.token) return out({ error: "Login again" }, 401);
  const admin = b.role === "rudra";
  const now = new Date(Date.now() + 19800000).toISOString();
  const day = now.slice(0, 10), hm = now.slice(11, 16);
  const tomorrow = new Date(Date.now() + 19800000 + 86400000).toISOString().slice(0, 10);
  const times = tm || [], starts = st0 || {}, names = nm0 || {};
  const live = t => (starts[t] || "") <= day;
  const dueList = async () => { const ex = await Promise.all(times.map(t => get(`log/${day}_${t}`))); return times.filter((t, i) => t <= hm && live(t) && !ex[i]); };
  const addEvent = async (type, time) => { const ev = (await get("events")) || []; ev.push({ id: Date.now(), type, time, name: names[time] || "Medicine" }); await db.setJSON("events", ev.slice(-30)); };

  if (b.action === "times" && admin) {
    const t = [...new Set(b.times)].filter(x => /^([01]\d|2[0-3]):[0-5]\d$/.test(x)).sort();
    const st = {}; for (const x of t) st[x] = starts[x] || (x <= hm ? tomorrow : day); // a time already passed today starts tomorrow
    await db.setJSON("times", t); await db.setJSON("starts", st);
    await db.setJSON("names", Object.fromEntries(t.map(x => [x, String(b.names?.[x] || "").slice(0, 30)]))); return out({ ok: true });
  }
  if (b.action === "profile" && !admin) {
    if (!b.name || !okPhoto(b.photo)) return out({ error: "Name and photo needed" }, 400);
    await db.setJSON("profile", { name: String(b.name).slice(0, 40), photo: b.photo }); return out({ ok: true });
  }
  if (b.action === "stop" && admin) {
    for (const t of await dueList()) await db.setJSON(`log/${day}_${t}`, { key: `log/${day}_${t}`, day, time: t, at: hm, status: "skipped", note: "" });
    return out({ ok: true });
  }
  if (b.action === "delete" && admin && String(b.key).startsWith("log/")) {
    const rec = await get(b.key); // an approved dose keeps its status, only the photo goes, so the siren never restarts
    if (rec && rec.status !== "rejected") await db.setJSON(b.key, { ...rec, photo: null, deleted: true }); else await db.delete(b.key);
    return out({ ok: true });
  }
  if (b.action === "taken" && !admin) {
    if (!okPhoto(b.photo)) return out({ error: "Photo not received. Try again" }, 400);
    let target = await dueList();
    if (!target.length) { // early photo, up to 3 hours before
      for (const t of times) if (t > hm && mins(t) - mins(hm) <= 180 && live(t) && !(await get(`log/${day}_${t}`))) { target = [t]; break; }
      if (!target.length) return out({ error: "No medicine is due in the next 3 hours" }, 400);
    }
    const v = await verify(b.photo, new URL(req.url).origin);
    if (v.err) return out({ error: v.reason }, 503);
    const rec = (t, status, key) => db.setJSON(key, { key, day, time: t, at: hm, photo: b.photo, status, note: v.reason });
    if (!v.ok) { await rec(target[0], "rejected", `log/${day}_${target[0]}_r${Date.now()}`); return out({ rejected: true, reason: v.reason }); }
    for (const t of target) await rec(t, "approved", `log/${day}_${t}`);
    await addEvent("taken", target[0]); return out({ ok: true });
  }
  const ex = await Promise.all(times.map(t => get(`log/${day}_${t}`))); const due = times.filter((t, i) => t <= hm && live(t) && !ex[i]);
  for (const t of due) if (mins(hm) >= mins(t) + 5 && !(await get(`missed/${day}_${t}`))) { await db.setJSON(`missed/${day}_${t}`, 1); await addEvent("missed", t); }
  const done = times.filter((t, i) => ex[i]);
  let logs = [];
  if (b.photos) { const keys = (await db.list({ prefix: "log/" })).blobs.map(x => x.key).sort().reverse().slice(0, 14); logs = (await Promise.all(keys.map(get))).filter(l => l && !l.deleted).slice(0, 8); }
  return out({ names, times, due, done, day, logs, profile: b.light ? null : await get("profile"), events: admin ? (await get("events")) || [] : [] });
};
