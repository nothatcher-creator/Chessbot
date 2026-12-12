// =====================================================================
// Other pictures: command banners and chord diagrams
// =====================================================================
const mix = (a, b, t) => {
  const A = [(a >> 16) & 255, (a >> 8) & 255, a & 255], B = [(b >> 16) & 255, (b >> 8) & 255, b & 255];
  return A.map((v, k) => Math.round(v * t + B[k] * (1 - t))).reduce((s, v) => (s << 8) | v, 0);
};
const BANNER_BG = 0x16131d;

// A dark banner with the command's name, a music staff and the category colour
async function renderBanner(key) {
  const F = await loadFonts();
  const [title, kicker] = BANNERS[key] || ["NWNB MUSIC", ""];
  const color = BANNER_COLOR[key] ?? COLOR.server;
  const W = 800, H = 150;
  const P = new Picture(W, H, BANNER_BG, {
    a1: mix(color, BANNER_BG, 0.1), a2: mix(color, BANNER_BG, 0.22), a3: mix(color, BANNER_BG, 0.45),
    accent: color, white: 0xffffff, grey: 0x9d97a8,
  });
  // faint stripes on the right
  for (let x = 380; x < W + H; x += 22) P.line(x, 0, x - H, H, "a1", 7);
  // staff lines with a few notes
  const sx0 = 430, sy0 = 46, gapY = 13;
  for (let s = 0; s < 5; s++) P.hline(sx0, W, sy0 + s * gapY, "a2", 2);
  const notes = [[480, 3], [530, 2], [580, 4], [630, 1.5], [680, 2.5], [730, 0.5]];
  for (const [x, pos] of notes) {
    const y = sy0 + pos * gapY;
    P.dot(x, y, 7, "a3");
    P.vline(x + 5, y - 34, y, "a3", 2);
  }
  P.rect(0, H - 6, W, 6, "accent");
  P.rect(36, 34, 6, 22, "accent");
  const kw = P.text(F.bold, kicker, 52, 51, "accent");
  P.text(F.bold, "·  NWNB MUSIC", 52 + kw + 10, 51, "grey");
  P.text(F.huge, fitText(F.huge, title, W - 110), 34, 118, "white");
  return P.png();
}
const BANNER_COLOR = {
  help: COLOR.server, chords: COLOR.theory, progression: COLOR.theory, chord: COLOR.theory, scale: COLOR.theory, transpose: COLOR.theory,
  capo: COLOR.produce, bpm: COLOR.produce, prompt: COLOR.write, rhyme: COLOR.write, songtitle: COLOR.write, challenge: COLOR.write,
  roulette: COLOR.produce, gig: COLOR.produce, queue: COLOR.server, tab: 0xd2602e,
};

// A chord box: strings up and down, frets across, dots where the fingers go
async function renderChordDiagram(name, shape) {
  const F = await loadFonts();
  const W = 240, H = 290;
  const P = new Picture(W, H, TAB_THEME.bg, { line: 0x3d3833, dot: 0x1d1a16, muted: 0x8a847a, accent: 0xd2602e, title: 0x15120f, white: 0xffffff });
  const n = shape.length;
  const played = shape.filter((f) => f !== null && f > 0);
  const lo = played.length ? Math.min(...played) : 1, hi = played.length ? Math.max(...played) : 1;
  const base = hi <= 5 ? 1 : lo;
  const frets = 5;
  const x0 = 48, x1 = W - 34, y0 = 96, y1 = H - 30;
  const sx = (s) => x0 + ((x1 - x0) * s) / (n - 1);
  const fy = (f) => y0 + ((y1 - y0) * f) / frets;
  P.textCenter(F.title, fitText(F.title, name, W - 20), W / 2, 44, "title");
  for (let s = 0; s < n; s++) P.vline(Math.round(sx(s)), y0, y1, "line", 2);
  for (let f = 0; f <= frets; f++) P.hline(x0, x1 + 2, Math.round(fy(f)), "line", f === 0 && base === 1 ? 6 : 2);
  if (base > 1) P.textRight(F.bold, `${base}fr`, x0 - 10, fy(0.5) + 6, "muted");
  // barre: one finger across from the bass string to the high string
  const first = shape.findIndex((g) => g !== null);
  if (played.length >= 4 && shape[first] === lo && shape[n - 1] === lo) {
    const y = fy(lo - base + 0.5);
    P.roundRect(sx(first) - 9, y - 9, sx(n - 1) - sx(first) + 18, 18, 9, "dot");
  }
  shape.forEach((f, s) => {
    const x = sx(s);
    if (f === null) { P.line(x - 6, y0 - 22, x + 6, y0 - 10, "muted", 2); P.line(x + 6, y0 - 22, x - 6, y0 - 10, "muted", 2); return; }
    if (f === 0) { P.ring(x, y0 - 16, 6, "line", 2); return; }
    P.dot(x, fy(f - base + 0.5), 9, s === first ? "accent" : "dot"); // the bass note in orange
  });
  return P.png();
}
