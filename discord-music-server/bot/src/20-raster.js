// =====================================================================
// Picture drawing: a tiny painter that makes PNG images with no libraries.
// Pictures use a palette (one byte per pixel) so they stay small and fast,
// which matters on Cloudflare's free plan (10 ms of CPU per request).
// =====================================================================
const LEVELS = 15; // anti-aliasing steps per ink

// ---------- fonts (Inter, SIL Open Font License; baked by tools/bakefont.py) ----------
let FONTS = null;
async function loadFonts() {
  if (FONTS) return FONTS;
  const bin = Uint8Array.from(atob(FONT_DATA), (c) => c.charCodeAt(0));
  const raw = new Uint8Array(await new Response(new Blob([bin]).stream().pipeThrough(new DecompressionStream("deflate-raw"))).arrayBuffer());
  const fonts = {};
  let p = 0;
  const u8 = () => raw[p++];
  const i8 = () => { const v = raw[p++]; return v > 127 ? v - 256 : v; };
  const u16 = () => { const v = raw[p] | (raw[p + 1] << 8); p += 2; return v; };
  const count = u8();
  for (let f = 0; f < count; f++) {
    const nl = u8();
    const name = new TextDecoder().decode(raw.subarray(p, p + nl)); p += nl;
    const size = u8(), asc = u8(), desc = u8(), n = u16();
    const glyphs = new Map();
    for (let g = 0; g < n; g++) {
      const code = u16(), w = u8(), h = u8(), x = i8(), y = i8(), adv = u8();
      const len = (w * h + 1) >> 1;
      glyphs.set(code, { w, h, x, y, adv, data: raw.subarray(p, p + len) });
      p += len;
    }
    fonts[name] = { size, asc, desc, glyphs };
  }
  FONTS = fonts;
  return fonts;
}

function glyphOf(font, ch) {
  return font.glyphs.get(ch.codePointAt(0)) || font.glyphs.get(63); // "?"
}
function textWidth(font, text) {
  let w = 0;
  for (const ch of text) w += glyphOf(font, ch).adv;
  return w;
}
function fitText(font, text, maxW) {
  if (textWidth(font, text) <= maxW) return text;
  let s = text;
  while (s.length > 1 && textWidth(font, s + "…") > maxW) s = s.slice(0, -1);
  return s.trimEnd() + "…";
}

// ---------- colours ----------
const hexRGB = (h) => [(h >> 16) & 255, (h >> 8) & 255, h & 255];

class Picture {
  // bg: background colour, inks: { name: 0xRRGGBB } (at most 16)
  constructor(w, h, bg, inks) {
    this.w = w; this.h = h;
    this.px = new Uint8Array(w * h); // 0 = background
    this.bg = hexRGB(bg);
    this.inkNames = Object.keys(inks);
    if (this.inkNames.length > 16) throw new Error("too many inks");
    this.inks = this.inkNames.map((k) => hexRGB(inks[k]));
    this.ink = Object.fromEntries(this.inkNames.map((k, i) => [k, i]));
  }
  // Put ink k with coverage c (0..15) at x,y; keeps whichever is stronger
  plot(x, y, k, c) {
    if (c <= 0 || x < 0 || y < 0 || x >= this.w || y >= this.h) return;
    if (c > LEVELS) c = LEVELS;
    const i = y * this.w + x;
    const cur = this.px[i];
    const curLevel = cur === 0 ? 0 : ((cur - 1) % LEVELS) + 1;
    if (c >= curLevel) this.px[i] = 1 + this.ink[k] * LEVELS + (c - 1);
  }
  // Knock out (paint background) – used behind fret numbers on the string lines
  clear(x, y, w, h) {
    const x0 = Math.max(0, Math.round(x)), y0 = Math.max(0, Math.round(y));
    const x1 = Math.min(this.w, Math.round(x + w)), y1 = Math.min(this.h, Math.round(y + h));
    for (let yy = y0; yy < y1; yy++) this.px.fill(0, yy * this.w + x0, yy * this.w + x1);
  }
  rect(x, y, w, h, k) {
    const x0 = Math.max(0, Math.round(x)), y0 = Math.max(0, Math.round(y));
    const x1 = Math.min(this.w, Math.round(x + w)), y1 = Math.min(this.h, Math.round(y + h));
    const v = 1 + this.ink[k] * LEVELS + (LEVELS - 1);
    for (let yy = y0; yy < y1; yy++) this.px.fill(v, yy * this.w + x0, yy * this.w + x1);
  }
  hline(x0, x1, y, k, t = 1) { this.rect(x0, y, x1 - x0, t, k); }
  vline(x, y0, y1, k, t = 1) { this.rect(x, y0, t, y1 - y0, k); }
  // Anti-aliased thick line
  line(ax, ay, bx, by, k, width = 1.6) {
    const r = width / 2;
    const x0 = Math.floor(Math.min(ax, bx) - r - 1), x1 = Math.ceil(Math.max(ax, bx) + r + 1);
    const y0 = Math.floor(Math.min(ay, by) - r - 1), y1 = Math.ceil(Math.max(ay, by) + r + 1);
    const dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy || 1e-9;
    for (let y = y0; y <= y1; y++) {
      for (let x = x0; x <= x1; x++) {
        const px = x + 0.5, py = y + 0.5;
        let t = ((px - ax) * dx + (py - ay) * dy) / len2;
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        const ex = ax + t * dx - px, ey = ay + t * dy - py;
        const d = Math.sqrt(ex * ex + ey * ey);
        const cov = r + 0.5 - d;
        if (cov > 0) this.plot(x, y, k, Math.round(Math.min(1, cov) * LEVELS));
      }
    }
  }
  poly(points, k, width = 1.6) {
    for (let n = 1; n < points.length; n++) this.line(points[n - 1][0], points[n - 1][1], points[n][0], points[n][1], k, width);
  }
  // Quadratic curve from a to b bending through control c
  curve(a, c, b, k, width = 1.6, steps = 18) {
    const pts = [];
    for (let s = 0; s <= steps; s++) {
      const t = s / steps, u = 1 - t;
      pts.push([u * u * a[0] + 2 * u * t * c[0] + t * t * b[0], u * u * a[1] + 2 * u * t * c[1] + t * t * b[1]]);
    }
    this.poly(pts, k, width);
  }
  dot(cx, cy, r, k) {
    for (let y = Math.floor(cy - r - 1); y <= Math.ceil(cy + r + 1); y++) {
      for (let x = Math.floor(cx - r - 1); x <= Math.ceil(cx + r + 1); x++) {
        const d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
        const cov = r + 0.5 - d;
        if (cov > 0) this.plot(x, y, k, Math.round(Math.min(1, cov) * LEVELS));
      }
    }
  }
  ring(cx, cy, r, k, width = 1.6) {
    const steps = Math.max(16, Math.round(r * 3));
    const pts = [];
    for (let s = 0; s <= steps; s++) { const a = (s / steps) * Math.PI * 2; pts.push([cx + Math.cos(a) * r, cy + Math.sin(a) * r]); }
    this.poly(pts, k, width);
  }
  roundRect(x, y, w, h, r, k) {
    this.rect(x + r, y, w - 2 * r, h, k);
    this.rect(x, y + r, r, h - 2 * r, k);
    this.rect(x + w - r, y + r, r, h - 2 * r, k);
    for (const [cx, cy] of [[x + r, y + r], [x + w - r, y + r], [x + r, y + h - r], [x + w - r, y + h - r]]) {
      for (let yy = Math.floor(cy - r); yy < Math.ceil(cy + r); yy++) {
        for (let xx = Math.floor(cx - r); xx < Math.ceil(cx + r); xx++) {
          const inX = (xx < x + r && cx < x + w / 2) || (xx >= x + w - r && cx > x + w / 2);
          const inY = (yy < y + r && cy < y + h / 2) || (yy >= y + h - r && cy > y + h / 2);
          if (!inX || !inY) continue;
          const cov = r + 0.5 - Math.hypot(xx + 0.5 - cx, yy + 0.5 - cy);
          if (cov > 0) this.plot(xx, yy, k, Math.round(Math.min(1, cov) * LEVELS));
        }
      }
    }
  }
  // Draw text with its left end at x and baseline at y. Returns the width.
  text(font, str, x, y, k) {
    let pen = Math.round(x);
    const by = Math.round(y);
    for (const ch of str) {
      const g = glyphOf(font, ch);
      for (let gy = 0; gy < g.h; gy++) {
        for (let gx = 0; gx < g.w; gx++) {
          const n = gy * g.w + gx;
          const v = (g.data[n >> 1] >> ((n & 1) * 4)) & 15;
          if (v) this.plot(pen + g.x + gx, by + g.y + gy, k, v);
        }
      }
      pen += g.adv;
    }
    return pen - Math.round(x);
  }
  textCenter(font, str, cx, y, k) { return this.text(font, str, cx - textWidth(font, str) / 2, y, k); }
  textRight(font, str, rx, y, k) { return this.text(font, str, rx - textWidth(font, str), y, k); }

  // ---------- PNG ----------
  async png() {
    const { w, h } = this;
    const pal = [this.bg];
    for (const ink of this.inks) {
      for (let l = 1; l <= LEVELS; l++) {
        const a = l / LEVELS;
        pal.push([0, 1, 2].map((c) => Math.round(this.bg[c] * (1 - a) + ink[c] * a)));
      }
    }
    const raw = new Uint8Array((w + 1) * h);
    for (let y = 0; y < h; y++) raw.set(this.px.subarray(y * w, y * w + w), y * (w + 1) + 1); // filter 0
    const idat = new Uint8Array(await new Response(new Blob([raw]).stream().pipeThrough(new CompressionStream("deflate"))).arrayBuffer());
    const ihdr = new Uint8Array(13);
    const dv = new DataView(ihdr.buffer);
    dv.setUint32(0, w); dv.setUint32(4, h);
    ihdr.set([8, 3, 0, 0, 0], 8); // 8-bit, palette
    const plte = new Uint8Array(pal.length * 3);
    pal.forEach((c, i) => plte.set(c, i * 3));
    const parts = [new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10]), pngChunk("IHDR", ihdr), pngChunk("PLTE", plte), pngChunk("IDAT", idat), pngChunk("IEND", new Uint8Array(0))];
    const out = new Uint8Array(parts.reduce((s, p) => s + p.length, 0));
    let o = 0;
    for (const p of parts) { out.set(p, o); o += p.length; }
    return out;
  }
}

const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; }
  return t;
})();
function crc32(bytes) {
  let c = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 255] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}
function pngChunk(type, data) {
  const out = new Uint8Array(12 + data.length);
  const dv = new DataView(out.buffer);
  dv.setUint32(0, data.length);
  for (let i = 0; i < 4; i++) out[4 + i] = type.charCodeAt(i);
  out.set(data, 8);
  dv.setUint32(8 + data.length, crc32(out.subarray(4, 8 + data.length)));
  return out;
}
