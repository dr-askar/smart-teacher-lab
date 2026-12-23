export const templates = {
  ohm: {
    title: "قانون أوم", prompt: "محاكاة قانون أوم مع التحكم بالجهد والمقاومة وحساب شدة التيار.",
    inner: `
      <style>
        body{padding:16px;background:#f7faff;font-size:15px;line-height:1.55}
        .row{display:flex;align-items:center;justify-content:space-between;gap:8px}
        h1{font-size:17px;margin:0}output{color:#1546b4;font-weight:700}
        small{font-size:12px;color:#425777}label{margin:8px 0}
        .formula{font-size:14px;color:#174cc7;direction:ltr}
        svg{display:block;width:100%;height:164px;margin:3px 0}
        input[type=range]{accent-color:#174cc7;direction:ltr;height:24px;margin:4px 0}
        .result{border:1px solid #cae0f8;background:#eaf3ff;padding:7px 12px;border-radius:10px;margin-top:10px}
        .result output{font-size:19px}
      </style>
      <div class="row"><h1>قانون أوم</h1><b class="formula">I = V / R</b></div>
      <small>حرّك المؤشرين وراقب شدة التيار في الدارة.</small>
      <svg viewBox="0 0 345 170" role="img" aria-label="دارة كهربائية فيها بطارية ومقاومة وأميتر">
        <defs>
          <pattern id="grid" width="14" height="14" patternUnits="userSpaceOnUse"><circle cx="7" cy="7" r="1" fill="#dbe6f5"/></pattern>
          <linearGradient id="cell"><stop stop-color="#1746ac"/><stop offset=".45" stop-color="#427aec"/><stop offset="1" stop-color="#1645b1"/></linearGradient>
        </defs>
        <rect width="345" height="170" fill="url(#grid)" rx="16"/>
        <g fill="none" stroke="#284672" stroke-width="4" stroke-linecap="round">
          <path d="M56 52V38Q56 25 69 25H277Q290 25 290 38V132Q290 145 277 145H69Q56 145 56 132V111"/>
          <path d="M56 52V38Q56 25 69 25H277Q290 25 290 38V132Q290 145 277 145H69Q56 145 56 132V111" id="flow" stroke="#76e6ea" stroke-dasharray="3 13" stroke-width="3"/>
        </g>
        <g transform="translate(39 44)">
          <rect x="10" width="14" height="10" rx="3" fill="#3c5071"/>
          <rect y="6" width="34" height="70" rx="6" fill="url(#cell)"/>
          <path d="M0 25V12Q0 6 6 6H28Q34 6 34 12V25Z" fill="#feb952"/>
          <path d="M12 16h10m-5-5v10" stroke="#593817" stroke-width="2"/><path d="M12 66h10" stroke="#fff" stroke-width="2"/>
        </g>
        <g transform="translate(132 11)">
          <rect width="82" height="28" fill="#ffdd9c" rx="9" stroke="#b37c3a" stroke-width="2"/>
          <path d="M16 1v26m31-26v26" stroke="#a34132" stroke-width="7"/><path d="M31 1v26" stroke="#333f57" stroke-width="7"/><path d="M67 1v26" stroke="#d7a11c" stroke-width="6"/>
        </g>
        <circle cx="290" cy="84" r="29" fill="#fff" stroke="#214880" stroke-width="4"/>
        <g text-anchor="middle" font-family="system-ui" font-weight="700" fill="#1e3968" direction="ltr">
          <text x="290" y="92" font-size="24">A</text>
          <text id="resistor" x="173" y="58" font-size="14">6 Ω</text>
          <text id="reading" x="173" y="99" font-size="30" fill="#174cc7">2.00 A</text>
          <text id="battery" x="56" y="137" font-size="13">12 V</text>
        </g>
      </svg>
      <label for="voltage"><span class="row">الجهد <output id="v"></output></span>
        <input type="range" id="voltage" min="0" max="24" value="12"></label>
      <label for="resistance"><span class="row">المقاومة <output id="r"></output></span>
        <input type="range" id="resistance" min="1" max="30" value="6"></label>
      <div class="row result">شدة التيار <output id="result"></output></div>
      <script>
        const el = id => document.getElementById(id);
        const flow = el("flow").animate?.([{strokeDashoffset:0},{strokeDashoffset:-16}],{duration:900,iterations:Infinity});
        function update() {
          const v = +el("voltage").value, r = +el("resistance").value, i = v/r;
          el("v").textContent = v+" فولت";
          el("r").textContent = r+" أوم";
          el("result").textContent = i.toFixed(2)+" أمبير";
          el("battery").textContent = v+" V";
          el("resistor").textContent = r+" Ω";
          el("reading").textContent = i.toFixed(2)+" A";
          if (flow) flow.playbackRate = matchMedia("(prefers-reduced-motion: reduce)").matches ? 0 : Math.min(i,8);
        }
        el("voltage").oninput = el("resistance").oninput = update;
        update();
      <\/script>`
  },
ph:{title:"مقياس pH",prompt:"تجربة تعليمية لقيمة pH وتغيّر لون الدليل العام",inner:`<h1>🧪 الرقم الهيدروجيني</h1><p>تمثيل تقريبي لألوان الدليل العام</p><div id="liquid" style="height:100px;border-radius:16px;background:#4b9;margin:20px 0"></div><input aria-label="pH" id="ph" type="range" min="0" max="14" value="7"><h2 id="result">7 — متعادل</h2><script>let x=document.getElementById('ph');function calc(){let n=+x.value;document.getElementById('liquid').style.background=n<7?'hsl('+(n*9)+',85%,55%)':n>7?'hsl('+(180+(n-7)*9)+',65%,55%)':'#4b9';document.getElementById('result').textContent=n+' — '+(n<7?'حمضي':n>7?'قاعدي':'متعادل')}x.oninput=calc;calc()<\/script>`},
logic:{title:"البوابات المنطقية",prompt:"لعبة تفاعلية للبوابات AND وOR وXOR مع نقاط",inner:`<h1>🎮 البوابات المنطقية</h1><label>A <select id="a"><option>0</option><option>1</option></select></label><label>B <select id="b"><option>0</option><option>1</option></select></label><label>البوابة <select id="gate"><option>AND</option><option>OR</option><option>XOR</option></select></label><p>اختر الناتج:</p><button onclick="answer(0)">0</button><button onclick="answer(1)">1</button><h2 id="result">النقاط: 0/0</h2><script>let score=0,total=0;function answer(n){let a=+document.getElementById('a').value,b=+document.getElementById('b').value,g=document.getElementById('gate').value,expected=g==='AND'?(a&b):g==='OR'?(a|b):(a^b);total++;if(n===expected)score++;document.getElementById('result').textContent=(n===expected?'صحيح! ':'الإجابة: '+expected+' — ')+'النقاط: '+score+'/'+total}<\/script>`}
};
export const wrap=inner=>`<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{font:17px system-ui,Tahoma;background:#eff6ff;color:#0f172a;padding:18px;line-height:1.8}h1{font-size:25px}label{display:block;margin:16px 0}input[type=range]{display:block;width:100%}select,button{font:inherit;padding:8px;margin:6px;border:1px solid #94a3b8;border-radius:8px}h2{color:#2563eb}</style>${inner}</html>`;
