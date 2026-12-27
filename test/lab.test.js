import test from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { Miniflare, convertV4MiniflareOptions } from "miniflare";
import { buildExperiment, standalone } from "../public/experiment.js";
import { freeCandidates } from "../src/providers.js";

const origin = "https://school.example";
const idea = "محاكاة قانون أوم وقياس التيار الكهربائي";
const sample = '<button onclick="this.textContent=2">1</button><script>void 0</script>';
const mockKey = "EXAMPLE-PERSONAL-CREDENTIAL";
const labKey = "EXAMPLE-SHARED-CREDENTIAL";
function fixture(t, { mobile = false, shared = true, error = false, missingOwner = false } = {}) {
  const calls = [];
  const mf = new Miniflare(convertV4MiniflareOptions({
    modules: ["src/worker.js", "src/providers.js", "src/session.js", "public/experiment.js","public/spec.js"].map(path => ({ type: "ESModule", path })),
    cf: false, compatibilityDate: "2026-09-01",
    bindings: mobile ? { LAB_GEMINI_KEY: labKey } : shared ? { OPENROUTER_API_KEY: labKey } : {},
    durableObjects: { TEACHERS: { className: "TeacherSession", useSQLite: true } },
    ratelimits: { SESSION_LIMIT: { namespace_id: "1002", simple: { limit: 120, period: 60 } } },
    outboundService: async req => {
      const { pathname } = new URL(req.url);
      const body = req.method === "POST" ? await req.json() : null;
      const auth = req.headers.get("authorization");
      calls.push({ pathname, body, auth });
      if (pathname === "/v1beta/interactions") {
        assert.equal(req.headers.get("x-goog-api-key"), labKey);
        assert.equal(body.store, false);
        assert.equal(body.model, "gemini-3.8-flash");
        return Response.json({status: "completed", steps: [{type: "model_output", content: [{type: "text", text: error ? labKey : sample}]}]});
      }
      if (pathname === "/api/v1/auth/keys") {
        if (body.code === "bad") return Response.json({ error: mockKey }, { status: 400 });
        return Response.json({ key: mockKey, user_id: missingOwner ? null : "user-" + body.code });
      }
      if (pathname === "/api/v1/models") return Response.json({ data: [] });
      if (pathname === "/api/v1/key") return Response.json({ data: { usage: 12345 } });
      if (pathname === "/api/v1/chat/completions") {
        await new Promise(resolve => setTimeout(resolve, 50));
        if (error) return Response.json({ error: { message: "free-models-per-day " + mockKey } }, { status: 429 });
        return Response.json({ model: "fixture:free", choices: [{ message: { content: body.response_format ? JSON.stringify({scene:"ohm",a:12,b:6,title:"أوم",goal:"كيف يتغير التيار؟"}) : sample } }] });
      }
      return new Response(null, { status: 404 });
    }
  }));
  t.after(() => mf.dispose());
  return { calls, browser() {
    const cookies = new Map();
    const send = async (path, body, extraHeaders) => {
      const r = await mf.dispatchFetch(origin + "/api/" + path, {
        method: body ? "POST" : "GET", redirect: "manual",
        headers: {
          "CF-Connecting-IP": "192.0.2.1",
          cookie: Array.from(cookies, ([k,v]) => k + "=" + v).join("; "),
          ...(body ? { "content-type": "application/json", origin } : {}), ...extraHeaders
        }, body: body && JSON.stringify(body)
      });
      const cookie = r.headers.get("set-cookie");
      if (cookie) {
        assert.match(cookie, /HttpOnly; Secure; SameSite=Lax/);
        const [name, value] = cookie.split(";")[0].split("=");
        cookies.set(name, value);
      }
      const result = await r.text();
      for (const secret of [mockKey, labKey]) {
        assert.ok(!result.includes(secret));
        assert.ok(!JSON.stringify([...r.headers]).includes(secret));
      }
      return { status: r.status, data: result ? JSON.parse(result) : null, headers: r.headers };
    };
    return { send, cookies, async start() {
      const health = await send("health");
      assert.equal(health.status, 200);
      const res = await send("connect", {});
      assert.equal(res.status, 200, JSON.stringify(res.data));
      const url = new URL(res.data.url);
      assert.equal(url.origin + url.pathname, "https://openrouter.ai/auth");
      assert.equal(url.searchParams.get("callback_url"), origin + "/api/oauth/callback");
      assert.equal(url.searchParams.get("code_challenge_method"), "S256");
      assert.equal(url.searchParams.get("expiration"), "7-days");
      assert.ok(!url.searchParams.has("code_verifier"));
      return url.searchParams;
    }, async link(code) {
      const info = await this.start();
      const path = "oauth/callback?code=" + code + "&state=" + info.get("state");
      const res = await send(path);
      assert.equal(res.status, 303);
      assert.equal(res.headers.get("location"), "/#link=success");
      const entry = calls.findLast(c => c.pathname.endsWith("/auth/keys"));
      assert.equal(createHash("sha256").update(entry.body.code_verifier).digest("base64url"), info.get("code_challenge"));
      return path;
    }};
  }};
}

test("login works without owner secrets, personal mode is isolated and revocable", async t => {
  const { browser, calls } = fixture(t, { shared: false });
  const a = browser(), b = browser();
  const url = await a.link("first");
  const info = (await a.send("health")).data;
  assert.equal(info.linked, true);
  assert.equal(info.shared, false);
  assert.equal(info.limitScope, "account");
  assert.equal((await a.send(url)).headers.get("location"), "/#link=expired");
  assert.equal(calls.length, 1);
  assert.equal((await b.send("health")).data.linked, false);
  assert.equal((await b.send("generate", { prompt: idea })).status, 503);
  assert.equal((await a.send("generate", { prompt: idea })).status, 409);
  const check = await a.send("test", { mode: "personal" });
  assert.equal(check.status, 200);
  assert.equal(check.data.usage, undefined);
  assert.equal((await a.send("test", { mode: "personal" })).status, 200);
  const generated = await a.send("generate", { prompt: idea, mode: "personal" });
  assert.equal(generated.status, 200);
  assert.match(generated.data.html, /Content-Security-Policy/);
  const call = calls.at(-1);
  assert.equal(call.auth, "Bearer " + mockKey);
  assert.equal(call.body.model, "openrouter/free");
  assert.deepEqual(call.body.provider.max_price, { prompt: 0, completion: 0 });
  assert.equal((await a.send("disconnect", {})).status, 200);
  assert.equal((await a.send("health")).data.linked, false);
  assert.equal((await a.send("generate", { prompt: idea, mode: "personal" })).status, 409);
});

test("OAuth rejects forged, cancelled, cross-session and failed callbacks without disclosure", async t => {
  const { browser, calls } = fixture(t);
  const a = browser(), b = browser();
  const info = await a.start();
  await b.send("health");
  const path = "oauth/callback?code=bad&state=" + info.get("state");
  assert.equal((await b.send(path)).headers.get("location"), "/#link=expired");
  assert.equal((await a.send(path + "abc")).headers.get("location"), "/#link=expired");
  assert.equal((await a.send("oauth/callback?error=access_denied")).headers.get("location"), "/#link=cancelled");
  assert.equal(calls.length, 0);
  assert.equal((await a.send(path)).headers.get("location"), "/#link=failed");
  assert.equal((await a.send(path)).headers.get("location"), "/#link=expired");
  assert.equal((await a.send("health")).data.linked, false);
  assert.equal(calls.length, 1);
});

test("same IP, independent guests, atomic double-click and no cooldown on malformed input", async t => {
  const { browser, calls } = fixture(t);
  const a = browser(), b = browser();
  const post = { prompt: idea };
  assert.equal((await a.send("generate", post)).status, 428);
  await Promise.all([a.send("health"), b.send("health")]);
  assert.equal((await a.send("connect", {}, { origin: "https://external.example" })).status, 403);
  assert.equal((await a.send("generate", { prompt: "x" })).status, 400);
  const results = await Promise.all([a.send("generate", post), a.send("generate", post), b.send("generate", post)]);
  assert.deepEqual(results.slice(0, 2).map(x => x.status).sort(), [200, 429]);
  assert.equal(results[2].status, 200);
  assert.equal((await a.send("health")).data.waitMs, 0);
  assert.equal(calls.filter(c => c.pathname.endsWith("completions")).length, 2);
});

test("same OpenRouter user on two devices shares an in-flight lock, another user is independent", async t => {
  const { browser, calls } = fixture(t);
  const a = browser(), b = browser(), c = browser();
  await a.link("one");
  await b.link("one");
  await c.link("two");
  const payload = { prompt: idea, mode: "personal" };
  const responses = await Promise.all([a.send("generate", payload), b.send("generate", payload)]);
  assert.deepEqual(responses.map(r => r.status).sort(), [200, 429]);
  assert.equal((await b.send("health")).data.waitMs,0);
  assert.equal((await c.send("generate", payload)).status, 200);
  await a.send("disconnect", {});
  assert.equal((await a.send("generate", { prompt: idea })).status, 200);
  const sent = calls.filter(c => c.pathname.endsWith("completions"));
  assert.equal(sent.length, 3);
  assert.ok(sent.slice(0,2).every(c => c.auth === "Bearer " + mockKey));
});

test("provider quota errors release the lock, no implicit retries or owner fallback", async t => {
  const { browser, calls } = fixture(t, { error: true, missingOwner: true });
  const a = browser();
  await a.link("one");
  assert.equal((await a.send("health")).data.limitScope, "browser");
  const body = { prompt: idea, mode: "personal" };
  const result = await a.send("generate", body);
  assert.equal(result.status, 429);
  assert.match(result.data.error, /اليومية/);
  assert.equal((await a.send("generate", body)).status, 429);
  assert.equal(calls.filter(c => c.pathname.endsWith("completions")).length, 2);
});

test("a missing or altered proof cannot use a personal key", async t => {
  const { browser, calls } = fixture(t);
  const a = browser();
  await a.link("one");
  a.cookies.delete("__Host-lab-proof");
  assert.equal((await a.send("generate", { prompt: idea, mode: "personal" })).status, 401);
  assert.equal(calls.length, 1);
});

test("manual HTML remains sandboxed on export, rejects remote or incomplete markup", () => {
  const doc = buildExperiment("<html><head><style>body{color:red}</style></head><body>" + sample + "</body></html>");
  assert.match(doc, /color:red/);
  assert.match(standalone(doc), /sandbox="allow-scripts"/);
  assert.doesNotMatch(standalone(doc), /<script/);
  for (const input of ["<button>Only</button>", sample + "<iframe>", sample + '<script src="/remote"></script>',
    sample + "<script>fetch('bad')</script>", sample + "<script>"]) assert.throws(() => buildExperiment(input));
  assert.match(buildExperiment("\x60\x60\x60html\n" + sample + "\n\x60\x60\x60"), /<button/);
});

test("paid variants and incomplete price records are excluded", () => {
  const id = "qwen/qwen-coder:free", pricing = { prompt: "0", completion: "0" };
  assert.deepEqual(freeCandidates([{ id }, { id: id.slice(0, -5), pricing }, { id, pricing: { ...pricing, prompt: "0.01" } }]), []);
  assert.deepEqual(freeCandidates([{ id, pricing }]), [id]);
});

test("Android Gemini uses only the explicitly configured Worker secret", async t => {
  for (const [mobile,error,status] of [[false,false,503],[true,true,502],[true,false,200]]) {
    const f=fixture(t,{mobile,error}), b=f.browser();
    assert.equal((await b.send("health")).data.mobileGemini,mobile);
    const payload={input: idea,instructions:"lesson"};
    const r=await b.send("mobile",payload);
    assert.equal(r.status,status);
    if(status===200)assert.equal(r.data.text,sample);
    if(mobile)assert.equal((await b.send("mobile",payload)).status,status);
    assert.equal(f.calls.length, mobile?2:0);
  }
});

test("streamed UTF8 and split OpenRouter chunks", async () => {
  const {collectStream}=await import("../src/providers.js");
  const wire=new TextEncoder().encode(': keepalive\r\ndata: {"choices":[{"delta":{"content":"اختبار"}}]}\r\ndata: {"choices":[{"finish_reason":"stop"}]}\n');
  const data=await collectStream(new Response(new ReadableStream({start(c){for(const v of wire)c.enqueue(Uint8Array.of(v));c.close();}})));
  assert.equal(data.choices[0].message.content,"اختبار");
  await assert.rejects(collectStream(new Response('data: {"choices":[]}\n')));
});
test("hybrid returns data only, HTML remains opt-in for the new UI",async t=>{
 const {browser,calls}=fixture(t),a=browser();
 await a.send("health");
 const r=await a.send("generate",{prompt:idea,format:"spec"});
 assert.equal(r.data.spec.scene,"ohm");assert.equal(r.data.html,undefined);
 const body=calls.find(x=>x.pathname.endsWith("completions")).body;
 assert.equal(body.stream,false);assert.equal(body.provider.max_price.completion,0);
 assert.equal(body.messages[1].content,idea);
});
