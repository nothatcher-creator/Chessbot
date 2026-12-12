// =====================================================================
// Guitar tabs: drawing a tab as a picture
// =====================================================================
const TAB_W = 820;
const TAB_THEME = {
  bg: 0xfbf8f2,
  inks: {
    staff: 0xa8a297, note: 0x1d1a16, bar: 0x45403a, accent: 0xd2602e, tech: 0x2f6db5, label: 0x7c5cff,
    muted: 0x8a847a, title: 0x15120f, sub: 0x6b655c, band: 0xd2602e, soft: 0xece6da,
  },
};
const LINE_GAP = 24;
const STAFF_X = 64; // where the strings start
const NOTE_X0 = STAFF_X + 46; // first note, after the TAB clef

function noteLabel(n) {
  if (n.f === "x") return "x";
  if (n.ghost) return `(${n.f})`;
  if (n.harm) return `<${n.f}>`;
  return String(n.f);
}

// Split events into rows that fit the width
function layoutTab(parsed, F) {
  const maxX = TAB_W - 30;
  const rows = [];
  let row = { items: [], label: null };
  let x = NOTE_X0;
  const newRow = () => {
    if (!row.items.length) { x = NOTE_X0; return; } // a label waits for its notes
    rows.push(row); row = { items: [], label: null }; x = NOTE_X0;
  };
  let measureStart = 0; // index in row.items where the current bar started
  let pending = null; // count text for the next bar
  for (const e of parsed.events) {
    if (e.t === "break") { newRow(); continue; }
    if (e.t === "label") { newRow(); row.label = e.text; continue; }
    if (e.t === "gap") { x += 14 * e.n; continue; }
    if (e.t === "count") { const last = row.items[row.items.length - 1]; if (last) last.count = e.text; else pending = e.text; continue; }
    if (e.t === "pm") { row.items.push({ t: "pm", on: e.on, x }); continue; }
    if (e.t === "bar") {
      const w = e.kind === "single" ? 18 : 24;
      if (!row.items.some((it) => it.t === "col") && e.kind !== "repStart" && rows.length && !row.label) {
        // a closing bar that spilled onto a new row belongs at the end of the last row
        const last = rows[rows.length - 1];
        if (last.items[last.items.length - 1].t === "bar") continue; // the row already starts with its own line
        last.items.push({ ...e, x: Math.min(TAB_W - 30, last.items[last.items.length - 1].x + 14) });
        continue;
      }
      row.items.push({ ...e, x: Math.min(x + 4, TAB_W - 30) });
      x += w;
      measureStart = row.items.length;
      continue;
    }
    if (e.t !== "col") continue;
    const widest = Math.max(10, ...e.notes.map((n) => textWidth(F.fret, noteLabel(n))));
    let w = Math.max(30, widest + 16);
    if (e.space) w = Math.max(w, Math.min(72, e.space * 9));
    if (e.notes.some((n) => n.bend)) w += 26;
    if (e.notes.some((n) => n.release)) w += 18;
    if (e.notes.some((n) => n.vib)) w += 28;
    if (e.notes.some((n) => n.tech && /^[\/\\]/.test(n.tech))) w += 12;
    if (e.chord) w = Math.max(w, textWidth(F.bold, e.chord) + 12);
    if (x + w / 2 > maxX) {
      // move the unfinished bar to the next row if it isn't the whole row
      const carry = measureStart > 0 && measureStart < row.items.length ? row.items.splice(measureStart) : [];
      newRow();
      measureStart = 0;
      for (const c of carry) { const cw = c.w || 30; row.items.push({ ...c, x: x + cw / 2 }); x += cw; }
    }
    row.items.push({ ...e, x: x + w / 2, w, ...(pending ? { count: pending } : {}) });
    pending = null;
    x += w;
  }
  newRow();
  for (const r of rows) {
    r.hasChords = r.items.some((it) => it.chord);
    r.hasTech = r.items.some((it) => it.t === "pm" || it.count || (it.notes || []).some((n) => n.bend || n.tap || ((n.tech === "h" || n.tech === "p") && n.s === 0)));
    const last = r.items[r.items.length - 1];
    r.endsWithBar = last && last.t === "bar";
    r.endX = r.endsWithBar ? last.x + (last.kind === "single" ? 0 : 2) : Math.max(NOTE_X0 + 40, ...r.items.map((it) => it.x + (it.w || 0) / 2)) + 10;
  }
  return rows;
}

async function renderTab(tab, parsed, opts = {}) {
  const F = await loadFonts();
  const rows = layoutTab(parsed, F);
  const n = parsed.strings;
  const staffH = (n - 1) * LINE_GAP;
  const HEADER = 118;
  const rowH = (r) => (r.label ? 30 : 0) + (r.hasChords ? 26 : 0) + (r.hasTech ? 36 : 12) + staffH + 34;
  const H = HEADER + rows.reduce((s, r) => s + rowH(r), 0) + 44;
  const P = new Picture(TAB_W, Math.min(H, 4000), TAB_THEME.bg, TAB_THEME.inks);

  // ---------- header ----------
  P.rect(0, 0, TAB_W, 7, "band");
  const title = fitText(F.title, tab.title || "Untitled tab", TAB_W - 220);
  P.text(F.title, title, 28, 54, "title");
  const sub = [tab.artist, `Tuning: ${parsed.tuning.join(" ")}`, tab.tempo && `${tab.tempo} BPM`, tab.capo && `Capo ${tab.capo}`].filter(Boolean).join("   ·   ");
  P.text(F.body, fitText(F.body, sub, TAB_W - 60), 28, 84, "sub");
  P.textRight(F.small, "NWNB MUSIC", TAB_W - 28, 30, "accent");
  P.textRight(F.small, "GUITAR TAB", TAB_W - 28, 48, "muted");
  P.hline(28, TAB_W - 28, 102, "soft", 2);

  // ---------- rows ----------
  let y = HEADER;
  for (let ri = 0; ri < rows.length; ri++) {
    const r = rows[ri];
    if (y + rowH(r) > P.h - 40) break;
    if (r.label) {
      P.rect(28, y + 4, 4, 18, "label");
      P.text(F.bold, r.label, 40, y + 18, "label");
      y += 30;
    }
    const chordY = y + 18;
    if (r.hasChords) y += 26;
    const techY = y + 14;
    y += r.hasTech ? 36 : 12;
    const top = y;
    const lineY = (s) => top + s * LINE_GAP;
    const endX = Math.min(TAB_W - 28, r.endX);
    // strings
    for (let s = 0; s < n; s++) {
      P.hline(STAFF_X, endX, lineY(s), "staff", 1);
      const nm = (parsed.tuning[n - 1 - s] || "").toString();
      P.textRight(F.small, nm.length > 1 ? nm : s === 0 && nm.toUpperCase() === "E" ? "e" : nm, STAFF_X - 10, lineY(s) + 5, "muted");
    }
    // start bar + TAB clef
    P.vline(STAFF_X, top, top + staffH + 1, "bar", 2);
    if (!r.endsWithBar) P.vline(endX - 1, top, top + staffH + 1, "bar", 1);
    const clef = ["T", "A", "B"];
    const cy0 = top + staffH / 2 - 21;
    clef.forEach((c, k) => {
      P.clear(STAFF_X + 12, cy0 + k * 21 - 15, 22, 19);
      P.textCenter(F.bold, c, STAFF_X + 23, cy0 + k * 21, "bar");
    });
    // pass 1: bars, chords, counts, palm mute
    let pmStart = null;
    for (const it of r.items) {
      if (it.t === "bar") {
        if (it.kind === "double" || it.kind === "end") { P.vline(it.x - 3, top, top + staffH + 1, "bar", 1); P.vline(it.x + 1, top, top + staffH + 1, "bar", it.kind === "end" ? 3 : 1); }
        else if (it.kind === "repStart" || it.kind === "repEnd") {
          const thick = it.kind === "repStart" ? it.x - 4 : it.x + 2;
          const thin = it.kind === "repStart" ? it.x + 1 : it.x - 2;
          P.vline(thick, top, top + staffH + 1, "bar", 3); P.vline(thin, top, top + staffH + 1, "bar", 1);
          const dx = it.kind === "repStart" ? it.x + 7 : it.x - 7;
          P.dot(dx, top + staffH / 2 - LINE_GAP, 2.8, "bar"); P.dot(dx, top + staffH / 2 + LINE_GAP, 2.8, "bar");
        } else P.vline(it.x, top, top + staffH + 1, "bar", 1);
        if (it.count) P.textCenter(F.bold, it.count, it.x, techY, "accent");
      }
      if (it.chord) P.textCenter(F.bold, it.chord, it.x, chordY, "accent");
      if (it.t === "col" && it.count) P.textCenter(F.bold, it.count, it.x + it.w / 2, techY, "accent");
      if (it.t === "pm") {
        if (it.on) pmStart = it.x;
        else if (pmStart !== null) { drawPM(P, F, pmStart, it.x, techY); pmStart = null; }
      }
    }
    if (pmStart !== null) drawPM(P, F, pmStart, r.endX, techY);
    // pass 2: connections between notes on the same string (drawn under the numbers)
    const cols = r.items.filter((it) => it.t === "col");
    cols.forEach((it, ci) => {
      for (const note of it.notes) {
        if (!note.tech) continue;
        const ny = lineY(note.s);
        const wA = textWidth(F.fret, noteLabel(note)) / 2 + 3;
        const nextCol = cols.slice(ci + 1).find((c) => c.notes.some((m) => m.s === note.s));
        const nb = nextCol && nextCol.notes.find((m) => m.s === note.s);
        const out = note.tech.endsWith("out") || !nb;
        const t = note.tech.replace("out", "");
        if (t === "h" || t === "p") {
          if (out) continue;
          const ax = it.x, bx = nextCol.x;
          const lift = note.s === 0 ? 16 : 13;
          P.curve([ax + 2, ny - 11], [(ax + bx) / 2, ny - 11 - lift], [bx - 2, ny - 11], "tech", 1.5);
          const ly = note.s === 0 ? techY : ny - 12 - lift + 1;
          if (note.s === 0) P.textCenter(F.small, t.toUpperCase(), (ax + bx) / 2, ly, "tech");
          else { P.clear((ax + bx) / 2 - 5, ly - 11, 10, 12); P.textCenter(F.small, t.toUpperCase(), (ax + bx) / 2, ly, "tech"); }
        } else if (t === "/" || t === "\\") {
          const up = out ? t === "/" : nb.f !== "x" && note.f !== "x" ? nb.f > note.f : t === "/";
          const ax = it.x + wA, bx = out ? it.x + wA + 18 : nextCol.x - textWidth(F.fret, noteLabel(nb)) / 2 - 3;
          P.line(ax, up ? ny + 5 : ny - 5, bx, up ? ny - 5 : ny + 5, "tech", 1.7);
        }
      }
    });
    // pass 3: numbers, bends, vibrato, taps
    for (const it of cols) {
      for (const note of it.notes) {
        const label = noteLabel(note);
        const ny = lineY(note.s);
        const tw = textWidth(F.fret, label);
        P.clear(it.x - tw / 2 - 3, ny - 9, tw + 6, 18);
        P.textCenter(F.fret, label, it.x, ny + 8, note.f === "x" || note.ghost ? "muted" : "note");
        if (note.bend) {
          const bx = it.x + tw / 2 + 3;
          const peakX = bx + 20, peakY = top - (r.hasTech ? 16 : 6);
          P.curve([bx, ny], [peakX, ny], [peakX, peakY + 6], "tech", 1.7);
          P.line(peakX, peakY, peakX - 4.5, peakY + 8, "tech", 1.7); P.line(peakX, peakY, peakX + 4.5, peakY + 8, "tech", 1.7);
          const amt = note.bend === 1 ? "½" : note.bend === 2 ? "full" : note.bend === 3 ? "1½" : `${note.bend / 2}`;
          if (r.hasTech) P.textCenter(F.small, amt, peakX, techY, "tech");
          if (note.release) {
            const ex = peakX + 14;
            P.curve([peakX + 1, peakY + 2], [ex, peakY + 2], [ex, ny - 10], "tech", 1.5);
            P.line(ex, ny - 8, ex - 4, ny - 15, "tech", 1.5); P.line(ex, ny - 8, ex + 4, ny - 15, "tech", 1.5);
          }
        }
        if (note.vib) {
          // wavy line right after the number, on the string
          const vx = it.x + tw / 2 + 3;
          P.clear(vx, ny - 5, 22, 10);
          const pts = [];
          for (let k = 0; k <= 18; k++) pts.push([vx + k * 1.15, ny + Math.sin(k / 1.6) * 3]);
          P.poly(pts, "tech", 1.6);
        }
        if (note.tap) P.textCenter(F.bold, "T", it.x, techY, "tech");
      }
    }
    y = top + staffH + 34;
  }

  // ---------- footer ----------
  const by = tab.author ? `by ${tab.author}` : "";
  P.hline(28, TAB_W - 28, P.h - 32, "soft", 1);
  P.text(F.small, opts.footer || "Made with /tab  ·  Northwest New Brunswick Music", 28, P.h - 13, "muted");
  if (by) P.textRight(F.small, fitText(F.small, by, 260), TAB_W - 28, P.h - 13, "muted");
  return P.png();
}

function drawPM(P, F, x0, x1, y) {
  const w = P.text(F.small, "P.M.", x0 - 12, y, "tech");
  let x = x0 - 12 + w + 6;
  while (x + 6 < x1) { P.hline(x, x + 5, y - 4, "tech", 1); x += 9; }
  P.vline(Math.max(x, x0 + w), y - 9, y - 1, "tech", 1);
}
