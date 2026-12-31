import {rules,parseSpec,activityRules,activity} from "../public/spec.js";
import { buildExperiment } from "../public/experiment.js";
import {
  authorize, callback, clearProof, createSession, personalKey, remaining, reserve, sessionFor
} from "./session.js";
import { generate, keySlots, PREFERRED, ProviderError, sharedProvider, testConnection } from "./providers.js";
export { TeacherSession } from "./session.js";

const VERSION = "lab-1.1-inquiry";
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
    mobileGemini: !!env.LAB_GEMINI_KEY, version: VERSION, model: "multi-provider",
    providers: { openrouter: !!keys.length, groq: !!env.GROQ_API_KEY, gemini: !!env.GEMINI_API_KEY },
    preferredModels: PREFERRED.map(p => p.name), openrouterKeyCount: keys.length,
    configured: !!(state.link || provider), shared: !!provider,
    linked: !!state.link, linkedUntil: state.link?.until || null,
    limitScope: state.link?.owner ? "account" : "browser",
    ...await remaining(env, state)
  }, 200, headers);
}

async function parseBody(req, limit = 16000) {
  if (!/^application\/json(?:\s*;|$)/i.test(req.headers.get("content-type") || ""))
    return error("الطلب يجب أن يكون بصيغة JSON.", 415);
  if (!req.body) return error("الطلب فارغ.", 400);
  const reader = req.body.getReader(), chunks = [];
  let size = 0;
  while (true) {
    const { value, done } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > limit) { await reader.cancel(); return error("الطلب كبير جداً.", 413); }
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
  if (!slot.allowed) return error("هناك طلب قيد التنفيذ. أعد المحاولة عند انتهائه.", 429);
  try {
    if (kind === "test") return json({ ...await testConnection(provider), waitMs: 0 });
    const hybrid = body.format === "spec";
    const guided=body.format==="activity";
    const output = await generate(provider, prompt, guided?activityRules:hybrid ? rules : null);
    if(guided){try{return json({activity:activity(output.content),model:output.model,provider:output.provider,waitMs:0})}catch(e){throw new ProviderError(e.message)}}
    if(hybrid){
      try {return json({spec:parseSpec(output.content),model:output.model,provider:output.provider,waitMs:0})}
      catch(e){throw new ProviderError(e.message)}
    }
    let html;
    try { html = buildExperiment(output.content); }
    catch (e) { throw new ProviderError(e.message); }
    return json({ html, model: output.model, provider: output.provider, waitMs: 0 });
  } catch (e) {
    const message = e instanceof ProviderError ? e.message :
      ["TimeoutError", "AbortError"].includes(e?.name) ? "انتهت مهلة الاتصال بالمزوّد." : "تعذّر الاتصال بالمزوّد. حاول لاحقاً.";
    return json({ error: message, waitMs: 0 }, e instanceof ProviderError ? e.status : 502);
  } finally { await slot.release(); }
}

async function api(req, env, url) {
  const path = url.pathname;
  const session = sessionFor(req, env);
  if (path === "/api/oauth/callback" && req.method === "GET") return callback(url, session);
  if (path === "/api/health" && req.method === "GET") return health(req, env, session);
  if (!["/api/mobile", "/api/connect", "/api/disconnect", "/api/test", "/api/generate"].includes(path))
    return error("غير موجود.", 404);
  if (req.method !== "POST") return error("طريقة غير مدعومة.", 405);
  if (req.headers.get("Origin") !== url.origin) return error("يلزم فتح المختبر من موقعه الأصلي.", 403);
  if (!session) return error("فعّل ملفات تعريف الارتباط لهذا الموقع ثم حدّث الصفحة.", 428);
  const body = await parseBody(req, path === "/api/mobile" ? 400000 : 16000);
  if (body instanceof Response) return body;
  if (path === "/api/mobile") return mobile(env, session, body);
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

// Opt-in public quota for the Android lab only. Never fall back to another provider.
async function mobile(env, session, { input, instructions }) {
  if (!env.LAB_GEMINI_KEY) return error("الحساب المشترك غير مفعّل.", 503);
  if (typeof input !== "string" || !input.trim() || input.length > 124000 ||
      typeof instructions !== "string" || instructions.length > 6000)
    return error("تحقق من حجم التجربة.", 400);
  const slot = await reserve(env, session, null, "generate");
  if (slot.changed) return changed();
  if (!slot.allowed) return error("هناك طلب قيد التنفيذ.", 429);
  try {
    const response = await fetch("https://generativelanguage.googleapis.com/v1beta/interactions", {
      method: "POST", redirect: "manual", signal: AbortSignal.timeout(110000),
      headers: { "content-type": "application/json", "x-goog-api-key": env.LAB_GEMINI_KEY },
      body: JSON.stringify({ model: "gemini-3.8-flash", store: false, input,
        system_instruction: "Create only educational simulations or quizzes. " + instructions })
    });
    if (response.status === 429) return error("نفدت الحصة المشتركة مؤقتاً.", 429);
    if (response.status === 503) return error("Gemini غير متاح مؤقتاً.", 503);
    if (!response.ok) {
      return error("رفض Gemini الطلب (" + response.status + ").", 502);
    }
    const data = await response.json();
    if (data.status !== "completed") throw Error();
    const text = data.steps.filter(s => s.type === "model_output").flatMap(s => s.content)
      .filter(p => p.type === "text").map(p => p.text).join("");
    if (!text.trim() || text.includes(env.LAB_GEMINI_KEY)) throw Error();
    return json({ text });
  } catch { return error("تعذّر التوليد عبر الحساب المشترك.", 502); }
  finally { await slot.release(); }
}
