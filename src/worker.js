import { buildExperiment } from "../public/experiment.js";
import {
  authorize, callback, clearProof, createSession, personalKey, remaining, reserve, sessionFor
} from "./session.js";
import { generate, keySlots, PREFERRED, ProviderError, sharedProvider, testConnection } from "./providers.js";
export { TeacherSession } from "./session.js";

const VERSION = "2026-12-23-account-link-v10";
const json = (body, status = 200, headers = {}) => Response.json(body, { status, headers: {
  "cache-control": "private, no-store", "referrer-policy": "no-referrer",
  "x-content-type-options": "nosniff", ...headers
} });
const error = (text, status) => json({ error: text }, status);
const changed = () => error("تغيّر الحساب. حدّث الصفحة قبل إعادة المحاولة.", 409);

async function health(req, env, session) {
  const keys = keySlots(env);
  const headers = {};
  if (!session) {
    const ip = req.headers.get("CF-Connecting-IP");
    if (ip && !(await env.SESSION_LIMIT.limit({ key: ip })).success)
      return error("طلبات دخول كثيرة. حاول بعد دقيقة.", 429);
    headers["set-cookie"] = createSession(env);
  }
  const state = session ? await session.snapshot() : {};
  const provider = sharedProvider(env);
  return json({
    version: VERSION, model: "multi-provider",
    providers: { openrouter: !!keys.length, groq: !!env.GROQ_API_KEY, gemini: !!env.GEMINI_API_KEY },
    preferredModels: PREFERRED.map(p => p.name), openrouterKeyCount: keys.length,
    configured: !!(state.link || provider), shared: !!provider,
    linked: !!state.link, linkedUntil: state.link?.until || null,
    limitScope: state.link?.owner ? "account" : "browser",
    ...await remaining(env, state)
  }, 200, headers);
}

async function parseBody(req) {
  if (!/^application\/json(?:\s*;|$)/i.test(req.headers.get("content-type") || ""))
    return error("الطلب يجب أن يكون بصيغة JSON.", 415);
  if (!req.body) return error("الطلب فارغ.", 400);
  const reader = req.body.getReader(), chunks = [];
  let size = 0;
  while (true) {
    const { value, done } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > 16000) { await reader.cancel(); return error("الطلب كبير جداً.", 413); }
    chunks.push(value);
  }
  try {
    const body = await new Blob(chunks).text();
    const result = JSON.parse(body);
    if (result && typeof result === "object" && !Array.isArray(result)) return result;
  } catch {}
  return error("لم يصل الطلب بشكل صحيح.", 400);
}

async function requestAI(req, env, session, body, kind) {
  const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
  if (kind === "generate" && (prompt.length < 12 || prompt.length > 3500))
    return error("الوصف يجب أن يكون بين 12 و3500 حرف.", 400);

  const { link } = await session.snapshot();
  if ((body.mode ?? "guest") !== (link ? "personal" : "guest")) return changed();
  let provider = sharedProvider(env);
  if (link) {
    try { provider = { id: "openrouter", key: await personalKey(req, link), personal: true }; }
    catch { return error("تعذّر فتح الجلسة. افصل الحساب ثم اربطه مجدداً.", 401); }
  }
  if (!provider) return error("اربط حساب OpenRouter أو استخدم النسخ واللصق لإنشاء التجربة.", 503);

  const slot = await reserve(env, session, link, kind);
  if (slot.changed) return changed();
  const wait = () => Math.max(0, slot.until - Date.now());
  if (!slot.allowed) {
    const waitMs = wait();
    return json({ error: "لم تمر دقيقة على المحاولة السابقة.", waitMs }, 429,
      { "retry-after": String(Math.ceil(waitMs / 1000)) });
  }
  try {
    if (kind === "test") return json({ ...await testConnection(provider), waitMs: wait() });
    const output = await generate(provider, prompt);
    let html;
    try { html = buildExperiment(output.content); }
    catch (e) { throw new ProviderError(e.message); }
    return json({ html, model: output.model, provider: output.provider, waitMs: wait() });
  } catch (e) {
    const message = e instanceof ProviderError ? e.message :
      ["TimeoutError", "AbortError"].includes(e?.name) ? "انتهت مهلة الاتصال بالمزوّد." : "تعذّر الاتصال بالمزوّد. حاول لاحقاً.";
    return json({ error: message, waitMs: wait() }, 502);
  }
}

async function api(req, env, url) {
  const path = url.pathname;
  const session = sessionFor(req, env);
  if (path === "/api/oauth/callback" && req.method === "GET") return callback(url, session);
  if (path === "/api/health" && req.method === "GET") return health(req, env, session);
  if (!["/api/connect", "/api/disconnect", "/api/test", "/api/generate"].includes(path))
    return error("غير موجود.", 404);
  if (req.method !== "POST") return error("طريقة غير مدعومة.", 405);
  if (req.headers.get("Origin") !== url.origin) return error("يلزم فتح المختبر من موقعه الأصلي.", 403);
  if (!session) return error("فعّل ملفات تعريف الارتباط لهذا الموقع ثم حدّث الصفحة.", 428);
  const body = await parseBody(req);
  if (body instanceof Response) return body;
  if (path === "/api/connect") {
    const target = await authorize(session, url.origin);
    return target ? json({ url: target }) : error("لديك حساب مرتبط أو طلب ربط قيد التنفيذ. حدّث الصفحة.", 409);
  }
  if (path === "/api/disconnect") {
    await session.disconnect();
    return json({ ok: true }, 200, { "set-cookie": clearProof() });
  }
  return requestAI(req, env, session, body, path === "/api/test" ? "test" : "generate");
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (!url.pathname.startsWith("/api/")) return env.ASSETS.fetch(req);
    try { return await api(req, env, url); }
    catch { return error("خدمة الجلسات غير متاحة مؤقتاً. ما زال النسخ واللصق والتجارب الجاهزة متاحَين.", 503); }
  }
};
