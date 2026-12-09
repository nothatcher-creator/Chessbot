// Discord bot for Northwest New Brunswick Music, as a Cloudflare Worker.
// Discord sends every slash command and button press here (Interactions Endpoint URL).
//
// Settings (Cloudflare → Worker → Settings → Variables and Secrets):
//   DISCORD_PUBLIC_KEY  plain text  the app's Public Key (General Information page)
//   DISCORD_TOKEN       secret      the bot token, only needed for the role buttons
//   QUEUE               KV namespace for the /queue command

// Role buttons may only hand out these roles (role id → name).
const BUTTON_ROLES = {
  "1579949058888437830": "Producer",
  "1579949060280950864": "Songwriter",
  "1579949061581308004": "Vocalist",
  "1579949063783325736": "Instrumentalist",
  "1579949065238745361": "Beatmaker",
  "1579949065917956187": "DJ",
  "1579949067352674375": "Listener",
};

const PROMPTS = [
  "Write about a place you can never go back to.",
  "A love song where you never say the word \"love\".",
  "Start with the line: *\"The streetlights knew before I did.\"*",
  "Write from the point of view of an object in your room.",
  "A song about a text you never sent.",
  "Describe one moment in slow motion.",
  "Write about your hometown in exactly 8 lines.",
  "An argument told from both sides: verse 1 is one person, verse 2 the other.",
  "A hype song about something boring.",
  "Write a chorus using only one-syllable words.",
  "A song about the first warm day after a long winter.",
  "Write about a road you drive all the time.",
  "A goodbye song that sounds happy.",
  "Start with the line: *\"Nobody told me the river was this loud.\"*",
  "Write a song to your younger self.",
  "A song set entirely at a gas station at 2 am.",
  "Write about something you lost and never found.",
  "A song about a friend who moved away.",
  "Write a verse where every line starts with the same word.",
  "A song about a storm, but it's really about a person.",
  "Write about the sound of your house at night.",
  "A song that takes place over one car ride.",
  "Write a breakup song from the point of view of the one who left.",
  "A song about a small town legend.",
  "Write about the last day of summer.",
];

const CHALLENGES = [
  "**One Sample, One Song**: build a whole track from a single recorded sound.",
  "**Speed Round**: write and record a full song idea in 30 minutes.",
  "**Genre Swap**: remake a song you love in a totally different genre.",
  "**Three Chords Only**: make a track using just three chords the whole way through.",
  "**Field Recording**: record sounds outside (river, traffic, birds) and turn them into drums.",
  "**No Drums**: make a track with groove and energy but zero percussion.",
  "**Phone Only**: make a beat using only apps on your phone.",
  "**60 BPM / 160 BPM**: make one track at 60 BPM and another at 160 BPM.",
  "**Hum to Hit**: hum a melody into your voice memos, then build a full song around it.",
  "**Flip a Classic**: sample or reinterpret a public-domain folk song or fiddle tune.",
  "**Collab Chain**: start an 8-bar loop and pass it to someone else to add a part.",
  "**Minute Song**: make a complete song (intro, verse, chorus, outro) in under 60 seconds.",
  "**Bilingual Bars**: write a verse that switches between French and English.",
  "**Lo-fi Kitchen**: make a lo-fi beat using only kitchen sounds.",
  "**Remix a Member**: remix a track posted in #finished-tracks (ask permission first!).",
];

const SHARP = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"];
const FLAT = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"];
const SCALES = {
  major: { steps: [0, 2, 4, 5, 7, 9, 11], qual: ["", "m", "m", "", "", "m", "dim"], num: ["I", "ii", "iii", "IV", "V", "vi", "vii°"] },
  minor: { steps: [0, 2, 3, 5, 7, 8, 10], qual: ["m", "dim", "", "m", "m", "", ""], num: ["i", "ii°", "III", "iv", "v", "VI", "VII"] },
};
const FLAT_KEYS = { major: ["F", "Bb", "Eb", "Ab", "C#"], minor: ["D", "G", "C", "F", "Bb", "Eb"] };
const PROGRESSIONS = [
  ["major", [0, 4, 5, 3], "the pop progression, used in countless hits"],
  ["major", [5, 3, 0, 4], "emotional and anthemic"],
  ["major", [0, 5, 3, 4], "50s / doo-wop"],
  ["major", [1, 4, 0], "jazz ii–V–I, try 7th chords"],
  ["major", [0, 3, 0, 4], "classic rock and country"],
  ["major", [3, 0, 4, 5], "uplifting, starts away from home"],
  ["major", [0, 2, 3, 4], "bright and walking upward"],
  ["minor", [0, 5, 2, 6], "dark and epic, great for trap, drill and rock"],
  ["minor", [0, 6, 5, 6], "moody, Andalusian-ish"],
  ["minor", [0, 3, 5, 4], "sad and cinematic"],
  ["minor", [0, 3, 0, 4], "minor blues feel; try making v a major V"],
  ["minor", [5, 6, 0, 0], "rising tension into the home chord"],
];

function chordsIn(key, scale) {
  const names = FLAT_KEYS[scale].includes(key) ? FLAT : SHARP;
  const root = Math.max(SHARP.indexOf(key), FLAT.indexOf(key));
  const s = SCALES[scale];
  return s.steps.map((st, i) => ({ chord: names[(root + st) % 12] + s.qual[i], num: s.num[i] }));
}


// ---------- music theory helpers ----------
const MODES = {
  "major": [0, 2, 4, 5, 7, 9, 11],
  "minor": [0, 2, 3, 5, 7, 8, 10],
  "major pentatonic": [0, 2, 4, 7, 9],
  "minor pentatonic": [0, 3, 5, 7, 10],
  "blues": [0, 3, 5, 6, 7, 10],
  "dorian": [0, 2, 3, 5, 7, 9, 10],
  "mixolydian": [0, 2, 4, 5, 7, 9, 10],
  "lydian": [0, 2, 4, 6, 7, 9, 11],
  "phrygian": [0, 1, 3, 5, 7, 8, 10],
  "harmonic minor": [0, 2, 3, 5, 7, 8, 11],
};
const MINORISH = ["minor", "minor pentatonic", "blues", "dorian", "phrygian", "harmonic minor"];
const CHORD_TYPES = {
  "": [[0, 4, 7], "major"], "maj": [[0, 4, 7], "major"], "m": [[0, 3, 7], "minor"], "min": [[0, 3, 7], "minor"],
  "-": [[0, 3, 7], "minor"], "dim": [[0, 3, 6], "diminished"], "°": [[0, 3, 6], "diminished"],
  "aug": [[0, 4, 8], "augmented"], "+": [[0, 4, 8], "augmented"], "5": [[0, 7], "power chord"],
  "6": [[0, 4, 7, 9], "major 6th"], "m6": [[0, 3, 7, 9], "minor 6th"], "7": [[0, 4, 7, 10], "dominant 7th"],
  "maj7": [[0, 4, 7, 11], "major 7th"], "M7": [[0, 4, 7, 11], "major 7th"], "m7": [[0, 3, 7, 10], "minor 7th"],
  "m7b5": [[0, 3, 6, 10], "half-diminished"], "ø": [[0, 3, 6, 10], "half-diminished"],
  "dim7": [[0, 3, 6, 9], "diminished 7th"], "sus2": [[0, 2, 7], "suspended 2nd"],
  "sus4": [[0, 5, 7], "suspended 4th"], "sus": [[0, 5, 7], "suspended 4th"], "7sus4": [[0, 5, 7, 10], "7 sus4"],
  "add9": [[0, 4, 7, 14], "add 9"], "madd9": [[0, 3, 7, 14], "minor add 9"], "9": [[0, 4, 7, 10, 14], "dominant 9th"],
  "maj9": [[0, 4, 7, 11, 14], "major 9th"], "m9": [[0, 3, 7, 10, 14], "minor 9th"], "mmaj7": [[0, 3, 7, 11], "minor-major 7th"],
};
const INTERVAL_NAMES = { 0: "root", 2: "2nd", 3: "♭3rd", 4: "3rd", 5: "4th", 6: "♭5th", 7: "5th", 8: "♯5th", 9: "6th", 10: "♭7th", 11: "7th", 14: "9th" };

const noteIndex = (n) => { const i = SHARP.indexOf(n); return i >= 0 ? i : FLAT.indexOf(n); };
const normNote = (n) => n.charAt(0).toUpperCase() + n.slice(1).replace("♯", "#").replace("♭", "b");

function parseChord(text) {
  const m = /^([A-Ga-g])([#b♯♭]?)([^/]*)(?:\/([A-Ga-g][#b♯♭]?))?$/.exec(text.trim());
  if (!m) return null;
  const root = normNote(m[1] + m[2]);
  const type = CHORD_TYPES[m[3]];
  if (noteIndex(root) < 0 || !type) return null;
  return { root, suffix: m[3], type, bass: m[4] ? normNote(m[4]) : null };
}

// ---------- songwriting data ----------
const GENRES = [
  ["lo-fi hip hop", 70, 90], ["trap", 130, 150], ["house", 120, 128], ["drum & bass", 170, 176],
  ["boom bap", 85, 95], ["pop", 100, 120], ["country", 90, 120], ["indie folk", 80, 110],
  ["R&B", 65, 90], ["reggaeton", 90, 100], ["synthwave", 80, 118], ["rock", 110, 140],
  ["drill", 140, 145], ["afrobeats", 100, 115], ["ambient", 60, 90], ["punk", 160, 200],
  ["fiddle folk", 100, 130], ["funk", 95, 115], ["emo", 120, 160], ["jazz", 100, 180],
];
const TWISTS = [
  "use one sound you recorded outside", "no more than 4 tracks", "include a key change",
  "finish it in 30 minutes", "build it around a vocal chop", "include a fiddle or an acoustic guitar",
  "free plugins only", "start with the chorus", "no hi-hats allowed", "use your phone's voice memos for one part",
  "make the bass the lead", "add a 4-bar silence somewhere", "every section must be 8 bars",
];
const T_ADJ = ["Midnight", "Northern", "Golden", "Broken", "Quiet", "Electric", "Frozen", "Lonely", "Wild", "Neon", "Paper", "Slow", "Last", "Burning", "Blue"];
const T_NOUN = ["River", "Pines", "Highway", "Static", "Heartbeat", "Fire", "Ghosts", "Radio", "Snowfall", "Lights", "Bridge", "Summer", "Echoes", "Thunder", "Porch"];
const T_PLACE = ["Madawaska", "the Saint John", "Grand Falls", "Edmundston", "the County Line", "Route 2", "Saint-Quentin", "the Valley"];
const T_FORMS = [
  (a, n) => `${a} ${n}`, (a, n) => `${n} on ${pick(T_PLACE)}`, (a, n, p) => `Down by ${p}`,
  (a, n) => `Under the ${n}`, (a, n) => `${a} in ${pick(T_PLACE)}`, (a, n) => `All the ${n}`,
  (a, n) => `${n} (Don't Let Go)`, (a, n) => `When the ${n} Comes Back`, (a, n) => `${a} Like Me`,
  (a, n) => `Somewhere Past ${pick(T_PLACE)}`, (a, n) => `${a}, ${a.toLowerCase()} ${n.toLowerCase()}`,
];

const HELP = `# 🎶 Bot commands
**Music theory & production**
\`/chords\` all chords in a key · \`/progression\` random progression · \`/chord\` notes in a chord (Am7, Cmaj9, D/F#)
\`/scale\` notes in a scale or mode · \`/transpose\` move chords up or down · \`/capo\` easy guitar shapes for any key
\`/bpm\` delay and note lengths in ms for a tempo
**Songwriting & ideas**
\`/rhyme\` rhymes for a word · \`/prompt\` writing prompt · \`/songtitle\` song title ideas
\`/challenge\` random challenge · \`/roulette\` random genre + tempo + key + twist to make a beat
**Server**
\`/gig\` post a show card · \`/queue add / list / next / leave\` the listening party queue`;

const pick = (arr) => arr[Math.floor(Math.random() * arr.length)];
const clip = (s, n) => (s && s.length > n ? s.slice(0, n - 1) + "…" : s);
const opt = (data, name) => data.options?.find((o) => o.name === name)?.value;

const reply = (content, extra = {}) =>
  json({ type: 4, data: { content, allowed_mentions: { parse: [] }, ...extra } });
const privateReply = (content) => reply(content, { flags: 64 });
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

function hexToBytes(hex) {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.substr(i * 2, 2), 16);
  return out;
}

async function verify(request, body, publicKey) {
  const sig = request.headers.get("x-signature-ed25519");
  const ts = request.headers.get("x-signature-timestamp");
  if (!sig || !ts || !publicKey) return false;
  try {
    const key = await crypto.subtle.importKey("raw", hexToBytes(publicKey), { name: "Ed25519" }, false, ["verify"]);
    return await crypto.subtle.verify("Ed25519", key, hexToBytes(sig), new TextEncoder().encode(ts + body));
  } catch {
    return false;
  }
}

async function handleCommand(i, env) {
  const d = i.data;
  switch (d.name) {
    case "chords": {
      const key = opt(d, "key");
      const scale = opt(d, "scale") || "major";
      const list = chordsIn(key, scale).map((c) => `**${c.chord}** (${c.num})`).join(" · ");
      const tip = scale === "minor"
        ? "\n💡 In minor keys, the v chord is often played major (V) for a stronger pull home."
        : "\n💡 The I, IV, V and vi chords alone can carry a whole song.";
      return reply(`🎹 **Chords in ${key} ${scale}**\n${list}${tip}`);
    }
    case "progression": {
      const key = opt(d, "key") || "C";
      const [scale, degrees, vibe] = pick(PROGRESSIONS);
      const chords = chordsIn(key, scale);
      const names = degrees.map((n) => chords[n].chord).join(" – ");
      const nums = degrees.map((n) => chords[n].num).join(" – ");
      return reply(`🎼 **${names}**  (${key} ${scale}: ${nums})\n*${vibe}*`);
    }
    case "prompt":
      return reply(`✍️ **Songwriting prompt:** ${pick(PROMPTS)}`);
    case "challenge":
      return reply(`🏆 **Challenge:** ${pick(CHALLENGES)}`);
    case "gig": {
      const link = opt(d, "link");
      const fields = [
        { name: "📍 Where", value: clip(opt(d, "where"), 1000), inline: true },
        { name: "📅 When", value: clip(opt(d, "when"), 1000), inline: true },
      ];
      if (opt(d, "price")) fields.push({ name: "🎟️ Price", value: clip(opt(d, "price"), 1000), inline: true });
      if (link) fields.push({ name: "🔗 Info", value: clip(link, 1000) });
      const user = i.member?.user ?? i.user;
      return json({
        type: 4,
        data: {
          allowed_mentions: { parse: [] },
          embeds: [{
            title: `🎤 ${clip(opt(d, "who"), 240)}`,
            color: 0xff9e5e,
            fields,
            footer: { text: `Posted by ${user?.global_name || user?.username || "someone"} · /gig` },
          }],
        },
      });
    }

    case "help":
      return privateReply(HELP);
    case "bpm": {
      const bpm = opt(d, "bpm");
      const q = 60000 / bpm;
      const row = (label, mult) => {
        const ms = q * mult;
        return `\`${label.padEnd(6)}\` ${ms.toFixed(1).padStart(7)} ms · dotted ${(ms * 1.5).toFixed(1)} · triplet ${(ms * 2 / 3).toFixed(1)}`;
      };
      return reply([
        `⏱️ **${bpm} BPM**`,
        row("1/1", 4), row("1/2", 2), row("1/4", 1), row("1/8", 0.5), row("1/16", 0.25),
        `🎚️ LFO synced to 1/4: **${(bpm / 60).toFixed(2)} Hz** · 4 bars of 4/4 = **${((q * 16) / 1000).toFixed(2)} s**`,
        `💡 Reverb pre-delay ≈ 1/64 (${(q / 16).toFixed(1)} ms). Try a 1/8 dotted delay for that classic bounce.`,
      ].join("\n"));
    }
    case "chord": {
      const c = parseChord(opt(d, "name"));
      if (!c) return privateReply("I couldn't read that chord. Try something like `C`, `Am7`, `F#m`, `Bbmaj7`, `Dsus4`, `G/B`.");
      const names = c.root.includes("b") || ["F"].includes(c.root) ? FLAT : SHARP;
      const r = noteIndex(c.root);
      const notes = c.type[0].map((iv) => `**${names[(r + iv) % 12]}** (${INTERVAL_NAMES[iv]})`);
      const bass = c.bass ? `\n🎸 Bass note: **${c.bass}**` : "";
      return reply(`🎹 **${c.root}${c.suffix}${c.bass ? "/" + c.bass : ""}**: ${c.type[1]}\n${notes.join(" · ")}${bass}`);
    }
    case "scale": {
      const key = opt(d, "key");
      const mode = opt(d, "mode") || "major";
      const flats = FLAT_KEYS[MINORISH.includes(mode) ? "minor" : "major"].includes(key) || key.includes("b");
      const names = flats ? FLAT : SHARP;
      const r = noteIndex(key);
      const notes = MODES[mode].map((iv) => names[(r + iv) % 12]);
      const tips = {
        "blues": "💡 The ♭5 is the \"blue note\": slide through it, don't sit on it.",
        "dorian": "💡 Dorian is minor with a bright 6th: funky, soulful, a bit hopeful.",
        "mixolydian": "💡 Mixolydian is major with a ♭7: classic rock and country riffs.",
        "lydian": "💡 Lydian's ♯4 sounds dreamy and floaty: think film scores.",
        "phrygian": "💡 Phrygian's ♭2 sounds dark and tense: great for metal, drill and flamenco.",
        "minor pentatonic": "💡 Almost impossible to hit a wrong note: perfect for solos and hooks.",
        "major pentatonic": "💡 Super singable: a lot of catchy melodies use only these 5 notes.",
        "harmonic minor": "💡 The raised 7th gives that dramatic, classical / Middle-Eastern pull.",
      };
      return reply(`🎼 **${key} ${mode}**\n${notes.map((n) => `**${n}**`).join(" – ")}${tips[mode] ? "\n" + tips[mode] : ""}`);
    }
    case "transpose": {
      const steps = opt(d, "semitones");
      const input = opt(d, "chords");
      // Usual spellings: Bb, Eb, Ab, Db majors; F#m, C#m, G#m minors; F# either way
      const MAJ = { 1: "Db", 3: "Eb", 6: "F#", 8: "Ab", 10: "Bb" };
      const MIN = { 1: "C#", 3: "Eb", 6: "F#", 8: "G#", 10: "Bb" };
      const spell = (n, minor) => { const p = (noteIndex(n) + steps + 120) % 12; return (minor ? MIN : MAJ)[p] ?? SHARP[p]; };
      const bad = [];
      const out = input.split(/(\s+|\s*[-–|,]\s*)/).map((tok) => {
        if (!tok.trim() || /^[\s\-–|,]+$/.test(tok)) return tok;
        const c = parseChord(tok);
        if (!c) { bad.push(tok); return tok; }
        const minor = /^(m|min|-)(?!aj)/.test(c.suffix) || c.suffix.startsWith("dim") || c.suffix === "ø";
        return spell(c.root, minor) + c.suffix + (c.bass ? "/" + spell(c.bass, true) : "");
      }).join("");
      const dir = steps > 0 ? `up ${steps}` : `down ${-steps}`;
      return reply(`🔀 **Transposed ${dir} semitone${Math.abs(steps) === 1 ? "" : "s"}**\n${clip(input, 400)}\n➡️ **${clip(out, 400)}**` +
        (bad.length ? `\n⚠️ Didn't recognise: ${bad.slice(0, 5).join(", ")}` : ""));
    }
    case "capo": {
      const key = opt(d, "key");
      const minor = opt(d, "scale") === "minor";
      const shapes = minor ? ["Em", "Am", "Dm", "Bm"] : ["G", "C", "D", "A", "E"];
      const k = noteIndex(key);
      const lines = shapes
        .map((s) => ({ s, fret: (k - noteIndex(s.replace("m", "")) + 12) % 12 }))
        .filter((x) => x.fret <= 7)
        .sort((a, b) => a.fret - b.fret)
        .map((x) => x.fret === 0 ? `• **No capo**: play ${x.s} shapes` : `• **Capo ${x.fret}**: play ${x.s} shapes`);
      return reply(`🎸 **${key}${minor ? " minor" : ""} on guitar**\n${lines.join("\n")}\n💡 Lower capo = fuller sound, higher capo = brighter and sparklier.`);
    }
    case "rhyme": {
      const word = clip(opt(d, "word").trim().toLowerCase(), 40);
      const ask = async (rel) => {
        const res = await fetch(`https://api.datamuse.com/words?${rel}=${encodeURIComponent(word)}&max=60&md=f`,
          { signal: AbortSignal.timeout(2000) });
        if (!res.ok) return [];
        const freq = (w) => parseFloat((w.tags || []).find((t) => t.startsWith("f:"))?.slice(2) || "0");
        // keep common words and short phrases; drop rare names and long medical terms
        return (await res.json()).filter((w) => freq(w) >= 0.3 && w.word.split(" ").length <= 2).map((w) => w.word);
      };
      let perfect = [], near = [];
      try { [perfect, near] = await Promise.all([ask("rel_rhy"), ask("rel_nry")]); } catch {}
      if (!perfect.length && !near.length) return privateReply(`No rhymes found for **${word}** (or the rhyme service is slow). Try another word!`);
      const fmt = (a, n) => a.slice(0, n).join(", ");
      return reply(`✍️ **Rhymes for "${word}"**` +
        (perfect.length ? `\n**Perfect:** ${fmt(perfect, 25)}` : "") +
        (near.length ? `\n**Near / slant:** ${fmt(near.filter((w) => !perfect.includes(w)), 15)}` : ""));
    }
    case "songtitle": {
      const titles = new Set();
      while (titles.size < 5) titles.add(pick(T_FORMS)(pick(T_ADJ), pick(T_NOUN), pick(T_PLACE)));
      return reply(`🏷️ **Song title ideas**\n${[...titles].map((t) => `• *${t}*`).join("\n")}`);
    }
    case "roulette": {
      const [genre, lo, hi] = pick(GENRES);
      const bpm = lo + Math.floor(Math.random() * (hi - lo + 1));
      const key = pick(SHARP) + (Math.random() < 0.5 ? " major" : " minor");
      return reply(`🎰 **Beat roulette!**\n🎧 Genre: **${genre}**\n⏱️ Tempo: **${bpm} BPM**\n🎹 Key: **${key}**\n🌀 Twist: **${pick(TWISTS)}**\nPost what you make in #works-in-progress!`);
    }
    case "queue":
      return handleQueue(i, env);
  }
  return privateReply("I don't know that command yet.");
}


// ---------- listening party queue (stored in Cloudflare KV) ----------
const MOD_ROLE = "1579949057726488768";
const MANAGE_MESSAGES = 1n << 13n;
const isMod = (m) => (m?.roles || []).includes(MOD_ROLE) || (BigInt(m?.permissions || "0") & MANAGE_MESSAGES) !== 0n;

async function handleQueue(i, env) {
  if (!env.QUEUE) return privateReply("The queue isn't set up yet.");
  const sub = i.data.options?.[0];
  const key = `queue:${i.guild_id}`;
  const q = JSON.parse((await env.QUEUE.get(key)) || "[]");
  const save = () => env.QUEUE.put(key, JSON.stringify(q), { expirationTtl: 60 * 60 * 24 * 14 });
  const user = i.member?.user ?? i.user;
  const line = (e, n) => `**${n}.** <@${e.id}>: ${e.link}${e.note ? ` (${e.note})` : ""}`;
  switch (sub?.name) {
    case "add": {
      if (q.length >= 50) return privateReply("The queue is full (50 tracks).");
      if (q.filter((e) => e.id === user.id).length >= 2) return privateReply("You already have 2 tracks in the queue. Let others go first!");
      const link = clip(opt(sub, "link"), 300);
      q.push({ id: user.id, link, note: clip(opt(sub, "note") || "", 100) });
      await save();
      return reply(`🎧 Added to the queue at **#${q.length}**: <@${user.id}>: ${link}`, { flags: 4 });
    }
    case "list":
      if (!q.length) return reply("📭 The queue is empty. Add a track with `/queue add`!");
      return reply(`📋 **Listening party queue** (${q.length})\n${q.slice(0, 20).map((e, n) => line(e, n + 1)).join("\n")}`, { flags: 4 });
    case "next": {
      if (!q.length) return reply("📭 The queue is empty. That's a wrap! 🎉");
      const e = q.shift();
      await save();
      const after = q[0] ? `\n⏭️ Up next: <@${q[0].id}>` : "\n🏁 That's the last one in the queue!";
      return json({ type: 4, data: { content: `▶️ **Now playing:** <@${e.id}>'s track\n${e.link}${e.note ? `\n💬 ${e.note}` : ""}${after}`,
        allowed_mentions: { users: [e.id, q[0]?.id].filter(Boolean) } } });
    }
    case "leave": {
      const before = q.length;
      const left = q.filter((e) => e.id !== user.id);
      if (left.length === before) return privateReply("You don't have any tracks in the queue.");
      q.length = 0; q.push(...left);
      await save();
      return privateReply(`Removed your track${before - left.length > 1 ? "s" : ""} from the queue.`);
    }
    case "clear":
      if (!isMod(i.member)) return privateReply("Only Mods can clear the queue.");
      await env.QUEUE.delete(key);
      return reply("🧹 The queue has been cleared.");
  }
  return privateReply("Unknown queue command.");
}

async function handleButton(i, env) {
  const [kind, roleId] = (i.data.custom_id || "").split(":");
  if (kind !== "role" || !BUTTON_ROLES[roleId]) return privateReply("That button isn't set up.");
  if (!env.DISCORD_TOKEN) return privateReply("Role buttons aren't switched on yet. Ask a Mod.");
  const has = (i.member?.roles || []).includes(roleId);
  const res = await fetch(
    `https://discord.com/api/v10/guilds/${i.guild_id}/members/${i.member.user.id}/roles/${roleId}`,
    { method: has ? "DELETE" : "PUT", headers: { Authorization: `Bot ${env.DISCORD_TOKEN}`, "X-Audit-Log-Reason": "Role button" } },
  );
  if (!res.ok) return privateReply(`Couldn't change your role (error ${res.status}). Ask a Mod.`);
  const name = BUTTON_ROLES[roleId];
  return privateReply(has ? `Removed **${name}**.` : `Added **${name}** ✅ Tap again to remove it.`);
}

export default {
  async fetch(request, env) {
    if (request.method !== "POST") return new Response("Northwest New Brunswick Music bot is running 🎶");
    const body = await request.text();
    if (!(await verify(request, body, env.DISCORD_PUBLIC_KEY))) return new Response("Bad signature", { status: 401 });
    const i = JSON.parse(body);
    if (i.type === 1) return json({ type: 1 }); // PING from Discord
    if (i.type === 2) return handleCommand(i, env);
    if (i.type === 3) return handleButton(i, env);
    return privateReply("Unsupported interaction.");
  },
};
