import { createRequire } from "module"; const { chromium } = createRequire(import.meta.url)("playwright");
import fs from "fs";
const W = (inner) => `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 128 128">${inner}</svg>`;
const E = {
  nwnb: `<defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2a1d63"/><stop offset="1" stop-color="#e0607e"/></linearGradient></defs>
    <circle cx="64" cy="64" r="62" fill="url(#g)"/>
    <g fill="#ffd27a"><rect x="30" y="58" width="10" height="26" rx="5"/><rect x="44" y="44" width="10" height="40" rx="5"/><rect x="58" y="30" width="10" height="54" rx="5"/><rect x="72" y="40" width="10" height="44" rx="5"/><rect x="86" y="52" width="10" height="32" rx="5"/></g>
    <path d="M6 84 H122 A62 62 0 0 1 6 84Z" fill="#2f8fc4"/>
    <path d="M24 100 q10 -7 20 0 t20 0 t20 0 t20 0" stroke="#bfefff" stroke-width="5" fill="none" stroke-linecap="round"/>`,
  pine: `<rect x="56" y="100" width="16" height="24" rx="3" fill="#7a4a2a"/>
    <path d="M64 4 L94 46 H80 L106 78 H88 L116 108 H12 L40 78 H22 L48 46 H34 Z" fill="#2e8b57"/>
    <path d="M64 4 L94 46 H80 L106 78 H88 L116 108 H64 Z" fill="#23704a"/>`,
  river: `<circle cx="64" cy="64" r="60" fill="#2f8fc4"/>
    <g stroke="#e6f9ff" stroke-width="9" fill="none" stroke-linecap="round">
    <path d="M14 46 q12.5 -12 25 0 t25 0 t25 0 t25 0"/><path d="M8 72 q12.5 -12 25 0 t25 0 t25 0 t25 0 t25 0"/><path d="M14 98 q12.5 -12 25 0 t25 0 t25 0 t25 0"/></g>`,
  moose: `<g fill="#6b4226">
    <path d="M38 22 q-8 -14 -22 -10 q8 6 8 14 q-10 -4 -18 2 q10 4 14 12 q-8 2 -10 10 q14 -2 24 4 q10 4 20 4Z"/>
    <path d="M90 22 q8 -14 22 -10 q-8 6 -8 14 q10 -4 18 2 q-10 4 -14 12 q8 2 10 10 q-14 -2 -24 4 q-10 4 -20 4Z"/>
    <path d="M44 50 q20 -12 40 0 q6 20 2 34 q-2 18 -6 26 q-4 10 -16 10 q-12 0 -16 -10 q-4 -8 -6 -26 q-4 -14 2 -34Z"/></g>
    <path d="M52 112 q12 8 24 0 q-2 6 -12 7 q-10 -1 -12 -7Z" fill="#4a2c18"/>
    <g fill="#4a2c18"><circle cx="58" cy="110" r="3"/><circle cx="70" cy="110" r="3"/></g>
    <g fill="#fff"><circle cx="54" cy="66" r="6"/><circle cx="74" cy="66" r="6"/></g>
    <g fill="#222"><circle cx="55" cy="67" r="3"/><circle cx="75" cy="67" r="3"/></g>
    <path d="M44 52 q-12 -2 -18 6 q8 6 18 2Z M84 52 q12 -2 18 6 q-8 6 -18 2Z" fill="#8a5a36"/>`,
  mic: `<rect x="40" y="8" width="48" height="64" rx="24" fill="#c9ced6"/>
    <g stroke="#8a919c" stroke-width="4"><line x1="42" y1="28" x2="86" y2="28"/><line x1="40" y1="42" x2="88" y2="42"/><line x1="42" y1="56" x2="86" y2="56"/></g>
    <path d="M28 56 q0 36 36 36 q36 0 36 -36" stroke="#9aa1ad" stroke-width="8" fill="none" stroke-linecap="round"/>
    <rect x="59" y="90" width="10" height="22" fill="#9aa1ad"/><rect x="40" y="110" width="48" height="10" rx="5" fill="#9aa1ad"/>`,
  guitar: `<g transform="rotate(40 64 64)">
    <rect x="58" y="-6" width="12" height="62" fill="#5a3a22"/><rect x="54" y="-14" width="20" height="16" rx="4" fill="#3a2414"/>
    <path d="M64 46 c-24 0 -30 14 -22 26 c-14 8 -14 34 22 40 c36 -6 36 -32 22 -40 c8 -12 2 -26 -22 -26Z" fill="#e8873a"/>
    <circle cx="64" cy="80" r="9" fill="#3a2414"/><rect x="52" y="100" width="24" height="6" rx="2" fill="#3a2414"/>
    <g stroke="#f2e6c9" stroke-width="1.5"><line x1="61" y1="-8" x2="61" y2="103"/><line x1="64" y1="-8" x2="64" y2="103"/><line x1="67" y1="-8" x2="67" y2="103"/></g></g>`,
  headphones: `<path d="M18 76 V64 a46 46 0 0 1 92 0 V76" stroke="#b8bec9" stroke-width="10" fill="none" stroke-linecap="round"/>
    <rect x="10" y="66" width="30" height="48" rx="12" fill="#e0607e"/><rect x="88" y="66" width="30" height="48" rx="12" fill="#e0607e"/>
    <rect x="30" y="72" width="12" height="36" rx="6" fill="#3a3f4a"/><rect x="86" y="72" width="12" height="36" rx="6" fill="#3a3f4a"/>`,
  vinyl: `<circle cx="64" cy="64" r="60" fill="#1d1d24"/>
    <g stroke="#3a3a46" stroke-width="2" fill="none"><circle cx="64" cy="64" r="50"/><circle cx="64" cy="64" r="42"/><circle cx="64" cy="64" r="34"/></g>
    <path d="M30 30 A48 48 0 0 1 64 16" stroke="#6d6d80" stroke-width="4" fill="none" stroke-linecap="round"/>
    <circle cx="64" cy="64" r="22" fill="#ff9e5e"/><circle cx="64" cy="64" r="4" fill="#1d1d24"/>`,
  piano: `<rect x="6" y="22" width="116" height="84" rx="8" fill="#2b2b33"/>
    <g fill="#fafafa"><rect x="12" y="28" width="16" height="72" rx="2"/><rect x="30" y="28" width="16" height="72" rx="2"/><rect x="48" y="28" width="16" height="72" rx="2"/><rect x="66" y="28" width="16" height="72" rx="2"/><rect x="84" y="28" width="16" height="72" rx="2"/><rect x="102" y="28" width="14" height="72" rx="2"/></g>
    <g fill="#111"><rect x="23" y="28" width="11" height="44" rx="2"/><rect x="41" y="28" width="11" height="44" rx="2"/><rect x="77" y="28" width="11" height="44" rx="2"/><rect x="95" y="28" width="11" height="44" rx="2"/></g>`,
  banger: `<path d="M64 4 c10 22 40 34 40 70 a40 40 0 0 1 -80 0 c0 -18 10 -28 18 -34 c0 12 6 20 12 22 c-4 -24 4 -44 10 -58Z" fill="#ff6a2b"/>
    <path d="M64 50 c8 14 26 22 26 42 a26 26 0 0 1 -52 0 c0 -10 6 -16 10 -20 c2 8 6 12 10 12 c-2 -14 2 -26 6 -34Z" fill="#ffc53d"/>
    <path d="M62 78 v28" stroke="#3a1c0c" stroke-width="6" stroke-linecap="round"/><circle cx="56" cy="106" r="8" fill="#3a1c0c"/><path d="M62 78 q12 2 14 12" stroke="#3a1c0c" stroke-width="6" fill="none" stroke-linecap="round"/>`,
  soundwave: `<g fill="#7c5cff"><rect x="8" y="52" width="12" height="24" rx="6"/><rect x="26" y="36" width="12" height="56" rx="6"/><rect x="44" y="16" width="12" height="96" rx="6"/><rect x="62" y="30" width="12" height="68" rx="6"/><rect x="80" y="10" width="12" height="108" rx="6"/><rect x="98" y="40" width="12" height="48" rx="6"/></g>`,
  metronome: `<path d="M44 8 H84 L110 118 H18 Z" fill="#b5652f"/><path d="M50 18 H78 L96 104 H32 Z" fill="#f3d9a4"/>
    <rect x="14" y="108" width="100" height="14" rx="4" fill="#7a3f18"/>
    <line x1="64" y1="98" x2="88" y2="22" stroke="#3a2414" stroke-width="5" stroke-linecap="round"/><rect x="74" y="50" width="14" height="10" rx="2" fill="#3a2414" transform="rotate(18 81 55)"/>`,
  drums: `<ellipse cx="64" cy="54" rx="52" ry="16" fill="#e8e8ef"/><path d="M12 54 V96 a52 16 0 0 0 104 0 V54 a52 16 0 0 1 -104 0Z" fill="#d9363e"/>
    <g stroke="#f5c542" stroke-width="5"><line x1="22" y1="66" x2="40" y2="106"/><line x1="58" y1="70" x2="70" y2="112"/><line x1="106" y1="66" x2="88" y2="106"/></g>
    <g stroke="#a0623a" stroke-width="7" stroke-linecap="round"><line x1="30" y1="6" x2="56" y2="48"/><line x1="98" y1="6" x2="72" y2="48"/></g>`,
};
fs.mkdirSync("png", { recursive: true });
const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 128, height: 128 } });
for (const [n, s] of Object.entries(E)) { fs.writeFileSync(`${n}.svg`, W(s)); await p.setContent(`<style>body{margin:0}</style>${W(s)}`); await p.screenshot({ path: `png/${n}.png`, omitBackground: true }); }
// preview sheet at large and small size on Discord-like dark background
const imgs = Object.keys(E).map(n => `<div><img src="data:image/png;base64,${fs.readFileSync(`png/${n}.png`).toString("base64")}" width=64><img src="data:image/png;base64,${fs.readFileSync(`png/${n}.png`).toString("base64")}" width=22><br>:${n}:</div>`).join("");
const pp = await b.newPage({ viewport: { width: 720, height: 300 } });
await pp.setContent(`<body style="background:#313338;color:#ddd;font:12px sans-serif;display:flex;flex-wrap:wrap;gap:14px;padding:10px">${imgs}</body>`);
await pp.screenshot({ path: "/tmp/claude-0/s/004047826421/scratchpad/emoji-preview.png", fullPage: true });
await b.close();
