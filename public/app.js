import { buildExperiment, INSTRUCTIONS, lessonRequest, standalone } from "./experiment.js";
import { templates, wrap } from "./templates.js";

const $ = id => document.getElementById(id);
const LIBRARY = "smartTeacherLibraryV1", DRAFT = "lab:connect-draft";
const timers = { generate: "smartTeacherNextRequestAt", test: "lab:testAt" };
const until = { generate: 0, test: 0 };
let info = null, busy = "", library = [], current = null, healthSequence = 0;
const channel = typeof BroadcastChannel === "function" ? new BroadcastChannel("lab:accounts") : null;

function status(text, kind = "") {
  $("status").textContent = text;
  $("status").dataset.kind = kind;
}
function count() { $("counter").textContent = $("prompt").value.length + " / 3500"; }
$("prompt").oninput = count;

function preview(item, move = true) {
  current = item;
  $("title").value = item.title;
  $("savedStatus").textContent = "";
  const frame = document.createElement("iframe");
  frame.setAttribute("sandbox", "allow-scripts");
  frame.setAttribute("referrerpolicy", "no-referrer");
  frame.title = item.title || "التجربة";
  frame.srcdoc = item.html;
  $("stage").replaceChildren(frame);
  document.querySelectorAll("[data-preset]").forEach(b => {
    b.setAttribute("aria-pressed", String(b.dataset.preset === item.preset));
  });
  if (move && matchMedia("(max-width:850px)").matches) $("preview").scrollIntoView({ block: "start" });
}
function preset(name, move = true) {
  const t = templates[name];
  if (move) {
    $("prompt").value = t.prompt;
    count();
    status("التجربة الجاهزة متاحة دون الاتصال بخدمة ذكاء اصطناعي.", "success");
  }
  preview({ title: t.title, prompt: t.prompt, html: wrap(t.inner), preset: name }, move);
}
document.querySelectorAll("[data-preset]").forEach(b => b.onclick = () => preset(b.dataset.preset));
document.querySelectorAll("[data-close]").forEach(b => b.onclick = () => b.closest("dialog").close());

function loadTimers() {
  for (const kind of Object.keys(timers)) {
    try {
      const value = Number(localStorage.getItem(timers[kind]) || 0);
      until[kind] = value <= Date.now() + 61000 ? value : 0;
    } catch { /* The in-memory clock and server guard remain available. */ }
  }
  controls();
}
function setTimer(kind, ms) {
  until[kind] = ms > 0 ? Date.now() + ms : 0;
  try { localStorage.setItem(timers[kind], String(until[kind])); } catch {}
  controls();
}
const seconds = kind => Math.max(0, Math.ceil((until[kind] - Date.now()) / 1000));
function controls() {
  const left = seconds("generate"), check = seconds("test");
  const unavailable = !info?.configured || !!busy;
  $("generate").disabled = unavailable || left > 0;
  $("test").disabled = unavailable || check > 0;
  $("generateText").textContent = busy === "generate" ? "جارٍ إنشاء التجربة…" : "إنشاء التجربة";
  $("test").textContent = busy === "test" ? "جارٍ الفحص…" : check ? "فحص بعد " + check + " ث" : "اختبار الاتصال";
  $("cooldown").textContent = left ? "التوليد التالي بعد " + left + " ثانية" :
    busy === "generate" ? "بانتظار النتيجة…" : "محاولة توليد واحدة كل دقيقة";
  $("accountBtn").disabled = !!busy;
  $("connect").disabled = !info || !!busy;
  $("disconnect").disabled = !!busy;
  $("manualBtn").disabled = busy === "generate";
  $("libraryBtn").disabled = busy === "generate";
  for (const b of document.querySelectorAll("[data-preset]")) b.disabled = busy === "generate";
}

async function request(path, body) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), path === "generate" ? 74000 : 18000);
  try {
    const response = await fetch("/api/" + path, {
      method: body ? "POST" : "GET", signal: controller.signal, credentials: "same-origin", cache: "no-store",
      headers: body ? { "content-type": "application/json" } : {},
      body: body ? JSON.stringify(body) : undefined
    });
    let data;
    try { data = await response.json(); } catch { throw Error("وصل رد غير مفهوم من الخادم."); }
    if (!response.ok) {
      const err = new Error(data.error || "لم يكتمل الطلب.");
      err.http = response.status;
      err.waitMs = data.waitMs ?? Number(response.headers.get("retry-after") || 0) * 1000;
      throw err;
    }
    return data;
  } catch (e) {
    if (e.name === "AbortError") throw Error("انتهت مهلة الاتصال. لم نتمكن من تأكيد النتيجة.");
    if (e instanceof TypeError) throw Error("تعذّر الاتصال بالمختبر. تحقّق من الإنترنت.");
    throw e;
  } finally { clearTimeout(timer); }
}

async function refreshAccount(initial = false) {
  const seq = ++healthSequence;
  try {
    const fetchHealth = () => request("health");
    // Prevent two first-open tabs from creating independent identities.
    const data = navigator.locks?.request ?
      await navigator.locks.request("lab:session", fetchHealth) : await fetchHealth();
    if (seq !== healthSequence) return;
    info = data;
    if (!busy || busy === "disconnect") {
      setTimer("generate", data.waitMs);
      setTimer("test", data.testWaitMs);
    }
    $("connection").textContent = info.linked ? "حسابي في OpenRouter" : info.shared ? "وضع الضيف" : "وضع يدوي";
    $("connection").dataset.ready = String(info.configured);
    $("accountText").textContent = info.linked ? "حسابي مرتبط" : "ربط حسابي";
    $("accountBtn").dataset.linked = String(info.linked);
    $("unlinked").hidden = !!info.linked;
    $("linked").hidden = !info.linked;
    if (info.linked) {
      const date = new Date(info.linkedUntil).toLocaleDateString("ar", { day: "numeric", month: "long" });
      $("linkInfo").textContent = "يستخدم المختبر النماذج المجانية فقط. ينتهي الربط في " + date +
        " أو عند انتهاء التفويض. المهلة " + (info.limitScope === "account" ? "مشتركة بين أجهزتك لهذا الحساب." : "خاصة بهذا المتصفح.");
      if (initial) status("حسابك مرتبط. سيُستخدم نموذج مجاني من OpenRouter عند إنشاء التجربة.", "success");
    } else if (!info.shared) {
      status("اربط حساب OpenRouter لتوليد تجربة مباشرة، أو استخدم النسخ واللصق.", "");
    }
  } catch (e) {
    if (seq !== healthSequence) return;
    info = null;
    $("connection").textContent = "الاتصال غير متاح";
    $("connection").dataset.ready = "false";
    if (initial) status(e.message + " يمكنك استخدام التجارب الجاهزة والنسخ واللصق.", "error");
  } finally { controls(); }
}

async function run(kind) {
  if (busy || !info?.configured || seconds(kind)) return;
  const prompt = $("prompt").value.trim();
  if (kind === "generate" && prompt.length < 12) {
    status("اكتب فكرة الدرس في 12 حرفاً على الأقل.", "error");
    $("prompt").focus();
    return;
  }
  busy = kind;
  setTimer(kind, 60000);
  const generate = kind === "generate";
  status(generate ? "جارٍ إنشاء التجربة. قد يستغرق ذلك دقيقة." : "جارٍ التحقق من الاتصال دون توليد تجربة…");
  try {
    const data = await request(kind, { mode: info.linked ? "personal" : "guest", ...(generate ? { prompt } : {}) });
    setTimer(kind, data.waitMs);
    if (generate) {
      preview({ html: data.html, title: prompt.slice(0, 65), prompt });
      status("تم إنشاء التجربة باستخدام " + data.model + ". راجع الدقة العلمية قبل التدريس.", "success");
      $("savedStatus").textContent = "تم إنشاء التجربة. جرّب عناصر التحكم قبل الحفظ.";
    } else status(data.message, "success");
  } catch (e) {
    if (e.http) setTimer(kind, e.waitMs);
    status((generate ? "لم تُنشأ تجربة جديدة. " : "تعذّر الفحص. ") + e.message, "error");
    if (e.http === 409 || e.http === 428) await refreshAccount();
  } finally { busy = ""; controls(); }
}
$("test").onclick = () => run("test");
$("generate").onclick = () => run("generate");

$("accountBtn").onclick = async () => {
  $("accountStatus").textContent = "";
  $("account").showModal();
  if (!info) {
    await refreshAccount();
    if (!info) $("accountStatus").textContent = "تعذّر الاتصال بالمختبر. تحقّق من الشبكة وحاول مجدداً.";
  }
};
$("connect").onclick = async () => {
  if (busy) return;
  busy = "connect";
  controls();
  $("accountStatus").textContent = "";
  try {
    const data = await request("connect", {});
    const url = new URL(data.url);
    if (url.origin !== "https://openrouter.ai" || url.pathname !== "/auth") throw Error("عنوان الربط غير صالح.");
    try {
      sessionStorage.setItem(DRAFT, JSON.stringify({
        prompt: $("prompt").value, current: { ...current, title: $("title").value }
      }));
    } catch {}
    location.assign(url.href);
  } catch (e) {
    $("accountStatus").textContent = e.message;
    busy = "";
    controls();
  }
};
$("disconnect").onclick = async () => {
  if (busy) return;
  busy = "disconnect";
  controls();
  try {
    await request("disconnect", {});
    channel?.postMessage("refresh");
    await refreshAccount();
    $("account").close();
    status("فُصل حسابك عن المختبر. يمكنك إبطال المفتاح من إعدادات OpenRouter أيضاً.", "success");
  } catch (e) { $("accountStatus").textContent = e.message; }
  finally { busy = ""; controls(); }
};

$("manualBtn").onclick = () => {
  $("manualPrompt").value = $("prompt").value;
  $("copyStatus").textContent = $("importStatus").textContent = "";
  $("copyFallback").hidden = true;
  $("manual").showModal();
};
$("manualPrompt").oninput = () => {
  $("prompt").value = $("manualPrompt").value;
  count();
  $("copyStatus").textContent = "";
  $("copyFallback").hidden = true;
};
$("copy").onclick = async () => {
  const idea = $("manualPrompt").value.trim();
  if (idea.length < 12) {
    $("copyStatus").textContent = "اكتب فكرتك في 12 حرفاً على الأقل.";
    $("manualPrompt").focus();
    return;
  }
  const task = INSTRUCTIONS + "\n\n" + lessonRequest(idea);
  try {
    await navigator.clipboard.writeText(task);
    $("copyStatus").textContent = "تم النسخ. افتح الخدمة التي تفضّلها.";
  } catch {
    $("copyFallback").hidden = false;
    $("copyFallback").value = task;
    $("copyFallback").select();
    $("copyStatus").textContent = "انسخ النص المحدد يدوياً.";
  }
};
$("import").onclick = () => {
  try {
    const prompt = $("manualPrompt").value.trim();
    const html = buildExperiment($("pasted").value);
    $("manual").close();
    $("pasted").value = "";
    preview({ title: prompt.slice(0, 65) || "تجربة مستوردة", prompt, html });
    status("تم عرض الكود على جهازك. راجع التجربة واختبرها قبل مشاركتها.", "success");
  } catch (e) { $("importStatus").textContent = e.message; }
};

function readLibrary() {
  try {
    const items = JSON.parse(localStorage.getItem(LIBRARY) || "[]");
    library = Array.isArray(items) ? items.filter(x => typeof x?.html === "string") : [];
  } catch { library = []; }
  $("count").textContent = library.length;
}
function saveLibrary(items) {
  try {
    localStorage.setItem(LIBRARY, JSON.stringify(items));
    readLibrary();
    return true;
  } catch {
    $("savedStatus").textContent = "تعذّر الحفظ في المتصفح. يمكنك تنزيل ملف HTML.";
    return false;
  }
}
$("save").onclick = () => {
  readLibrary();
  const item = { ...current, id: current.id || crypto.randomUUID(), title: $("title").value.trim() || "تجربة تعليمية" };
  if (saveLibrary([item, ...library.filter(x => x.id !== item.id)])) {
    current = item;
    $("savedStatus").textContent = "حُفظت التجربة في مكتبتك على هذا الجهاز.";
  }
};
$("download").onclick = () => {
  const url = URL.createObjectURL(new Blob([standalone(current.html)], { type: "text/html;charset=utf-8" }));
  const a = document.createElement("a");
  a.href = url;
  a.download = "smart-teacher-experiment.html";
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10000);
};
function showLibrary() {
  readLibrary();
  const list = $("libraryItems");
  list.replaceChildren();
  if (!library.length) list.textContent = "لم تحفظ أي تجربة على هذا الجهاز بعد.";
  for (const item of library) {
    const row = document.createElement("div"), name = document.createElement("strong");
    const open = document.createElement("button"), del = document.createElement("button"), actions = document.createElement("div");
    row.className = "item";
    name.textContent = item.title;
    open.textContent = "فتح";
    open.onclick = () => {
      $("library").close();
      $("prompt").value = item.prompt || "";
      count();
      preview(item);
      status("تم فتح التجربة المحفوظة.", "success");
    };
    del.className = "danger";
    del.textContent = "حذف";
    del.onclick = () => {
      if (confirm("حذف هذه التجربة من مكتبتك؟") && saveLibrary(library.filter(x => x.id !== item.id))) showLibrary();
    };
    actions.append(open, del);
    row.append(name, actions);
    list.append(row);
  }
  if (!$("library").open) $("library").showModal();
}
$("libraryBtn").onclick = showLibrary;
$("fullscreen").onclick = async () => {
  try {
    if (document.fullscreenElement) await document.exitFullscreen();
    else await $("stage").requestFullscreen();
  } catch { $("savedStatus").textContent = "ملء الشاشة غير مدعوم على هذا الجهاز."; }
};

async function init() {
  const result = new URLSearchParams(location.hash.slice(1)).get("link");
  if (result) history.replaceState(null, "", "/");
  let draft;
  try {
    draft = JSON.parse(sessionStorage.getItem(DRAFT) || "null");
    sessionStorage.removeItem(DRAFT);
  } catch {}
  if (draft?.current?.html) preview(draft.current, false);
  else preset("ohm", false);
  $("prompt").value = draft?.prompt || "";
  count();
  readLibrary();
  loadTimers();
  await refreshAccount(true);
  if (result === "success" && info?.linked) {
    channel?.postMessage("refresh");
    status("تم ربط حساب OpenRouter. يمكنك إنشاء تجربتك الآن باستخدام النماذج المجانية.", "success");
  } else if (result) {
    status(result === "cancelled" ? "أُلغي الربط. يمكنك المتابعة دون حساب." :
      "لم يكتمل الربط. افتح «ربط حسابي» وحاول من المتصفح نفسه.", "error");
  }
}

setInterval(controls, 1000);
window.addEventListener("storage", e => {
  if (Object.values(timers).includes(e.key)) loadTimers();
  if (e.key === LIBRARY) readLibrary();
});
window.addEventListener("pageshow", e => {
  if (e.persisted) { busy = ""; $("account").close(); refreshAccount(); }
});
if (channel) channel.onmessage = () => { if (!busy) refreshAccount(); };
init();
