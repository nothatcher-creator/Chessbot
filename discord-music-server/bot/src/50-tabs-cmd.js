// =====================================================================
// /tab: make, search, view and share guitar tabs as pictures
// Storage (KV "QUEUE"):  tabd:<id>  drafts (30 days)
//                        tab:<guild>:<id>  saved tabs,  tabs:<guild>  the list of saved tabs
// A tab is referred to as d.<id> (draft), l.<id> (saved in the library) or s.<key> (starter tab)
// =====================================================================
const TAB_COLOR = 0xd2602e;
const TAB_MAX = 500;

// Starter tabs: traditional / public domain tunes and exercises, written for this bot
const STARTER_TABS = {
  ode: { t: "Ode to Joy", a: "Beethoven (public domain)", tags: "classical melody beginner", src: `[Melody]
1:0 1:0 1:1 1:3 | 1:3 1:1 1:0 2:3 | 2:1 2:1 2:3 1:0 | 1:0 2:3 2:3 - ||
1:0 1:0 1:1 1:3 | 1:3 1:1 1:0 2:3 | 2:1 2:1 2:3 1:0 | 2:3 2:1 2:1 - |]` },
  twinkle: { t: "Twinkle Twinkle Little Star", a: "Traditional", tags: "nursery melody beginner kids", src: `2:1 2:1 1:3 1:3 | 1:5 1:5 1:3 - | 1:1 1:1 1:0 1:0 | 2:3 2:3 2:1 - |
1:3 1:3 1:1 1:1 | 1:0 1:0 2:3 - | 1:3 1:3 1:1 1:1 | 1:0 1:0 2:3 - |
2:1 2:1 1:3 1:3 | 1:5 1:5 1:3 - | 1:1 1:1 1:0 1:0 | 2:3 2:3 2:1 - |]` },
  greensleeves: { t: "Greensleeves", a: "Traditional", tags: "folk melody minor", tempo: 90, src: `[Verse]
3:2 | 2:1 - 2:3 | 1:0 - 1:1 1:0 | 2:3 - 2:0 | 3:0 - 3:2 2:0 | 2:1 - 3:2 | 3:2 - 3:1 3:2 | 2:0 - 3:1 | 4:2 - 3:2 |
2:1 - 2:3 | 1:0 1:1 1:0 | 2:3 - 2:0 | 3:0 - 3:2 2:0 | 2:1 2:0 3:2 | 3:1 4:4 3:1 | 3:2 - - |]` },
  risingsun: { t: "House of the Rising Sun (chords)", a: "Traditional", tags: "folk chords arpeggio", tempo: 76, src: `[Verse]
Am C | D F | Am C | E E |
Am C | D F | Am E | Am E |]` },
  pentatonic: { t: "E minor pentatonic box", a: "Exercise", tags: "scale lead exercise solo practice", src: `[Up]
6:0 6:3 5:0 5:2 | 4:0 4:2 3:0 3:2 | 2:0 2:3 1:0 1:3 ||
[Down]
1:3 1:0 2:3 2:0 | 3:2 3:0 4:2 4:0 | 5:2 5:0 6:3 6:0 |]` },
  blues: { t: "12-bar blues shuffle in A", a: "Exercise", tags: "blues riff rhythm practice", tempo: 110, src: `[Shuffle]
|: 5:0+4:2 5:0+4:2 5:0+4:4 5:0+4:4 | 5:0+4:2 5:0+4:2 5:0+4:4 5:0+4:4 |
4:0+3:2 4:0+3:2 4:0+3:4 4:0+3:4 | 5:0+4:2 5:0+4:2 5:0+4:4 5:0+4:4 |
6:0+5:2 6:0+5:2 6:0+5:4 6:0+5:4 | 4:0+3:2 4:0+3:2 4:0+3:4 4:0+3:4 | 5:0+4:2 5:0+4:2 5:0+4:4 5:0+4:4 :|` },
  warmup: { t: "Chromatic warm-up", a: "Exercise", tags: "finger exercise practice beginner", src: `6:1 6:2 6:3 6:4 | 5:1 5:2 5:3 5:4 | 4:1 4:2 4:3 4:4 |
3:1 3:2 3:3 3:4 | 2:1 2:2 2:3 2:4 | 1:1 1:2 1:3 1:4 |]` },
  techniques: { t: "Technique sampler", a: "Example", tags: "bends slides hammer-on pull-off vibrato example", src: `[Lead]
3:7b9 3:7b9r7 3:5 | 2:5h8p5 3:7 | 3:7/9 3:9\\7 | 1:12~ ||
[Rhythm]
PM 6:0 6:0 6:3 6:0 /PM 6:5 6:3 x2 | x32010 Am [6:3 1:3] |]` },
};

const tabKey = (guild, id) => `tab:${guild}:${id}`;
const idxKey = (guild) => `tabs:${guild}`;
async function tabIndex(env, guild) { return JSON.parse((env.QUEUE && (await env.QUEUE.get(idxKey(guild)))) || "[]"); }

async function loadTab(env, guild, ref) {
  const [kind, id] = [ref.slice(0, 1), ref.slice(2)];
  if (kind === "s") { const s = STARTER_TABS[id]; return s && { title: s.t, artist: s.a, src: s.src, tempo: s.tempo, author: "NWNB Music", starter: true }; }
  if (!env.QUEUE) return null;
  const raw = await env.QUEUE.get(kind === "d" ? `tabd:${id}` : tabKey(guild, id));
  return raw && JSON.parse(raw);
}
const newId = () => crypto.randomUUID().replace(/-/g, "").slice(0, 10);

// Build the message for one tab: header, the tab picture, buttons
async function tabMessage(tab, ref, { ephemeral = false, type, note, saved } = {}) {
  const parsed = parseTab(tab.src, { tuning: tab.tuning });
  if (!parsed.events.some((e) => e.t === "col")) {
    return oops(`I couldn't find any notes in that.${parsed.errors.length ? `\nI got stuck on: \`${clip(parsed.errors.slice(0, 3).join("`, `"), 200)}\`` : ""}\nTry \`/tab help\` for how to write them, e.g. \`6:0 5:2 4:2h4 | x32010 Am\`.`);
  }
  const title = tab.title || parsed.meta.title || "Untitled tab";
  const info = {
    title, artist: tab.artist || parsed.meta.artist, author: tab.author,
    tempo: tab.tempo || parsed.meta.tempo, capo: parsed.meta.capo,
  };
  let png;
  try { png = await renderTab(info, parsed); } catch (err) {
    console.log("render error", err?.stack || err);
    return send(card({ title: `🎸 ${title}`, description: "I couldn't draw this one, so here it is as text:\n```\n" + clip(tabToText(info, parsed), 3500) + "\n```", color: TAB_COLOR, footer: "/tab" }), { ephemeral, type });
  }
  const bits = [info.artist, parsed.tuning.join(" ") !== "E A D G B E" && `Tuning ${parsed.tuning.join(" ")}`, info.tempo && `${info.tempo} BPM`, info.author && `by ${info.author}`].filter(Boolean);
  const lines = [bits.join("  ·  ")];
  if (parsed.errors.length) lines.push(`-# ⚠️ Skipped what I couldn't read: ${clip(parsed.errors.slice(0, 4).map((x) => `\`${x}\``).join(" "), 180)}`);
  if (note) lines.push(note);
  const kind = ref[0];
  const buttons = [
    kind === "d" && !saved && button("Save to library", `tab_save:${ref}`, { style: 3, emoji: "💾" }),
    saved && button("Saved", "tab_noop", { style: 3, emoji: "✅", disabled: true }),
    button(kind === "s" ? "Make my own copy" : "Edit", `tab_edit:${ref}`, { emoji: "✏️" }),
    button("Copy as text", `tab_text:${ref}`, { emoji: "📄" }),
    ephemeral && button("Post it here", `tab_post:${ref}`, { style: 1, emoji: "📣" }),
  ];
  return send(card({ title: `🎸 ${title}`, description: lines.filter(Boolean).join("\n"), color: TAB_COLOR, footer: "/tab" }), {
    ephemeral, type,
    media: [{ url: "attachment://tab.png", description: `Guitar tab: ${title}` }],
    files: [{ name: "tab.png", data: png }],
    components: [row(buttons)],
  });
}

function tabModal(customId, t = {}) {
  const input = (id, label, style, required, max, placeholder, description) => ({
    type: 18, label, ...(description ? { description } : {}),
    component: { type: 4, custom_id: id, style, required, max_length: max, placeholder, ...(t[id] ? { value: String(t[id]).slice(0, max) } : {}) },
  });
  return {
    custom_id: customId,
    title: "Make a tab",
    components: [
      input("title", "Song or riff name", 1, false, 80, "e.g. My new riff"),
      input("artist", "Artist", 1, false, 60, "optional"),
      input("tuning", "Tuning", 1, false, 40, "standard, drop D, DADGAD, open G, bass…"),
      input("src", "Your tab", 2, true, 4000, "e|---0---2---  or quick notes like  6:0 5:2 4:2h4 | x32010 Am", "Paste a text tab, or use quick notes (see /tab help)"),
    ],
  };
}

const tabTitle = (t) => t.title || parseTab(t.src).meta.title || "Untitled tab";
const canManage = (i, t) => t.authorId === userOf(i)?.id || isMod(i.member);

async function handleTab(i, env) {
  const sub = i.data.options?.[0];
  const user = userOf(i);
  const guild = i.guild_id || "dm";
  switch (sub?.name) {
    case "make": {
      const priv = opt(sub, "private") ?? false;
      const notes = opt(sub, "notes");
      const pre = { title: opt(sub, "title"), artist: opt(sub, "artist"), tuning: opt(sub, "tuning"), tempo: opt(sub, "tempo") };
      if (!notes) {
        // Remember the options they already picked, then open the popup
        const id = newId();
        if (env.QUEUE) await env.QUEUE.put(`tabd:${id}`, JSON.stringify({ ...pre, src: "", author: nameOf(user), authorId: user?.id }), { expirationTtl: 60 * 60 * 24 * 30 });
        return json({ type: 9, data: tabModal(`tab_modal:d.${id}:${priv ? 1 : 0}:new`, { ...pre, tuning: pre.tuning && TUNING_LABELS[pre.tuning] }) });
      }
      const tab = { ...pre, src: notes, author: nameOf(user), authorId: user?.id };
      const id = newId();
      if (env.QUEUE) await env.QUEUE.put(`tabd:${id}`, JSON.stringify(tab), { expirationTtl: 60 * 60 * 24 * 30 });
      return tabMessage(tab, `d.${id}`, { ephemeral: priv });
    }
    case "search": return tabSearch(env, guild, opt(sub, "query"));
    case "view": {
      const ref = await resolveTabName(env, guild, opt(sub, "name"));
      const tab = ref && (await loadTab(env, guild, ref));
      if (!tab) return oops(`I couldn't find a tab called **${clip(opt(sub, "name"), 60)}**. Try \`/tab search\` or \`/tab library\`.`);
      return tabMessage(tab, ref, { ephemeral: opt(sub, "private") ?? false, saved: ref[0] === "l" });
    }
    case "library": return tabLibrary(env, guild, 0, 4);
    case "delete": {
      const ref = await resolveTabName(env, guild, opt(sub, "name"));
      if (!ref || ref[0] !== "l") return oops("I can only delete tabs saved in this server's library.");
      const tab = await loadTab(env, guild, ref);
      if (!tab) return oops("That tab is already gone.");
      if (!canManage(i, tab)) return oops(`Only ${tab.author || "the person who saved it"} or a Mod can delete that tab.`);
      await env.QUEUE.delete(tabKey(guild, ref.slice(2)));
      await env.QUEUE.put(idxKey(guild), JSON.stringify((await tabIndex(env, guild)).filter((x) => x.id !== ref.slice(2))));
      return send(card({ title: "🗑️ Tab deleted", description: `**${clip(tabTitle(tab), 80)}** is out of the library.`, color: TAB_COLOR, footer: "/tab" }), { ephemeral: true });
    }
    case "help": return tabHelp();
  }
  return oops("Unknown tab command.");
}

// The name box offers saved tabs as you type
async function tabAutocomplete(i, env) {
  const sub = i.data.options?.[0];
  const q = String(sub?.options?.find((o) => o.focused)?.value || "").toLowerCase();
  const guild = i.guild_id || "dm";
  const idx = await tabIndex(env, guild);
  const all = [
    ...idx.map((x) => ({ ref: `l.${x.id}`, label: `${x.t}${x.a ? ` · ${x.a}` : ""}${x.by ? ` (by ${x.by})` : ""}`, text: `${x.t} ${x.a || ""} ${x.by || ""}` })),
    ...(sub?.name === "delete" ? [] : Object.entries(STARTER_TABS).map(([k, s]) => ({ ref: `s.${k}`, label: `${s.t} · ${s.a} (starter)`, text: `${s.t} ${s.a} ${s.tags}` }))),
  ];
  const choices = all.filter((x) => !q || x.text.toLowerCase().includes(q)).slice(0, 25).map((x) => ({ name: clip(x.label, 100), value: x.ref }));
  return json({ type: 8, data: { choices } });
}

async function resolveTabName(env, guild, name) {
  name = String(name || "").trim();
  if (/^[dls]\.[\w-]+$/.test(name)) return name;
  const q = name.toLowerCase();
  const idx = await tabIndex(env, guild);
  const hit = idx.find((x) => x.t.toLowerCase() === q) || idx.find((x) => x.t.toLowerCase().includes(q));
  if (hit) return `l.${hit.id}`;
  const st = Object.entries(STARTER_TABS).find(([, s]) => s.t.toLowerCase().includes(q));
  return st ? `s.${st[0]}` : null;
}

function scoreTab(text, words) {
  const t = text.toLowerCase();
  let s = 0;
  for (const w of words) if (t.includes(w)) s += t.split(/\W+/).includes(w) ? 2 : 1;
  return s;
}

async function tabSearch(env, guild, query) {
  query = clip(String(query || "").trim(), 80);
  const words = query.toLowerCase().split(/\s+/).filter((w) => w.length > 1);
  const idx = await tabIndex(env, guild);
  const results = [
    ...idx.map((x) => ({ ref: `l.${x.id}`, t: x.t, a: x.a, by: x.by, s: scoreTab(`${x.t} ${x.a || ""}`, words) * 2 })),
    ...Object.entries(STARTER_TABS).map(([k, s]) => ({ ref: `s.${k}`, t: s.t, a: s.a, starter: true, s: scoreTab(`${s.t} ${s.a} ${s.tags}`, words) })),
  ].filter((x) => x.s > 0).sort((a, b) => b.s - a.s).slice(0, 10);
  const q = encodeURIComponent(query);
  const links = row(
    linkButton("Songsterr", `https://www.songsterr.com/?pattern=${q}`, "🔎"),
    linkButton("Ultimate Guitar", `https://www.ultimate-guitar.com/search.php?search_type=title&value=${q}`, "🔎"),
  );
  const list = results.map((x, n) => `**${n + 1}.** ${x.t}${x.a ? ` · *${x.a}*` : ""}${x.by ? ` · by ${x.by}` : ""}${x.starter ? " · starter" : ""}`).join("\n");
  const components = [];
  if (results.length) components.push(row({
    type: 3, custom_id: "tab_open", placeholder: "Open a tab as a picture",
    options: results.map((x) => ({ label: clip(x.t, 100), value: x.ref, description: clip([x.a, x.by && `by ${x.by}`].filter(Boolean).join(" · ") || "Tab", 100), emoji: { name: "🎸" } })),
  }));
  components.push(links);
  return send(card({
    title: `🔎 Tabs for "${query}"`,
    description: results.length
      ? `${list}\n\nPick one below to see it as a tab picture. The two big tab sites open in your browser.`
      : `Nothing in this server's library yet for that.\nThe big tab sites might have it: tap a button below. Got it figured out? Share it with \`/tab make\` so it's here next time.`,
    color: TAB_COLOR, footer: "/tab search",
  }), { components });
}

async function tabLibrary(env, guild, page, type) {
  const idx = (await tabIndex(env, guild)).slice().reverse(); // newest first
  const per = 10;
  const pages = Math.max(1, Math.ceil(idx.length / per));
  page = Math.min(Math.max(0, page), pages - 1);
  const items = idx.slice(page * per, page * per + per);
  const starters = Object.entries(STARTER_TABS);
  const desc = items.length
    ? items.map((x, n) => `**${page * per + n + 1}.** ${x.t}${x.a ? ` · *${x.a}*` : ""}${x.by ? ` · by ${x.by}` : ""}`).join("\n")
    : "No tabs saved yet. Make one with `/tab make` and press **Save to library**.";
  const options = [
    ...items.map((x) => ({ label: clip(x.t, 100), value: `l.${x.id}`, description: clip([x.a, x.by && `by ${x.by}`].filter(Boolean).join(" · ") || "Saved tab", 100), emoji: { name: "🎸" } })),
    ...(page === 0 ? starters.slice(0, 25 - items.length).map(([k, s]) => ({ label: clip(s.t, 100), value: `s.${k}`, description: `${s.a} · starter tab`, emoji: { name: "⭐" } })) : []),
  ];
  return send(card({
    title: `📚 Tab library · ${idx.length} saved`,
    description: desc,
    fields: page === 0 ? [{ name: "⭐ Starter tabs", value: starters.map(([, s]) => s.t).join(" · ") }] : [],
    color: TAB_COLOR, footer: `/tab library · page ${page + 1} of ${pages}`,
  }), {
    type,
    components: [
      row({ type: 3, custom_id: "tab_open", placeholder: "Open a tab as a picture", options }),
      ...(pages > 1 ? [row(
        button("Newer", `tab_lib:${page - 1}`, { emoji: "◀️", disabled: page === 0 }),
        button(`${page + 1} / ${pages}`, "tab_noop", { disabled: true }),
        button("Older", `tab_lib:${page + 1}`, { emoji: "▶️", disabled: page >= pages - 1 }),
      )] : []),
    ],
  });
}

const TAB_HELP_EXAMPLE = `title: Example riff
[Intro]
6:0 5:2 4:2h4 3:2 | x32010 Am [6:3 1:3] |
3:7b9 2:5~ 4:2/4 1:12p10 | PM 6:0 6:0 6:3 /PM 6:5 x2 ||`;

async function tabHelp() {
  const parsed = parseTab(TAB_HELP_EXAMPLE);
  const png = await renderTab({ title: "Example riff", author: "NWNB Music" }, parsed);
  return send(card({
    title: "🎸 How to write tabs",
    description: "Use `/tab make` and either **paste a normal text tab** (the `e|---0---|` kind) or type **quick notes**:",
    fields: [
      { name: "Notes", value: "`6:3` = string 6 (low E), fret 3 · string 1 is the high e\n`6:0 5:2 4:2` = one note after another\n`6:3+1:3` or `[6:3 1:3]` = played together\n`x32010` or `8.10.10.9.8.8` = a whole chord shape\n`Am` `C` `G7` = chord names become chord shapes" },
      { name: "Techniques", value: "`h` hammer-on `5h7` · `p` pull-off `7p5` · `/` `\\` slides `5/7`\n`b` bend `7b9` · `r` release `7b9r7` · `~` vibrato `5~`\n`x` muted · `(5)` ghost · `<12>` harmonic · `t` tap" },
      { name: "Layout", value: "`|` bar · `||` end · `|:` `:|` repeats · `-` a little space\n`x2` repeat count · `PM` … `/PM` palm mute · `[Verse]` section name\nNew line = new row. Add `title:` `artist:` `tuning:` `tempo:` lines at the top if you like." },
    ],
    color: TAB_COLOR, footer: "/tab help",
  }), {
    ephemeral: true,
    media: [{ url: "attachment://tab.png", description: "Example tab" }],
    files: [{ name: "tab.png", data: png }],
    components: [row({ type: 2, style: 2, label: "This example as text", custom_id: "tab_text:s.helpexample", emoji: { name: "📄" } })],
  });
}

// ---------- buttons, menus and popups ----------
async function tabButton(i, env, kind, a, b) {
  const guild = i.guild_id || "dm";
  if (kind === "tab_noop") return json({ type: 6 });
  if (kind === "tab_lib") return tabLibrary(env, guild, +a || 0, 7);
  if (kind === "tab_open") {
    const ref = i.data.values?.[0];
    const tab = ref && (await loadTab(env, guild, ref));
    if (!tab) return oops("That tab isn't there any more.");
    return tabMessage(tab, ref, { ephemeral: true, type: 4, saved: ref[0] === "l" });
  }
  const ref = a;
  const tab = ref === "s.helpexample" ? { src: TAB_HELP_EXAMPLE } : await loadTab(env, guild, ref);
  if (!tab) return oops("That tab has expired. Make it again with `/tab make`!");
  if (kind === "tab_text") {
    const parsed = parseTab(tab.src, { tuning: tab.tuning });
    const text = tabToText({ title: tabTitle(tab) }, parsed);
    if (text.length < 3700) return send(card({ title: `📄 ${tabTitle(tab)}`, description: "```\n" + text + "\n```", color: TAB_COLOR, footer: "/tab" }), { ephemeral: true, type: 4 });
    return send(card({ title: `📄 ${tabTitle(tab)}`, description: "It's a long one, so here it is as a text file.", color: TAB_COLOR, footer: "/tab" }), { ephemeral: true, type: 4, files: [{ name: "tab.txt", data: new TextEncoder().encode(text), type: "text/plain" }] });
  }
  if (kind === "tab_post") return tabMessage(tab, ref, { ephemeral: false, type: 4, saved: ref[0] === "l", note: `-# Shared by ${nameOf(userOf(i))}` });
  if (kind === "tab_edit") {
    if (ref[0] !== "s" && !canManage(i, tab)) return oops(`Only ${tab.author || "the person who made it"} or a Mod can edit this tab. Use **Copy as text** and \`/tab make\` to make your own version.`);
    const priv = (i.message?.flags & EPHEMERAL) ? 1 : 0;
    return json({ type: 9, data: tabModal(`tab_modal:${ref}:${priv}:edit`, { title: tabTitle(tab), artist: tab.artist, tuning: TUNING_LABELS[tab.tuning] || tab.tuning, src: tab.src }) });
  }
  if (kind === "tab_save") {
    if (ref[0] !== "d") return oops("That tab is already saved.");
    if (!canManage(i, tab)) return oops(`Only ${tab.author || "the person who made it"} can save this tab.`);
    const idx = await tabIndex(env, guild);
    if (idx.length >= TAB_MAX) return oops(`The library is full (${TAB_MAX} tabs). Ask a Mod to tidy it up with \`/tab delete\`.`);
    const id = newId();
    const title = tabTitle(tab);
    await env.QUEUE.put(tabKey(guild, id), JSON.stringify({ ...tab, title, saved: Date.now() }));
    idx.push({ id, t: clip(title, 80), a: tab.artist ? clip(tab.artist, 60) : undefined, by: tab.author, u: tab.authorId, at: Date.now() });
    await env.QUEUE.put(idxKey(guild), JSON.stringify(idx));
    return tabMessage({ ...tab, title }, `l.${id}`, { type: 7, ephemeral: !!(i.message?.flags & EPHEMERAL), saved: true, note: "-# 💾 Saved to the library. Anyone can find it with `/tab search` or `/tab view`." });
  }
  return oops("That button isn't set up.");
}

async function tabModalSubmit(i, env, ref, priv, mode) {
  const guild = i.guild_id || "dm";
  const v = readModalAny(i);
  const user = userOf(i);
  const old = (await loadTab(env, guild, ref)) || {};
  const tuningKey = v.tuning ? Object.keys(STD_TUNINGS).find((k) => parseTuning(v.tuning) === STD_TUNINGS[k]) : null;
  const tab = {
    ...old, starter: undefined,
    title: v.title || "", artist: v.artist || "", src: v.src || "",
    tuning: tuningKey || (v.tuning && parseTuning(v.tuning) ? v.tuning : old.tuning),
  };
  if (ref[0] === "s" || !old.authorId) { tab.author = nameOf(user); tab.authorId = user?.id; }
  if (ref[0] === "l") {
    if (!canManage(i, old)) return oops("Only the person who saved it or a Mod can change this tab.");
    await env.QUEUE.put(tabKey(guild, ref.slice(2)), JSON.stringify({ ...tab, title: tabTitle(tab) }));
    const idx = await tabIndex(env, guild);
    const e = idx.find((x) => x.id === ref.slice(2));
    if (e) { e.t = clip(tabTitle(tab), 80); e.a = tab.artist ? clip(tab.artist, 60) : undefined; await env.QUEUE.put(idxKey(guild), JSON.stringify(idx)); }
    return tabMessage(tab, ref, { type: i.message ? 7 : 4, ephemeral: priv === "1", saved: true, note: "-# ✏️ Updated in the library." });
  }
  let id = ref.slice(2);
  if (ref[0] === "s") id = newId();
  if (env.QUEUE) await env.QUEUE.put(`tabd:${id}`, JSON.stringify(tab), { expirationTtl: 60 * 60 * 24 * 30 });
  const update = mode === "edit" && ref[0] === "d" && i.message;
  return tabMessage(tab, `d.${id}`, { type: update ? 7 : 4, ephemeral: priv === "1" });
}
