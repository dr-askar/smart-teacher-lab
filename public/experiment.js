// Shared by the Worker and the local paste/import flow.
export const INSTRUCTIONS = `You are a senior educational simulation designer, curriculum specialist and expert JavaScript developer. Create an ENGAGING, pedagogically meaningful, visually polished interactive experiment for an Arabic-speaking teacher. Output only an HTML BODY FRAGMENT with inline <style> and <script>, never a full HTML document, never markdown.

DESIGN QUALITY: make a genuine simulation, not a trivial counter or a generic quiz. Choose a visual metaphor appropriate to the subject: apparatus, circuit, beakers, geometry diagram, animated objects, or SVG diagram. Provide a clear learning objective, a real-world scenario, 2-3 meaningful adjustable variables or choices, a visually changing simulation, scientifically accurate calculations and units, immediate explanatory feedback, a reset button, and one prediction/challenge question with a reveal/check answer. Explain causal relationships and limits. Use Arabic RTL labels, beautiful responsive layout, high-contrast colors and 44px touch targets and accessible buttons. Keep the educational interaction central; avoid decorative clutter.

IMPLEMENTATION: HTML fragment only. Inline CSS scoped under .lab-experiment. One inline script in an IIFE that selects elements within .lab-experiment and wires events with addEventListener. Include <div class="lab-experiment"> as the root. Use SVG and CSS animations when useful. Do not rely on remote assets, imports, fetch, external URLs, libraries, iframes, document.write, eval, localStorage, or browser permissions. No external data. Do not fake physical accuracy: state simplifications. Ensure JavaScript syntax is valid, controls update both numerical results and visual state. Target roughly 4500-10000 characters; prioritize working controls over verbose text. Output code only.
Make the interface usable at 320px width and on a classroom screen. For an educational game, make the challenge playable with clear rules, scoring and a restart button. Finish with the complete script and closing tags.`;

export const lessonRequest = idea => "صمّم التجربة التالية بالعربية وأعد كود HTML فقط.\n" + idea;

export function buildExperiment(source) {
  let fragment = String(source || "").trim();
  if (fragment.length > 80000) throw Error("الكود طويل جداً. اطلب نسخة أقصر من التجربة.");
  const fenced = fragment.match(/```(?:html)?\s*([\s\S]*?)```/i);
  if (fenced) fragment = fenced[1].trim();
  if (/<(?:html|body)\b/i.test(fragment)) {
    const body = fragment.match(/<body\b[^>]*>([\s\S]*?)<\/body\s*>/i);
    if (!body) throw Error("صفحة التجربة ناقصة. اطلب الكود كاملاً.");
    const head = fragment.match(/<head\b[^>]*>([\s\S]*?)<\/head\s*>/i)?.[1] || "";
    const styles = head.match(/<style\b[^>]*>[\s\S]*?<\/style\s*>/gi) || [];
    fragment = styles.join("") + body[1];
  }
  // Reject common incomplete and remote outputs. Isolation is provided by
  // the sandbox + CSP, not by HTML pattern matching.
  if (!/<(?:input|button|select|canvas)\b/i.test(fragment) ||
      !/<script\b[^>]*>\s*[^<]/i.test(fragment) ||
      fragment.match(/<script\b/gi)?.length !== fragment.match(/<\/script\s*>/gi)?.length) {
    throw Error("التجربة ناقصة. يلزم كود HTML فيه عناصر تحكم وJavaScript كامل.");
  }
  if (/<(?:iframe|frame|object|embed|form|base|meta|link|portal)\b/i.test(fragment) ||
      /\b(?:fetch|XMLHttpRequest|WebSocket|importScripts|eval|sendBeacon|import)\s*\(/i.test(fragment) ||
      /<script\b[^>]*\bsrc\s*=/i.test(fragment) ||
      /\b(?:href|src|action)\s*=\s*["']?\s*(?:https?:|\/\/|javascript:)/i.test(fragment) ||
      /\b(?:window|document|top|self)\.location\b/i.test(fragment)) {
    throw Error("الكود يحتوي على روابط أو أوامر غير مدعومة. اطلب تجربة تعمل دون إنترنت.");
  }
  return '<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">' +
    '<meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="no-referrer">' +
    '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; script-src \'unsafe-inline\'; style-src \'unsafe-inline\'; img-src data: blob:; connect-src \'none\'; base-uri \'none\'; form-action \'none\'">' +
    '<style>body{font:16px system-ui,Tahoma,sans-serif;color:#142541;background:#fff;line-height:1.65;padding:12px;margin:0}*{box-sizing:border-box}button,input,select{font:inherit;max-width:100%}button{cursor:pointer}svg,canvas{max-width:100%}</style></head><body>' +
    fragment + '</body></html>';
}

// Keep the same sandbox boundary when a saved experiment is opened as a file.
export function standalone(html) {
  const escaped = html.replaceAll("&", "&amp;").replaceAll('"', "&quot;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
  return '<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>مختبر المعلم الذكي</title>' +
    '<style>body{margin:0}iframe{display:block;width:100%;height:100vh;height:100dvh;border:0}</style>' +
    '<iframe title="التجربة" sandbox="allow-scripts" referrerpolicy="no-referrer" srcdoc="' + escaped + '"></iframe></html>';
}
