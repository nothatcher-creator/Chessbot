const { chromium } = require("playwright");
const fs = require("fs");
const banners = {
  welcome: ["WELCOME", "Northwest New Brunswick Music", "Make music · Share songs · Find your people"],
  rules: ["RULES", "Règlements", "Keep it kind, keep it musical"],
  roles: ["PICK YOUR ROLES", "Tap the buttons below", "Producer · Songwriter · Vocalist · Instrumentalist · Beatmaker · DJ · Listener"],
  guide: ["START HERE", "Northwest New Brunswick Music", "Everything you need to know"],
};
const html = ([big, sub, small]) => `<!DOCTYPE html><html><head><style>
  body{margin:0} .b{width:1200px;height:400px;position:relative;overflow:hidden;font-family:"Inter Display","Inter",sans-serif;
  background:linear-gradient(115deg,#1b1446 0%,#3b2178 45%,#7a2f86 75%,#e0607e 100%);}
  .sun{position:absolute;right:150px;top:70px;width:300px;height:300px;border-radius:50%;background:radial-gradient(circle,#ffb86b66 0%,#ffb86b00 70%)}
  .t{position:absolute;left:70px;top:88px;color:#fff}
  .big{font-weight:900;font-size:${big.length > 10 ? 78 : 104}px;letter-spacing:4px;line-height:1;text-shadow:0 6px 24px #0006}
  .sub{font-weight:700;font-size:34px;margin-top:16px;color:#ffd27a}
  .small{font-weight:500;font-size:22px;margin-top:12px;color:#ffffffcc;max-width:760px}
  .line{width:90px;height:6px;border-radius:3px;background:#ffd27a;margin-top:22px}
</style></head><body><div class="b"><div class="sun"></div>
<svg width="1200" height="400" style="position:absolute;left:0;top:0">
  <defs><linearGradient id="bar" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffe08a"/><stop offset="1" stop-color="#ff9e5e"/></linearGradient>
  <linearGradient id="river" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3fb6d9"/><stop offset="1" stop-color="#1d4e89"/></linearGradient></defs>
  <g fill="url(#bar)">${[60,110,170,230,190,140,95,60].map((h,i)=>`<rect x="${880+i*34}" y="${318-h}" width="22" height="${h}" rx="11"/>`).join("")}</g>
  <path d="M0 330 L0 305 L20 270 L40 305 L60 255 L80 305 L100 285 L120 318 L640 318 L660 286 L680 312 L700 262 L720 308 L740 280 L760 318 L1180 318 L1200 280 L1200 330 Z" fill="#0f0b2a" opacity="0.9"/>
  <rect x="0" y="316" width="1200" height="16" fill="#0f0b2a" opacity="0.9"/>
  <rect x="0" y="330" width="1200" height="70" fill="url(#river)"/>
  <g fill="none" stroke="#bfefff" stroke-width="5" stroke-linecap="round" opacity="0.8">
    <path d="M0 362 ${Array.from({length:30},(_,i)=>`q20 -10 40 0`).join(" ")}" transform="translate(${-10},0)"/>
    <path d="M0 388 ${Array.from({length:30},(_,i)=>`q20 -10 40 0`).join(" ")}" opacity="0.5" transform="translate(10,0)"/>
  </g>
</svg>
<div class="t"><div class="big">${big}</div><div class="sub">${sub}</div><div class="small">${small}</div><div class="line"></div></div>
</div></body></html>`;
(async () => {
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1200, height: 400 } });
  for (const [name, t] of Object.entries(banners)) { await p.setContent(html(t)); await p.waitForTimeout(150); await p.screenshot({ path: `${name}.png` }); }
  await b.close();
})();
