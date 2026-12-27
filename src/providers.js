import { INSTRUCTIONS, lessonRequest } from "../public/experiment.js";

export const PREFERRED=[
 {name:"Qwen Coder",pattern:/^qwen\/.*coder.*:free$/i},
 {name:"Devstral",pattern:/^mistralai\/.*devstral.*:free$/i},
 {name:"DeepSeek V3",pattern:/^deepseek\/.*v3.*:free$/i},
 {name:"ERNIE 5.5 Flash",pattern:/^baidu\/.*ernie.*flash.*:free$/i},
 {name:"Nemotron 3 Ultra",pattern:/^nvidia\/.*nemotron-3-ultra.*:free$/i},
 {name:"Particle-1",pattern:/^particle-ai\/.*particle-1.*:free$/i},
 {name:"Nemotron 3.5 Super VL",pattern:/^nvidia\/.*nemotron-3[.]5-super.*:free$/i},
 {name:"Gemma 4 31B",pattern:/^google\/.*gemma-4-31b.*:free$/i},
 {name:"Dots3 Note",pattern:/^dots-studio\/.*dots.*note.*:free$/i},
 {name:"Nemotron 3.5 Lightning",pattern:/^nvidia\/.*nemotron-3[.]5-lightning.*:free$/i}
];

export function keySlots(env) {
  return [env.OPENROUTER_API_KEY, env.OPENROUTER_API_KEY_2, env.OPENROUTER_API_KEY_3,
    env.OPENROUTER_API_KEY_4, env.OPENROUTER_API_KEY_5].filter(Boolean);
}

export function sharedProvider(env) {
  const keys = keySlots(env);
  const minute = Math.floor(Date.now() / 60000);
  const providers = [];
  if (keys.length) providers.push({ id: "openrouter", key: keys[minute % keys.length] });
  if (env.GROQ_API_KEY) providers.push({ id: "groq", key: env.GROQ_API_KEY, model: env.GROQ_MODEL || "llama-3.3-70b-versatile" });
  if (env.GEMINI_API_KEY) providers.push({ id: "gemini", key: env.GEMINI_API_KEY, model: env.GEMINI_MODEL || "gemini-2.5-flash-lite" });
  return providers.length ? providers[minute % providers.length] : null;
}

const OR = "https://openrouter.ai/api/v1";
const GROQ = "https://api.groq.com/openai/v1";
const GEMINI = "https://generativelanguage.googleapis.com/v1beta";
let catalog = [], catalogUntil = 0;

export function freeCandidates(all) {
  return PREFERRED.map(({ pattern }) => all.find(m =>
    typeof m.id === "string" && m.id.endsWith(":free") && pattern.test(m.id) &&
    [m.pricing?.prompt, m.pricing?.completion].every(price => price === 0 || /^0(?:\.0+)?$/.test(price))
  )?.id).filter(Boolean);
}

async function freeModel() {
  if (Date.now() >= catalogUntil) {
    try {
      const r = await fetch(OR + "/models", { signal: AbortSignal.timeout(4500), redirect: "manual" });
      if (!r.ok) throw Error();
      const data = await r.json();
      catalog = freeCandidates(data.data);
      catalogUntil = Date.now() + 600000;
    } catch { catalog = []; catalogUntil = Date.now() + 60000; }
  }
  return catalog.length ? (catalog.find(id => id.includes("gemma-4-31b")) || catalog[0]) : "openrouter/free";
}

export class ProviderError extends Error {}

function auth({ id, key }) {
  return id === "gemini" ? { "x-goog-api-key": key } : { Authorization: "Bearer " + key };
}

async function checked(response, personal) {
  let data;
  try { data = await response.json(); } catch (e) {
    if (["TimeoutError","AbortError"].includes(e.name)) throw e;
  }
  const code = response.ok ? Number(data?.error?.code) : response.status;
  if (code === 401 || code === 403) throw new ProviderError(personal ?
    "انتهى التفويض أو رُفض. افصل الحساب ثم اربطه مجدداً." : "رفض المزود الاتصال بالمختبر. يمكنك ربط حسابك الخاص.");
  if (code === 503) throw new ProviderError("المزوّد غير متاح مؤقتاً (503). أعد المحاولة أو غيّر الخدمة.");
  if (code === 429) {
    const daily = /free-models-per-day|daily/i.test(JSON.stringify(data?.error || {}));
    throw new ProviderError(daily ?
      "انتهت الحصة اليومية المجانية. انتظر تجددها أو استخدم النسخ واللصق." :
      "رفض المزوّد الطلب (429). قد تكون النماذج مشغولة أو الحصة مستنفدة.");
  }
  if (code === 402) throw new ProviderError("رفض المزود الطلب بسبب حدود الرصيد. يمكنك استخدام النسخ واللصق.");
  if (!response.ok || !data || data.error) throw new ProviderError("رد غير مكتمل من المزوّد (" + (code || response.status) + "). جرّب لاحقاً.");
  return data;
}

export async function testConnection(provider) {
  const url = { openrouter: OR + "/key", groq: GROQ + "/models", gemini: GEMINI + "/models" }[provider.id];
  const r = await fetch(url, { headers: auth(provider), redirect: "manual", signal: AbortSignal.timeout(10000) });
  await checked(r, provider.personal);
  return { ok: true, provider: provider.id, message: "تم التحقق من الاتصال مع " + provider.id + ". لم يُرسل طلب توليد، وقد تختلف إتاحة النماذج." };
}

export async function generate(provider, idea) {
  const deadline = AbortSignal.timeout(104000);
  const { id } = provider;
  const model = id === "openrouter" ? await freeModel() : provider.model;
  const prompt = lessonRequest(idea);
  const messages = [{ role: "system", content: INSTRUCTIONS }, { role: "user", content: prompt }];
  const headers = { ...auth(provider), "Content-Type": "application/json" };
  let url, body;
  if (id === "gemini") {
    url = GEMINI + "/models/" + encodeURIComponent(model) + ":generateContent";
    body = { systemInstruction: { parts: [{ text: INSTRUCTIONS }] },
      contents: [{ role: "user", parts: [{ text: prompt }] }],
      generationConfig: { maxOutputTokens: 5200, temperature: 0.4 } };
  } else {
    url = (id === "groq" ? GROQ : OR) + "/chat/completions";
    body = { model, messages, max_tokens: 5200, temperature: 0.4 };
    if (id === "openrouter") {
      body.reasoning = { effort: "low", exclude: true };
      body.stream = true;
      body.max_tokens = 4000;
      messages[0].content = "Build one concise, working Arabic RTL teaching simulation. Output only an HTML body fragment: inline style, visual scene, labeled touch controls, live calculation with units and reset, then one complete inline script. Use SVG or Canvas. Keep code under 4500 characters. No external resources, networking, links, forms, meta tags, or libraries. Prioritize correct functionality.";
      headers["X-Title"] = "Smart Teacher Lab";
      body.provider = { max_price: { prompt: 0, completion: 0 }, allow_fallbacks: true };
      if (model !== "openrouter/free") {
        body.models = [...new Set([model, ...catalog, "openrouter/free"])].slice(0, 3);
        body.models[body.models.length - 1] = "openrouter/free";
        delete body.model;
      }
    }
  }
  // One generation only. Never use another account or provider on failure.
  const r = await fetch(url, { method: "POST", headers, body: JSON.stringify(body), redirect: "manual", signal: deadline });
  const data = r.ok && r.headers.get("content-type")?.includes("text/event-stream")
    ? await collectStream(r) : await checked(r, provider.personal);
  const choice = data.choices?.[0];
  const message = choice?.message?.content;
  const content = id === "gemini"
    ? (data.candidates?.[0]?.content?.parts || []).filter(p => !p.thought).map(p => p.text || "").join("")
    : Array.isArray(message) ? message.filter(p => p.type === "text").map(p => p.text || "").join("") : message;
  if (choice?.finish_reason === "length" || data.candidates?.[0]?.finishReason === "MAX_TOKENS")
    throw new ProviderError("توقف النموذج قبل إكمال الكود. اختصر فكرة الدرس ثم حاول مجدداً.");
  if (typeof content !== "string" || !content.trim()) throw new ProviderError("أعاد النموذج رداً فارغاً. لم تُنشأ تجربة.");
  return { content, model: data.model || model, provider: id };
}

export async function collectStream(response) {
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let pending = "", text = "", model, finish, bytes = 0;
  try {
    while (true) {
      const {value = "", done} = await reader.read();
      bytes += value.length;
      if (bytes > 4000000) throw new ProviderError("تجاوز الرد الحجم المتاح.");
      const lines = (pending + value + (done ? "\n" : "")).split("\n");
      pending = lines.pop();
      for (const line of lines) {
        if (!line.startsWith("data:")) continue;
        const s = line.slice(5).trim();
        if (!s || s === "[DONE]") continue;
        const part = JSON.parse(s);
        if (part.error) throw new ProviderError("توقف البث من OpenRouter قبل اكتمال التجربة.");
        const choice = part.choices?.[0];
        model ||= part.model;
        if (typeof choice?.delta?.content === "string") text += choice.delta.content;
        if (choice?.finish_reason) finish = choice.finish_reason;
      }
      if (done || finish) break;
    }
  } finally { reader.cancel().catch(() => {}); }
  if (!finish || finish === "error") throw new ProviderError("انقطع البث قبل اكتمال التجربة.");
  return {model, choices:[{finish_reason:finish, message:{content:text}}]};
}
