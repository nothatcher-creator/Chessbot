// =====================================================================
// Guitar tabs: reading tab text
//   Two ways to write a tab:
//   1. Paste a normal text tab (e|---0---3---|, one line per string).
//   2. Short notation:  6:0 5:2 4:2h4 | x32010 Am [6:3 1:3] | 3:7b9 2:5~ 4:2/4
// =====================================================================
const STD_TUNINGS = {
  standard: ["E", "A", "D", "G", "B", "E"], dropd: ["D", "A", "D", "G", "B", "E"], halfdown: ["Eb", "Ab", "Db", "Gb", "Bb", "Eb"],
  dadgad: ["D", "A", "D", "G", "A", "D"], openg: ["D", "G", "D", "G", "B", "D"], opend: ["D", "A", "D", "F#", "A", "D"],
  dropc: ["C", "G", "C", "F", "A", "D"], bass: ["E", "A", "D", "G"], bass5: ["B", "E", "A", "D", "G"], seven: ["B", "E", "A", "D", "G", "B", "E"],
  ukulele: ["G", "C", "E", "A"],
};
const TUNING_LABELS = {
  standard: "Standard (E A D G B E)", dropd: "Drop D", halfdown: "Half step down", dadgad: "DADGAD", openg: "Open G", opend: "Open D",
  dropc: "Drop C", bass: "Bass (E A D G)", bass5: "5-string bass", seven: "7-string", ukulele: "Ukulele (G C E A)",
};

function parseTuning(text) {
  if (!text) return STD_TUNINGS.standard;
  const key = text.toLowerCase().replace(/[^a-z0-9#]/g, "");
  if (STD_TUNINGS[key]) return STD_TUNINGS[key];
  const alias = { halfstepdown: "halfdown", halfstep: "halfdown", standardhalfstepdown: "halfdown", "4string": "bass", "5string": "bass5", "7": "seven", e: "standard", eadgbe: "standard", std: "standard", dropd: "dropd", dadgbe: "dropd", ebstandard: "halfdown", eb: "halfdown", dgdgbd: "openg", dadfad: "opend", cgcfad: "dropc", eadg: "bass", gcea: "ukulele", uke: "ukulele", "7string": "seven", bead: "bass5" };
  if (alias[key]) return STD_TUNINGS[alias[key]];
  const notes = text.match(/[A-Ga-g][#b]?/g);
  if (notes && notes.length >= 4 && notes.length <= 8) return notes.map((n) => n[0].toUpperCase() + n.slice(1));
  return null;
}

// ---------- chord shapes (low string → high string, standard tuning) ----------
const OPEN_SHAPES = {
  C: "x32010", D: "xx0232", E: "022100", G: "320003", A: "x02220", F: "133211", B: "x24442",
  Am: "x02210", Dm: "xx0231", Em: "022000", Bm: "x24432", Fm: "133111", Cm: "x35543", Gm: "355333",
  C7: "x32310", D7: "xx0212", E7: "020100", G7: "320001", A7: "x02020", B7: "x21202", F7: "131211",
  Am7: "x02010", Dm7: "xx0211", Em7: "020000", Bm7: "x20202",
  Cmaj7: "x32000", Dmaj7: "xx0222", Fmaj7: "xx3210", Gmaj7: "320002", Amaj7: "x02120", Emaj7: "021100",
  Dsus4: "xx0233", Dsus2: "xx0230", Asus4: "x02230", Asus2: "x02200", Esus4: "022200", Cadd9: "x32030",
  E5: "022xxx", A5: "x022xx", D5: "xx023x", G6: "320000", C6: "x32210", Am6: "x02212", E9: "020102",
};
// Movable shapes: offsets from the root fret, per string (null = muted)
const E_SHAPES = { "": [0, 2, 2, 1, 0, 0], m: [0, 2, 2, 0, 0, 0], 7: [0, 2, 0, 1, 0, 0], m7: [0, 2, 0, 0, 0, 0], maj7: [0, null, 1, 1, 0, null], sus4: [0, 2, 2, 2, 0, 0], 5: [0, 2, 2, null, null, null], m7b5: [0, null, 0, 0, null, null], dim7: [0, null, -1, 0, -1, null] };
const A_SHAPES = { "": [null, 0, 2, 2, 2, 0], m: [null, 0, 2, 2, 1, 0], 7: [null, 0, 2, 0, 2, 0], m7: [null, 0, 2, 0, 1, 0], maj7: [null, 0, 2, 1, 2, 0], sus2: [null, 0, 2, 2, 0, 0], sus4: [null, 0, 2, 2, 3, 0], 5: [null, 0, 2, 2, null, null], dim: [null, 0, 1, 2, 1, null], m7b5: [null, 0, 1, 0, 1, null], dim7: [null, 0, 1, -1, 1, null], add9: [null, 0, 2, 4, 2, 0], 9: [null, 0, -1, 0, 0, null], 6: [null, 0, 2, 2, 2, 2], m6: [null, 0, 2, -1, 1, 0], aug: [null, 0, -1, -2, -2, null] };
const SUFFIX_ALIAS = { maj: "", M: "", min: "m", "-": "m", M7: "maj7", sus: "sus4", "°": "dim", "+": "aug", ø: "m7b5" };

const CHORD_RE = /^([A-G])([#b]?)(m|min|maj7|maj|M7|m7b5|m7|7sus4|7|sus2|sus4|sus|dim7|dim|aug|5|6|m6|9|add9|madd9|-|\+|°|ø)?(?:\/([A-G][#b]?))?$/;

function chordShape(name) {
  const m = CHORD_RE.exec(name);
  if (!m) return null;
  const root = m[1] + m[2];
  let suf = m[3] || "";
  suf = SUFFIX_ALIAS[suf] ?? suf;
  if (suf === "7sus4") suf = "sus4";
  if (suf === "madd9") suf = "m";
  const enh = { "C#": "Db", Db: "C#", "D#": "Eb", Eb: "D#", "F#": "Gb", Gb: "F#", "G#": "Ab", Ab: "G#", "A#": "Bb", Bb: "A#" };
  for (const r of [root, enh[root]].filter(Boolean)) {
    if (OPEN_SHAPES[r + suf]) return OPEN_SHAPES[r + suf].split("").map((c) => (c === "x" ? null : +c));
  }
  const ri = noteIndex(root.replace("#", "#"));
  if (ri < 0) return null;
  const fretE = (ri - 4 + 12) % 12 || 12; // root on low E
  const fretA = (ri - 9 + 12) % 12 || 12; // root on A
  const opts = [];
  if (E_SHAPES[suf]) opts.push(E_SHAPES[suf].map((o) => (o === null ? null : fretE + o)));
  if (A_SHAPES[suf]) opts.push(A_SHAPES[suf].map((o) => (o === null ? null : fretA + o)));
  if (!opts.length) return null; // no shape for this chord type
  opts.sort((a, b) => Math.max(...a.filter((x) => x !== null)) - Math.max(...b.filter((x) => x !== null)));
  return opts.find((s) => s.every((x) => x === null || x >= 0)) || opts[0];
}

// ---------- short notation ----------
const NOTE_TOKEN = /^(\d):(.+)$/;
// One string's run: "5h7p5", "7b9r7", "2/4", "x", "(5)", "<12>", "5~"
function parseRun(text) {
  const out = [];
  let p = 0;
  const num = () => { const m = /^\d{1,2}/.exec(text.slice(p)); if (!m) return null; p += m[0].length; return +m[0]; };
  const first = () => {
    if (text[p] === "x" || text[p] === "X") { p++; return { f: "x" }; }
    if (text[p] === "(") { p++; const f = num(); if (text[p] === ")") p++; return f === null ? null : { f, ghost: true }; }
    if (text[p] === "<") { p++; const f = num(); if (text[p] === ">") p++; return f === null ? null : { f, harm: true }; }
    const f = num();
    return f === null ? null : { f };
  };
  let cur = first();
  if (!cur) return null;
  out.push(cur);
  while (p < text.length) {
    const c = text[p++];
    if (c === "h" || c === "p" || c === "/" || c === "\\" || c === "s") {
      cur.tech = c === "s" ? "/" : c;
      const f = num();
      if (f === null) { cur.tech += "out"; continue; }
      if (c === "s") cur.tech = f >= cur.f ? "/" : "\\";
      cur = { f };
      out.push(cur);
    } else if (c === "b") {
      const f = num();
      cur.bend = f === null ? 2 : Math.max(1, f - cur.f);
    } else if (c === "r") {
      num();
      cur.release = true;
    } else if (c === "~" || c === "v") {
      cur.vib = true;
    } else if (c === "t" || c === "T") {
      cur.tap = true;
    } else if (c === "." ) {
      cur.stacc = true;
    } else {
      return null;
    }
  }
  return out;
}

function shapeToNotes(frets, strings) {
  // frets: low → high; returns notes keyed by top-down string index
  const notes = [];
  frets.forEach((f, k) => {
    if (f === null || f === undefined) return;
    const s = strings - 1 - k;
    if (s >= 0) notes.push({ s, f });
  });
  return notes;
}

function parseShort(src, strings) {
  const events = [];
  const errors = [];
  const lines = src.split("\n");
  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) { if (events.length && events[events.length - 1].t !== "break") events.push({ t: "break" }); continue; }
    // [ ... ] groups stay together
    const tokens = line.match(/\[[^\]]*\]|\S+/g) || [];
    for (const tok of tokens) {
      if (/^\|+$/.test(tok)) { events.push({ t: "bar", kind: tok.length > 1 ? "double" : "single" }); continue; }
      if (tok === "|:" || tok === "||:") { events.push({ t: "bar", kind: "repStart" }); continue; }
      if (tok === ":|" || tok === ":||") { events.push({ t: "bar", kind: "repEnd" }); continue; }
      if (tok === "|]" || tok === "||]") { events.push({ t: "bar", kind: "end" }); continue; }
      if (/^-+$/.test(tok)) { events.push({ t: "gap", n: tok.length }); continue; }
      if (/^x\d{1,2}$/i.test(tok)) { events.push({ t: "count", text: `×${tok.slice(1)}` }); continue; }
      if (/^(pm|p\.m\.)$/i.test(tok)) { events.push({ t: "pm", on: true }); continue; }
      if (/^\/(pm|p\.m\.)$/i.test(tok)) { events.push({ t: "pm", on: false }); continue; }
      if (tok.startsWith("[") && tok.endsWith("]")) {
        const inner = tok.slice(1, -1).trim();
        if (!inner.includes(":")) { events.push({ t: "label", text: clip(inner, 40) }); continue; }
        const runs = inner.split(/[\s+]+/).filter(Boolean);
        const col = stackRuns(runs, strings, errors, tok);
        if (col) events.push(...col);
        continue;
      }
      if (tok.includes("+") && tok.includes(":")) {
        const col = stackRuns(tok.split("+"), strings, errors, tok);
        if (col) events.push(...col);
        continue;
      }
      if (NOTE_TOKEN.test(tok)) {
        const col = stackRuns([tok], strings, errors, tok);
        if (col) events.push(...col);
        continue;
      }
      // Fret shapes: x32010 or 8.10.10.9.8.8
      const frets = /^[x\d]+$/i.test(tok) && tok.length === strings ? tok.split("").map((c) => (/x/i.test(c) ? null : +c))
        : /^([x\d]{1,2}[.,]){2,}[x\d]{1,2}$/i.test(tok) ? tok.split(/[.,]/).map((c) => (/x/i.test(c) ? null : +c)) : null;
      if (frets && frets.length === strings) {
        events.push({ t: "col", notes: shapeToNotes(frets, strings) });
        continue;
      }
      if (CHORD_RE.test(tok)) {
        const shape = strings === 6 ? chordShape(tok) : null;
        if (shape) { events.push({ t: "col", notes: shapeToNotes(shape, strings), chord: tok, strum: true }); continue; }
        events.push({ t: "col", notes: [], chord: tok });
        continue;
      }
      errors.push(tok);
    }
    if (events.length && events[events.length - 1].t !== "break") events.push({ t: "break", soft: true });
  }
  return { events, errors };
}

function stackRuns(runs, strings, errors, tok) {
  const cols = [];
  for (const r of runs) {
    const m = NOTE_TOKEN.exec(r);
    if (!m) { errors.push(tok); return null; }
    const n = +m[1];
    if (n < 1 || n > strings) { errors.push(r); return null; }
    const seq = parseRun(m[2]);
    if (!seq) { errors.push(r); return null; }
    seq.forEach((note, k) => {
      (cols[k] ||= { t: "col", notes: [] }).notes.push({ ...note, s: n - 1 });
    });
  }
  return cols;
}

// ---------- normal text tabs ----------
function looksLikeTabLine(l) {
  const m = /^\s*([A-Ga-g][#b]?)?\s*([|:])?(.*)$/.exec(l);
  if (!m) return false;
  const body = m[3];
  return (body.match(/-/g) || []).length >= 4 && /^[-–—0-9|hpbrsxX\/\\~()<>.*^=tTv\s:]*$/.test(body);
}

function parseAscii(src) {
  const lines = src.replace(/\t/g, "    ").split("\n");
  const events = [];
  const errors = [];
  let tuning = null;
  let k = 0;
  let pending = []; // non-tab lines above the next group
  while (k < lines.length) {
    if (!looksLikeTabLine(lines[k])) {
      if (lines[k].trim()) pending.push(lines[k]);
      k++;
      continue;
    }
    let j = k;
    while (j < lines.length && looksLikeTabLine(lines[j])) j++;
    const group = lines.slice(k, j);
    if (group.length >= 3) {
      const sys = parseAsciiGroup(group, pending);
      if (!tuning && sys.tuning) tuning = sys.tuning;
      if (events.length) events.push({ t: "break" });
      events.push(...sys.events);
    }
    pending = [];
    k = j;
  }
  return { events, errors, tuning, strings: null };
}

function parseAsciiGroup(group, above) {
  const names = [];
  const bodies = group.map((l) => {
    const m = /^\s*([A-Ga-g][#b]?)?\s*([|:]?)(.*)$/.exec(l);
    names.push(m[1] || "");
    return m[3].replace(/[–—]/g, "-");
  });
  const strings = bodies.length;
  const width = Math.max(...bodies.map((b) => b.length));
  const rows = bodies.map((b) => b.padEnd(width, "-"));
  const raw = []; // { c, s, note }
  const bars = new Set();
  for (let s = 0; s < strings; s++) {
    const r = rows[s];
    let last = null;
    for (let c = 0; c < width; c++) {
      const ch = r[c];
      if (/\d/.test(ch)) {
        let e = c;
        while (e + 1 < width && /\d/.test(r[e + 1]) && e - c < 1) e++;
        const note = { s, f: +r.slice(c, e + 1) };
        if (r[c - 1] === "(" ) note.ghost = true;
        if (r[c - 1] === "<") note.harm = true;
        if (last && last.pendingTech) { last.note.tech = last.pendingTech; }
        raw.push({ c, s, note });
        last = { note, c };
        c = e;
      } else if (ch === "x" || ch === "X") {
        const note = { s, f: "x" };
        raw.push({ c, s, note });
        last = { note, c };
      } else if ("hp/\\s".includes(ch) && last) {
        last.pendingTech = ch === "s" ? "/" : ch;
        last.note.tech = last.pendingTech + "out";
      } else if (ch === "b" && last) {
        const m = /^\d{1,2}/.exec(r.slice(c + 1));
        last.note.bend = m ? Math.max(1, +m[0] - last.note.f) : 2;
        if (m) c += m[0].length;
      } else if (ch === "r" && last) {
        last.note.release = true;
        const m = /^\d{1,2}/.exec(r.slice(c + 1));
        if (m) c += m[0].length;
      } else if (ch === "~" && last) {
        last.note.vib = true;
      } else if (ch === "t" || ch === "T") {
        if (last) last.note.tap = true;
      } else if (ch === "|") {
        bars.add(c);
      }
    }
  }
  // A slide/hammer that is followed by a note on the same string connects to it
  for (let s = 0; s < strings; s++) {
    const list = raw.filter((x) => x.s === s).sort((a, b) => a.c - b.c);
    list.forEach((x, n) => {
      const t = x.note.tech;
      if (t && t.endsWith("out") && list[n + 1]) {
        // only if just technique chars between them
        const between = rows[s].slice(x.c + String(x.note.f).length, list[n + 1].c);
        if (/^[hp\/\\s]+$/.test(between)) x.note.tech = t.replace("out", "");
      }
    });
  }
  // Group notes that start in the same column (or one column apart when right-aligned 2-digit numbers)
  const cols = [...new Set(raw.map((x) => x.c))].sort((a, b) => a - b);
  const merged = [];
  for (const c of cols) {
    const prev = merged[merged.length - 1];
    if (prev && c - prev.c === 1 && raw.some((x) => x.c === prev.c && String(x.note.f).length === 2) && !raw.some((x) => x.c === c && raw.some((y) => y.c === prev.c && y.s === x.s))) {
      prev.items.push(...raw.filter((x) => x.c === c));
    } else merged.push({ c, items: raw.filter((x) => x.c === c) });
  }
  // Bar lines count only where most strings have one
  const barCols = [...bars].filter((c) => rows.filter((r) => r[c] === "|").length >= Math.ceil(strings / 2)).sort((a, b) => a - b);
  // Chord names / labels from the lines above
  const chordAt = new Map();
  const events = [];
  for (const l of above) {
    const t = l.trim();
    const lab = /^\[([^\]]+)\]$/.exec(t) || /^([A-Za-z][A-Za-z0-9 '-]{1,30}):$/.exec(t);
    if (lab) { events.push({ t: "label", text: clip(lab[1], 40) }); continue; }
    const words = [...l.matchAll(/\S+/g)];
    if (words.length && words.every((w) => CHORD_RE.test(w[0]))) {
      const off = (l.length - l.trimStart().length) >= 0 ? (group[0].length - group[0].trimStart().length) : 0;
      const prefix = (/^\s*([A-Ga-g][#b]?)?\s*([|:]?)/.exec(group[0]) || [""])[0].length;
      for (const w of words) chordAt.set(w.index - prefix, w[0]);
      void off;
    }
  }
  const items = [];
  for (const m of merged) items.push({ c: m.c, ev: { t: "col", notes: m.items.map((x) => x.note) } });
  for (const c of barCols) items.push({ c, ev: { t: "bar", kind: rows.every((r) => r[c + 1] === "|") ? "double" : "single" } });
  items.sort((a, b) => a.c - b.c || (a.ev.t === "bar" ? -1 : 1));
  // chord names → nearest column at or after
  for (const [c, name] of chordAt) {
    const target = items.find((x) => x.ev.t === "col" && x.c >= c - 1);
    if (target) target.ev.chord = name;
  }
  let lastC = 0;
  for (const it of items) {
    if (it.ev.t === "col") it.ev.space = Math.max(1, it.c - lastC);
    lastC = it.c;
    if (it.ev.t === "bar" && (it.c === barCols[0] && it.c < 2)) continue; // leading bar
    events.push(it.ev);
  }
  // drop a trailing bar duplicate
  const tun = names.every((n) => n) ? names.slice().reverse().map((n) => n[0].toUpperCase() + n.slice(1)) : null;
  return { events, tuning: tun, strings };
}

// ---------- entry ----------
// Returns { strings, tuning, events, errors, meta }
function parseTab(src, opts = {}) {
  const meta = {};
  const body = [];
  for (const l of String(src || "").replace(/\r/g, "").split("\n")) {
    const m = /^\s*(title|artist|tuning|tempo|bpm|capo|by)\s*[:=]\s*(.+)$/i.exec(l);
    if (m) meta[m[1].toLowerCase() === "bpm" ? "tempo" : m[1].toLowerCase()] = m[2].trim();
    else body.push(l);
  }
  // a plain first line (like "Smoke on the Water - Deep Purple") becomes the title
  const first = body.findIndex((l) => l.trim());
  if (first >= 0 && !meta.title) {
    const l = body[first].trim();
    const toks = l.split(/\s+/);
    const musical = toks.every((t) => CHORD_RE.test(t) || /^[x\d.|:\-\[\]]+$/i.test(t) || /^(PM|\/PM|x\d+)$/i.test(t));
    if (!looksLikeTabLine(l) && !/^\[.*\]$/.test(l) && !/\d:\S/.test(l) && !musical && /[a-z]{3}/i.test(l)) {
      const m = /^(.+?)\s+[-–—]\s+(.+)$/.exec(l);
      if (m && !meta.artist) { meta.title = m[1]; meta.artist = m[2]; } else meta.title = l;
      body.splice(first, 1);
    }
  }
  const text = body.join("\n").replace(/^\n+|\n+$/g, "");
  const isAscii = text.split("\n").filter(looksLikeTabLine).length >= 3;
  let tuning = parseTuning(opts.tuning || meta.tuning);
  if (!tuning) tuning = STD_TUNINGS.standard;
  let res;
  if (isAscii) {
    res = parseAscii(text);
    const n = Math.max(0, ...res.events.filter((e) => e.t === "col").flatMap((e) => e.notes.map((x) => x.s + 1)));
    if (res.tuning && res.tuning.length >= n && !(opts.tuning || meta.tuning)) tuning = res.tuning;
    else if (n > tuning.length) tuning = n === 4 ? STD_TUNINGS.bass : n === 7 ? STD_TUNINGS.seven : STD_TUNINGS.standard;
  } else {
    res = parseShort(text, tuning.length);
  }
  // tidy breaks
  const events = [];
  for (const e of res.events) {
    const last = events[events.length - 1];
    if (e.t === "break" && (!last || last.t === "break")) continue;
    events.push(e);
  }
  while (events.length && events[events.length - 1].t === "break") events.pop();
  return { strings: tuning.length, tuning, events, errors: res.errors || [], meta, ascii: isAscii };
}

// ---------- tab → plain text (for copying) ----------
function tabToText(tab, parsed) {
  const n = parsed.strings;
  const names = parsed.tuning.slice().reverse().map((x) => x.padEnd(2));
  const out = [];
  let rows = names.map((x) => `${x}|`);
  let top = "   ";
  const flush = () => { if (rows[0].length > 3) { if (top.trim()) out.push(top.trimEnd()); out.push(...rows); out.push(""); } rows = names.map((x) => `${x}|`); top = "   "; };
  for (const e of parsed.events) {
    if (e.t === "break") { flush(); continue; }
    if (e.t === "label") { flush(); out.push(`[${e.text}]`); continue; }
    if (e.t === "bar") { rows = rows.map((r) => r + "-|"); top += "  "; continue; }
    if (e.t === "gap") { rows = rows.map((r) => r + "-".repeat(e.n)); top += " ".repeat(e.n); continue; }
    if (e.t !== "col") continue;
    const cells = Array.from({ length: n }, () => "");
    for (const note of e.notes) {
      let s = note.f === "x" ? "x" : note.ghost ? `(${note.f})` : note.harm ? `<${note.f}>` : String(note.f);
      if (note.bend) s += `b${note.f + note.bend}`;
      if (note.release) s += `r${note.f}`;
      if (note.vib) s += "~";
      if (note.tech && !note.tech.endsWith("out")) s += note.tech;
      else if (note.tech) s += note.tech.replace("out", "");
      cells[note.s] = s;
    }
    const w = Math.max(1, ...cells.map((c) => c.length), e.chord ? e.chord.length - 1 : 0);
    rows = rows.map((r, s) => r + "-" + cells[s].padEnd(w, "-"));
    top += " " + (e.chord || "").padEnd(w);
  }
  flush();
  return out.join("\n").trimEnd();
}
