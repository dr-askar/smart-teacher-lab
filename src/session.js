import { DurableObject } from "cloudflare:workers";

const MINUTE = 60_000;
const WEEK = 7 * 86400;
const encoder = new TextEncoder();
const randomBytes = size => crypto.getRandomValues(new Uint8Array(size));
const base64url = bytes => btoa(String.fromCharCode(...bytes))
  .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const random = () => base64url(randomBytes(32));
const digest = async text => base64url(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(text))));

// Only the Worker can call these RPCs. Synchronous SQLite KV checks and writes
// happen in a single turn before any await, including concurrent tab requests.
export class TeacherSession extends DurableObject {
  #read() {
    const kv = this.ctx.storage.kv;
    const value = kv.get("session") || {};
    const now = Date.now();
    if (value.flow?.until <= now) delete value.flow;
    if (value.link?.until <= now) delete value.link;
    for (const key of ["active"]) if (value[key] <= now) delete value[key];
    return value;
  }

  async #save(value) {
    const storage = this.ctx.storage;
    const expiry = [value.flow?.until, value.link?.until, value.active].filter(Boolean);
    if (!expiry.length) {
      storage.kv.delete("session");
      await storage.deleteAlarm();
      return;
    }
    storage.kv.put("session", value);
    await storage.setAlarm(Math.min(...expiry));
  }

  async alarm() { await this.#save(this.#read()); }

  snapshot() {
    const { link, generate, test } = this.#read();
    return { link, generate, test };
  }

  async startFlow(flow) {
    const s = this.#read();
    if (s.link || s.flow?.started > Date.now() - 5000) return false;
    s.flow = { ...flow, started: Date.now(), until: Date.now() + 10 * MINUTE };
    await this.#save(s);
    return true;
  }

  async takeVerifier(state, origin) {
    const s = this.#read();
    if (!state || s.flow?.state !== state || s.flow.origin !== origin || !s.flow.verifier) return null;
    const verifier = s.flow.verifier;
    delete s.flow.verifier;
    await this.#save(s);
    return verifier;
  }

  async finishFlow(state, link) {
    const s = this.#read();
    if (!state || s.flow?.state !== state || s.flow.verifier) return false;
    delete s.flow;
    if (link) s.link = { ...link, until: Date.now() + WEEK * 1000 };
    await this.#save(s);
    return true;
  }

  async disconnect() {
    const s = this.#read();
    delete s.flow;
    delete s.link;
    await this.#save(s);
  }

  async reserve(kind, revision) {
    const s = this.#read();
    if ((s.link?.revision || null) !== revision) return { changed: true };
    if (s[kind]) return { allowed: false, until: s[kind] };
    s[kind] = Date.now() + 120000; // Crash recovery only. Released in finally.
    await this.#save(s);
    return { allowed: true, until: s[kind] };
  }

  async align(kind, original, until) {
    const s = this.#read();
    if (s[kind] !== original) return;

    s[kind] = until;
    await this.#save(s);
  }
}

const ID = "__Host-lab-id";
const PROOF = "__Host-lab-proof";
function cookie(req, name) {
  const part = (req.headers.get("cookie") || "").split(";").map(s => s.trim()).find(s => s.startsWith(name + "="));
  return part?.slice(name.length + 1) || "";
}
function setCookie(name, value, seconds) {
  return name + "=" + value + "; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=" + seconds;
}

export function sessionFor(req, env) {
  const id = cookie(req, ID);
  if (!/^[0-9a-f]{64}$/.test(id)) return null;
  try { return env.TEACHERS.get(env.TEACHERS.idFromString(id)); }
  catch { return null; }
}

export function createSession(env) {
  return setCookie(ID, env.TEACHERS.newUniqueId().toString(), 30 * 86400);
}

export const clearProof = () => setCookie(PROOF, "", 0);

// A random browser-bound HttpOnly secret protects a separate ciphertext stored
// server-side. No app-wide encryption secret or provider API key is needed to link.
async function aes(proof) {
  if (!/^[A-Za-z0-9_-]{43}$/.test(proof)) throw Error("Session expired");
  const raw = Uint8Array.from(atob(proof.replace(/-/g, "+").replace(/_/g, "/") + "="), c => c.charCodeAt(0));
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
}

async function seal(key, proof, userId) {
  const iv = randomBytes(12);
  const ciphertext = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await aes(proof), encoder.encode(key));
  const owner = typeof userId === "string" && userId ? await digest("openrouter:" + userId) : null;
  return { iv, ciphertext, owner, revision: crypto.randomUUID() };
}

export async function personalKey(req, link) {
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: link.iv },
    await aes(cookie(req, PROOF)), link.ciphertext);
  return new TextDecoder().decode(plain);
}

export async function authorize(session, origin) {
  const verifier = random(), state = random();
  const url = new URL("https://openrouter.ai/auth");
  url.search = new URLSearchParams({
    callback_url: origin + "/api/oauth/callback",
    code_challenge: await digest(verifier),
    code_challenge_method: "S256", state,
    key_label: "Smart Teacher Lab", expiration: "7-days"
  });
  return await session.startFlow({ verifier, state, origin }) ? url.href : null;
}

function redirect(result, proof) {
  const headers = new Headers({
    "location": "/#link=" + result,
    "cache-control": "no-store",
    "referrer-policy": "no-referrer"
  });
  if (proof) headers.set("set-cookie", setCookie(PROOF, proof, WEEK));
  return new Response(null, { status: 303, headers });
}

export async function callback(url, session) {
  const state = url.searchParams.get("state"), code = url.searchParams.get("code");
  if (url.searchParams.has("error") || !code) return redirect("cancelled");
  if (!session || !state || code.length > 2048) return redirect("expired");
  try {
    const verifier = await session.takeVerifier(state, url.origin);
    if (!verifier) return redirect("expired");
    const response = await fetch("https://openrouter.ai/api/v1/auth/keys", {
      method: "POST", redirect: "manual", signal: AbortSignal.timeout(15000),
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ code, code_verifier: verifier, code_challenge_method: "S256" })
    });
    if (!response.ok) throw Error();
    const data = await response.json();
    if (typeof data.key !== "string" || !data.key.trim() || /[\r\n]/.test(data.key)) throw Error();
    const proof = random();
    const linked = await session.finishFlow(state, await seal(data.key, proof, data.user_id));
    return linked ? redirect("success", proof) : redirect("expired");
  } catch {
    // No provider error payload, code, key or verifier in logs or in redirects.
    return redirect("failed");
  }
}

function account(env, link) {
  return link?.owner ? env.TEACHERS.getByName("account:" + link.owner) : null;
}

export async function remaining() {
  return { waitMs: 0, testWaitMs: 0 };
}

export async function reserve(env, session, link) {
  const local = await session.reserve("active", link?.revision || null);
  if (!local.allowed) return local;
  const releaseLocal = () => session.align("active", local.until, 0);
  try {
    const user = account(env, link);
    if (!user) return { allowed: true, release: releaseLocal };
    const shared = await user.reserve("active", null);
    if (!shared.allowed) {
      await releaseLocal();
      return shared;
    }
    return { allowed: true, release: () => Promise.all([
      releaseLocal(), user.align("active", shared.until, 0)
    ]) };
  } catch (e) {
    await releaseLocal();
    throw e;
  }
}
