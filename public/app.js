import {classify} from "./match.js";
import {parseSpec,rules,activityRules,activity} from "./spec.js";
import { buildExperiment, INSTRUCTIONS, lessonRequest, standalone } from "./experiment.js";
import { templates, wrap } from "./templates.js";

const $ = id => document.getElementById(id);
const LIBRARY = "smartTeacherLibraryV1", DRAFT = "lab:connect-draft";
let info = null, busy = "", library = [], current = null, healthSequence = 0;
const channel = typeof BroadcastChannel === "function" ? new BroadcastChannel("lab:accounts") : null;

function status(text, kind = "") {
  $("status").textContent = text;
  $("status").dataset.kind = kind;
}
function count() { $("counter").textContent = $("prompt").value.length + " / 3500"; }
$("prompt").oninput = count;

async function inquiry(data){
 const r=await fetch("./inquiry.txt");if(!r.ok)throw Error("تعذر فتح النشاط");
 return buildExperiment((await r.text()).replace("__DATA__",()=>JSON.stringify(data).replaceAll("<","\\u003c")));
}
$("journal").onclick=async()=>{
 if(busy)return;
 const title=$("prompt").value.trim().slice(0,100)||"دفتر القياسات";
 try{preview({title,html:await inquiry({title})});status("دفتر محلي لإدخال قياساتك. لا يتصل بأي مزوّد.")}catch(e){status(e.message,"error")}
};
$("instant").onclick=async()=>{
 if(busy)return;
 const prompt=$("prompt").value.trim(),note=$("instantNote");
 try{
  if(/دور[ةه] (?:ال)?م(?:اء|ياه)|التبخر|التكاثف|water cycle/i.test(prompt)){
    const r=await fetch("./cycle.txt");if(!r.ok)throw Error("تعذر فتح دورة الماء");
    preview({title:"رحلة قطرة ماء",html:buildExperiment(await r.text()),prompt});note.textContent="نموذج محلي تعليمي. قيم الانتقال افتراضية.";return;
  }
  const match=classify(prompt,await (await fetch("./scenes.json")).json());
  if(!match){note.textContent="ما عندي محاكاة محلية مطابقة. اختر «نشاط لأي درس» ثم اضغط «ولّد عبر الإنترنت»، أو استخدم دفتر القياسات."; $("format").value="activity";return}
  if(match==="classic"){note.textContent="راجع القيم قبل التجربة.";return $("localLab").click()}
  preview({title:match.title,spec:match,html:await atlas(match),prompt});
  note.textContent="محاكاة محلية • راجع قيم البداية. للقيم غير المذكورة استخدمنا أمثلة.";status(note.textContent,"success");
 }catch(e){note.textContent=e.message}
};
const past=[],future=[];
const initial={scene:"lens",a:30,b:10,title:"عدسة مجمّعة",goal:"متى تصبح الصورة وهمية؟"};
async function atlas(spec=initial){
  const res=await fetch("./atlas.txt");
  if(!res.ok)throw Error("تعذر فتح المحرك المحلي.");
  const source=(await res.text()).replace("__SPEC__",()=>JSON.stringify(spec).replaceAll("<","\\u003c"));
  return buildExperiment(source);
}
$("atlas").onclick=async()=>{
 if(busy)return;
 try {preview({title:"مختبر الاستكشاف",spec:initial,html:await atlas()});status("المحاكاة محلية. لم نرسل وصف الدرس.")}catch(e){status(e.message,"error")}
};
$("back").onclick=()=>{if(!busy&&past.length){future.push(current);preview(past.pop(),false,false)}};
$("forward").onclick=()=>{if(!busy&&future.length){past.push(current);preview(future.pop(),false,false)}};
$("edit").onclick=()=>{
 if(!current||busy)return;
 if(current.spec){
   const s={...current.spec};
   const goal=window.prompt("سؤال الاستكشاف",s.goal);if(!goal)return;
   s.goal=goal;
   const values=window.prompt("قيمتا البداية بالترتيب، افصل بفاصلة",s.a+","+s.b);if(!values)return;
   const pair=values.split(/[,،]/);if(pair.length!==2||pair.some(x=>!x.trim()))return status("أدخل قيمتين.","error");
   [s.a,s.b]=pair.map(Number);
   try{parseSpec(JSON.stringify(s));atlas(s).then(html=>preview({...current,html,spec:s})).catch(e=>status(e.message,"error"))}catch(e){status(e.message,"error")}
 }else{
   $("manualBtn").click();$("pasted").value=current.html;
 }
};
function preview(item, move = true, record=true) {
  if(record&&current){past.push(current);if(past.length>10)past.shift();future.length=0}
  $("back").disabled=!past.length;$("forward").disabled=!future.length;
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
$("localLab").onclick = async () => {
  if (busy) return;
  const prompt = $("prompt").value.trim();
  try {
    const response = await fetch("./local.txt");
    if (!response.ok) throw Error();
    const source = (await response.text()).replace("__IDEA__", () => JSON.stringify(prompt).replaceAll("<", "\\u003c"));
    preview({title:"مختبر محلي", prompt, html:buildExperiment(source)});
    status("تجربة محلية من ستة نماذج. لم يُرسل الوصف إلى أي مزوّد.", "success");
  } catch { status("تعذر تحميل المختبر المحلي. حدّث الصفحة.", "error"); }
};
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

function controls() {
  const unavailable = !info?.configured || !!busy;
  $("format").disabled=!!busy;
  $("generate").disabled = unavailable;
  $("test").disabled = unavailable;
  $("generateText").textContent = busy === "generate" ? "جارٍ إنشاء التجربة…" : "ولّد عبر الإنترنت";
  $("test").textContent = busy === "test" ? "جارٍ الفحص…" : "اختبار الاتصال";
  $("cooldown").textContent =
    busy === "generate" ? "بانتظار النتيجة…" : "جاهز للطلب التالي";
  $("accountBtn").disabled = !!busy;
  $("connect").disabled = !info || !!busy;
  $("disconnect").disabled = !!busy;
  $("manualBtn").disabled = busy === "generate";
  $("libraryBtn").disabled = busy === "generate";
  for (const b of document.querySelectorAll("[data-preset]")) b.disabled = busy === "generate";
}

async function request(path, body) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), path === "generate" ? 113000 : 18000);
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
  if (busy || !info?.configured) return;
  const prompt = $("prompt").value.trim();
  if (kind === "generate" && prompt.length < 2) {
    status("اكتب موضوع الدرس.", "error");
    $("prompt").focus();
    return;
  }
  busy = kind;
  controls();
  const generate = kind === "generate";
  status(generate ? "جارٍ إنشاء التجربة. يمكنك إعادة المحاولة فور انتهاء الطلب." : "جارٍ التحقق من الاتصال دون توليد تجربة…");
  try {
    const data = await request(kind, { mode: info.linked ? "personal" : "guest", ...(generate ? { prompt:prompt.length<12?"درس تفاعلي عن "+prompt:prompt, format:$("format").value } : {}) });
    if (generate) {
      if($("format").value==="activity"){
        const lesson=activity(JSON.stringify(data.activity));
        preview({title:lesson.title,prompt,html:await inquiry(lesson)});
      }else if($("format").value==="spec"){
        if(!data.spec)throw Error("خادم الموقع لم يفعّل التوليد الهجين بعد.");
        const spec=parseSpec(JSON.stringify(data.spec));
        preview({html:await atlas(spec),title:spec.title,spec,prompt});
      }else preview({ html: data.html, title: prompt.slice(0, 65), prompt });
      status("تم إنشاء التجربة باستخدام " + data.model + ". راجع الدقة العلمية قبل التدريس.", "success");
      $("savedStatus").textContent = "تم إنشاء التجربة. جرّب عناصر التحكم قبل الحفظ.";
    } else status(data.message, "success");
  } catch (e) {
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
  const task = $("format").value==="activity"?activityRules+"\n"+idea:$("format").value==="spec" ? rules+"\n"+idea : INSTRUCTIONS + "\n\n" + lessonRequest(idea);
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
$("import").onclick = async () => {
  try {
    const prompt = $("manualPrompt").value.trim();
    const raw=$("pasted").value.trim();
    const lesson=raw.includes('"trials"')&&/^(?:\{|```json)/i.test(raw)?activity(raw):null;
    const spec=!lesson&&/^(?:\{|```json)/i.test(raw)?parseSpec(raw):null;
    const html=lesson?await inquiry(lesson):spec?await atlas(spec):buildExperiment(raw);
    $("manual").close();
    $("pasted").value = "";
    preview({ title: lesson?.title || spec?.title || prompt.slice(0, 65) || "تجربة مستوردة", prompt, html, spec });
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
  else {try{preview({title:"مختبر الاستكشاف",spec:initial,html:await atlas()},false)}catch{preset("ohm",false)}}
  $("prompt").value = draft?.prompt || "";
  count();
  readLibrary();
  controls();
  await refreshAccount(true);
  if (result === "success" && info?.linked) {
    channel?.postMessage("refresh");
    status("تم ربط حساب OpenRouter. يمكنك إنشاء تجربتك الآن باستخدام النماذج المجانية.", "success");
  } else if (result) {
    status(result === "cancelled" ? "أُلغي الربط. يمكنك المتابعة دون حساب." :
      "لم يكتمل الربط. افتح «ربط حسابي» وحاول من المتصفح نفسه.", "error");
  }
}

window.addEventListener("storage", e => {
  if (e.key === LIBRARY) readLibrary();
});
window.addEventListener("pageshow", e => {
  if (e.persisted) { busy = ""; $("account").close(); refreshAccount(); }
});
if (channel) channel.onmessage = () => { if (!busy) refreshAccount(); };
init();
