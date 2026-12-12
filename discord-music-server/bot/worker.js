// ----- 10-core.js -----
// NWNB Music: the Discord bot for Northwest New Brunswick Music, running as a Cloudflare Worker.
// Discord sends every slash command, button press and popup (modal) here.
//
// Settings (Cloudflare → Worker → Settings → Variables and Secrets):
//   DISCORD_PUBLIC_KEY  plain text  the app's Public Key (General Information page)
//   DISCORD_TOKEN       secret      the bot token, needed for the role buttons
//   QUEUE               KV          storage for /queue, /songtitle and /tab
//   CLASSIC_UI          plain text  optional: set to 1 to go back to the old one-box look
//   BANNERS             plain text  optional: set to 0 to hide the picture banners on top of each reply

// =====================================================================
// Server details
// =====================================================================
const GUILD = "1579945972639735902";
const ICON = `https://cdn.discordapp.com/icons/${GUILD}/e728e0cd53eb593fe198d4730210bff2.png`;
const BRAND = "Northwest New Brunswick Music";
const CH = {
  wip: "1579949085937631313", finished: "1579949084393996288", gigs: "1579951864680816901",
  lyrics: "1579949091855798366", challenges: "1579949097316655356", collabs: "1579960851761340616",
  bot: "1579960901686132756", feedback: "1579960827107221626",
  general: "1579949076332683466", intro: "1579949077586780271", roles: "1579949073958703184",
  announcements: "1579949072490696926",
};
const ch = (k) => `<#${CH[k]}>`;
const MOD_ROLE = "1579949057726488768";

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

const COLOR = { theory: 0x7c5cff, write: 0xe0607e, produce: 0xff9e5e, server: 0x3fb6d9, ok: 0x43b581, error: 0xed4245 };

// =====================================================================
// Response helpers
// =====================================================================
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

const pick = (arr) => arr[Math.floor(Math.random() * arr.length)];
const shuffle = (arr) => [...arr].sort(() => Math.random() - 0.5);
const pickN = (arr, n) => shuffle(arr).slice(0, n);
const clip = (s, n) => (s && s.length > n ? s.slice(0, n - 1) + "…" : s);
const opt = (d, name) => d.options?.find((o) => o.name === name)?.value;
const cap = (s) => s.charAt(0).toUpperCase() + s.slice(1);
const SMALL = new Set(["a", "an", "the", "of", "in", "on", "at", "to", "and", "but", "or", "for", "by", "from"]);
const titleCase = (s) =>
  s.split(/\s+/).filter(Boolean).map((w, i) => (i > 0 && SMALL.has(w.toLowerCase()) ? w.toLowerCase() : cap(w))).join(" ");

function card({ title, description, fields, color = COLOR.server, footer }) {
  const e = { title, color, footer: { text: footer ? `${footer}  •  ${BRAND}` : BRAND, icon_url: ICON } };
  if (description) e.description = clip(description, 4000);
  const f = (fields || []).filter((x) => x && x.value).map((x) => ({ ...x, value: clip(String(x.value), 1024) }));
  if (f.length) e.fields = f;
  return e;
}

// The old look (one embed). The new look is built in 15-ui.js; set CLASSIC_UI=1 to go back to this.
const sendClassic = (embed, { ephemeral = false, components, mentions, type = 4 } = {}) =>
  json({
    type,
    data: {
      embeds: [embed],
      allowed_mentions: mentions ? { users: mentions } : { parse: [] },
      flags: ephemeral ? 64 : 0,
      ...(components ? { components } : {}),
    },
  });

const oops = (text) => { UI.extraRows = null; return send(card({ title: "Hmm…", description: text, color: COLOR.error }), { ephemeral: true, type: 4 }); };

// =====================================================================
// Music theory
// =====================================================================
const SHARP = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"];
const FLAT = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"];
const SCALES = {
  major: { steps: [0, 2, 4, 5, 7, 9, 11], qual: ["", "m", "m", "", "", "m", "dim"], num: ["I", "ii", "iii", "IV", "V", "vi", "vii°"] },
  minor: { steps: [0, 2, 3, 5, 7, 8, 10], qual: ["m", "dim", "", "m", "m", "", ""], num: ["i", "ii°", "III", "iv", "v", "VI", "VII"] },
};
const FLAT_KEYS = { major: ["F", "Bb", "Eb", "Ab", "C#"], minor: ["D", "G", "C", "F", "Bb", "Eb"] };
const noteIndex = (n) => { const i = SHARP.indexOf(n); return i >= 0 ? i : FLAT.indexOf(n); };
const normNote = (n) => n.charAt(0).toUpperCase() + n.slice(1).replace("♯", "#").replace("♭", "b");

function chordsIn(key, scale) {
  const names = FLAT_KEYS[scale].includes(key) ? FLAT : SHARP;
  const root = noteIndex(key);
  const s = SCALES[scale];
  const out = s.steps.map((st, i) => ({ chord: names[(root + st) % 12] + s.qual[i], num: s.num[i] }));
  out[7] = { chord: names[(root + 7) % 12], num: "V" }; // major V in a minor key (harmonic minor)
  return out;
}

// [scale, degrees, name, moods]
const PROGRESSIONS = [
  ["major", [0, 4, 5, 3], "The pop anthem", ["happy", "uplifting", "epic"]],
  ["major", [5, 3, 0, 4], "Emotional pop", ["sad", "epic", "uplifting"]],
  ["major", [0, 5, 3, 4], "50s doo-wop", ["happy", "dreamy"]],
  ["major", [1, 4, 0], "Jazz ii–V–I (try 7th chords)", ["jazzy"]],
  ["major", [0, 3, 0, 4], "Classic rock & country", ["happy"]],
  ["major", [3, 0, 4, 5], "Uplifting, starts away from home", ["uplifting", "epic"]],
  ["major", [0, 2, 3, 4], "Walking upward", ["happy", "uplifting"]],
  ["major", [0, 3, 5, 4], "Bright and open", ["uplifting", "dreamy"]],
  ["major", [3, 4, 2, 5], "Royal Road (J-pop / anime)", ["epic", "dreamy", "sad"]],
  ["major", [0, 5, 1, 4], "Turnaround", ["jazzy", "happy"]],
  ["major", [5, 4, 3, 4], "Driving and bittersweet", ["sad", "epic"]],
  ["major", [3, 3, 0, 0], "Gospel / church ending", ["uplifting", "dreamy"]],
  ["major", [0, 0, 0, 0, 3, 3, 0, 0, 4, 3, 0, 0], "12-bar blues (play them all as 7th chords)", ["bluesy"]],
  ["minor", [0, 5, 2, 6], "Dark and epic (trap, drill, rock)", ["dark", "epic"]],
  ["minor", [0, 6, 5, 6], "Moody rock", ["dark", "sad"]],
  ["minor", [0, 3, 5, 4], "Sad and cinematic", ["sad", "dark"]],
  ["minor", [0, 3, 0, 7], "Minor blues", ["bluesy", "dark"]],
  ["minor", [5, 6, 0, 0], "Rising tension into home", ["epic", "tense"]],
  ["minor", [0, 6, 5, 7], "Andalusian cadence (flamenco)", ["tense", "dark"]],
  ["minor", [0, 3, 6, 2], "Floating minor", ["sad", "dreamy"]],
  ["minor", [0, 1, 7, 0], "Minor ii–V–i", ["tense", "jazzy"]],
  ["minor", [0, 5, 3, 7], "Dramatic harmonic minor", ["tense", "epic"]],
  ["minor", [0, 2, 6, 3], "Late-night drive", ["dreamy", "sad"]],
  ["minor", [5, 2, 6, 0], "Emotional minor pop", ["sad", "epic"]],
];
const TEMPO_FOR_MOOD = { happy: [100, 128], sad: [60, 85], dark: [65, 145], dreamy: [70, 95], epic: [85, 140], jazzy: [90, 160], bluesy: [70, 120], uplifting: [95, 128], tense: [80, 150] };

const MODES = {
  "major": [0, 2, 4, 5, 7, 9, 11], "minor": [0, 2, 3, 5, 7, 8, 10],
  "major pentatonic": [0, 2, 4, 7, 9], "minor pentatonic": [0, 3, 5, 7, 10], "blues": [0, 3, 5, 6, 7, 10],
  "dorian": [0, 2, 3, 5, 7, 9, 10], "mixolydian": [0, 2, 4, 5, 7, 9, 10], "lydian": [0, 2, 4, 6, 7, 9, 11],
  "phrygian": [0, 1, 3, 5, 7, 8, 10], "harmonic minor": [0, 2, 3, 5, 7, 8, 11],
};
const MINORISH = ["minor", "minor pentatonic", "blues", "dorian", "phrygian", "harmonic minor"];
const MODE_TIPS = {
  "blues": "The ♭5 is the \"blue note\": slide through it, don't sit on it.",
  "dorian": "Minor with a bright 6th: funky, soulful, a little hopeful.",
  "mixolydian": "Major with a ♭7: classic rock and country riffs.",
  "lydian": "The ♯4 sounds dreamy and floaty: think film scores.",
  "phrygian": "The ♭2 sounds dark and tense: metal, drill and flamenco.",
  "minor pentatonic": "Almost impossible to hit a wrong note: perfect for solos and hooks.",
  "major pentatonic": "Super singable: lots of catchy melodies use only these 5 notes.",
  "harmonic minor": "The raised 7th gives a dramatic, classical / Middle-Eastern pull.",
  "major": "Bright and stable: the home base of most pop, country and folk.",
  "minor": "Darker and more emotional: the go-to for sad songs, trap and rock.",
};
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

function parseChord(text) {
  const m = /^([A-Ga-g])([#b♯♭]?)([^/]*)(?:\/([A-Ga-g][#b♯♭]?))?$/.exec(text.trim());
  if (!m) return null;
  const root = normNote(m[1] + m[2]);
  const type = CHORD_TYPES[m[3]];
  if (noteIndex(root) < 0 || !type) return null;
  return { root, suffix: m[3], type, bass: m[4] ? normNote(m[4]) : null };
}

// =====================================================================
// Songwriting data
// =====================================================================
const THEMES = {
  love: ["the moment you realized you were in love", "a love that grew slowly over years", "loving someone you can't be with", "a tiny everyday thing your person does that you'd miss forever", "falling for your best friend", "a love letter to someone you haven't met yet"],
  heartbreak: ["the last conversation before it ended", "seeing your ex happy with someone new", "the stuff they left at your place", "a breakup where nobody was the bad guy", "pretending you're fine at a party", "the song that still reminds you of them"],
  friendship: ["a friend who's always been there", "a friend group that slowly drifted apart", "a road trip with your best friends", "making up after a big fight", "inside jokes nobody else gets", "a friend who moved away"],
  family: ["a lesson a grandparent taught you", "your parents when they were your age", "the kitchen table at home", "a sibling rivalry", "a family tradition", "something you never got to say to someone in your family"],
  home: ["your hometown through the eyes of someone leaving it", "the house you grew up in", "the one road in and out of town", "coming home after a long time away", "what your town sounds like at night", "the local spot everyone ends up at"],
  leaving: ["packing everything you own into one car", "the last night before you move away", "outgrowing a place you love", "a goodbye at a bus station or airport", "starting over somewhere no one knows you", "the version of you that stayed behind"],
  nature: ["the river in spring when the ice breaks", "a forest after a storm", "the first snow of the year", "a sunset that made you stop everything", "the northern lights", "a lake at 5 am"],
  road: ["a long drive with no destination", "the highway at night with the radio on", "a gas station in the middle of nowhere", "getting lost on a back road", "the view from the passenger seat", "a road sign you've passed a thousand times"],
  party: ["the best night of the summer", "a kitchen party that went until sunrise", "the moment the whole room sang along", "sneaking out to a party", "the drive home after a great night", "a bonfire with friends"],
  growing_up: ["the moment you realized you weren't a kid anymore", "your first job", "a teacher who changed your life", "your bedroom at 15", "the last day of school", "something you believed as a kid that turned out wrong"],
  nostalgia: ["an old photo you found", "a song that takes you straight back", "a summer you'll never get back", "a place that doesn't exist anymore", "the smell of somewhere from your childhood", "an old phone full of messages"],
  hope: ["the morning after the worst night", "a small win nobody else noticed", "believing in someone when they can't", "the first warm day after winter", "starting again from zero", "a promise to your future self"],
  loss: ["someone's empty chair", "a voicemail you can't delete", "what you'd say with five more minutes", "losing a pet", "the way grief comes in waves", "keeping someone's memory alive"],
  confidence: ["walking into a room like you own it", "proving everyone wrong", "loving the parts of yourself you used to hide", "the day you stopped caring what people think", "a hype song for your future self", "being proud of how far you've come"],
  rebellion: ["breaking a rule that deserved to be broken", "a small town that wants you to stay the same", "standing up to someone powerful", "doing the thing everyone said you couldn't", "staying out way past curfew", "something you care about enough to protest"],
  small_town: ["everybody knowing your business", "the one bar or café in town", "Friday night with nothing to do", "the town legend everybody talks about", "the mill, the farm or the family business", "a small town in the middle of winter"],
  dreams: ["the dream you're scared to say out loud", "practising alone in your room", "seeing your name on a poster", "the people who doubted you", "working a job you hate to fund your dream", "the first time someone paid to hear you play"],
  winter: ["a snowstorm that shut the whole town down", "skating on a frozen river", "the cold making everything quiet", "a winter that felt like it would never end", "hockey, snowmobiles and frozen hands", "the holidays when someone's missing"],
  summer: ["the last week of summer", "a swimming spot only locals know", "summer jobs and sunburns", "fireworks over the water", "driving with the windows down", "a summer romance"],
  mind: ["anxiety, told as a story", "a good day after a lot of bad ones", "talking yourself through a hard night", "the mask you wear in public", "finally asking for help", "learning to be gentle with yourself"],
};
const THEME_LABELS = {
  love: "Love", heartbreak: "Heartbreak", friendship: "Friendship", family: "Family", home: "Home & hometown",
  leaving: "Leaving / moving on", nature: "Nature", road: "The road", party: "Party & good times", growing_up: "Growing up",
  nostalgia: "Nostalgia", hope: "Hope", loss: "Loss & grief", confidence: "Confidence", rebellion: "Rebellion",
  small_town: "Small-town life", dreams: "Dreams & ambition", winter: "Winter", summer: "Summer", mind: "Mental health",
};
const MOODS = {
  happy: "upbeat and joyful", sad: "sad and heavy", angry: "angry and raw", nostalgic: "bittersweet and nostalgic",
  hopeful: "hopeful and uplifting", dark: "dark and mysterious", romantic: "warm and romantic", chill: "laid-back and chill",
  hype: "loud, confident and hype", funny: "funny and playful",
};
const PERSPECTIVES = {
  first: "First person (\"I\"), like a page from your diary.",
  second: "Sung to someone (\"you\"), like a letter.",
  third: "A story about someone else (\"she / he / they\").",
  duet: "A duet: two people, two sides of the same story.",
  object: "From the point of view of an object or place in the story.",
};
const WRITING_TWISTS = [
  "Don't use the words \"love\" or \"heart\".", "Every line of the chorus starts with the same word.",
  "Name a real place and a specific time of day.", "Use at least three of the five senses.",
  "The chorus is only 4 words long.", "Finish the first draft in under 30 minutes.",
  "End the song with its first line.", "No rhymes allowed in the verses.",
  "Ask a question you never answer.", "Use one colour as a recurring image.",
  "Include a line of real dialogue: something someone actually said.", "The bridge changes the meaning of the chorus.",
];
const LANG_LINES = {
  en: null,
  fr: "Écris les paroles en français.",
  bi: "Mix French and English, the way people actually talk around here.",
};

// [type, difficulty, text]
const CHALLENGES = [
  ["production", "easy", "Make an 8-bar loop using only the stock sounds in your app."],
  ["production", "easy", "Recreate the drum pattern of a song you love."],
  ["production", "easy", "Make a beat at exactly 90 BPM using only 3 sounds."],
  ["production", "medium", "**One Sample, One Song**: build a full track from a single recorded sound."],
  ["production", "medium", "Make a track with groove and energy but **zero drums**."],
  ["production", "medium", "Make a lo-fi beat using only **kitchen sounds**."],
  ["production", "medium", "Flip a public-domain folk or fiddle tune into a modern beat."],
  ["production", "hard", "Make a complete track (intro, verse, chorus, bridge, outro) in **2 hours**."],
  ["production", "hard", "Make two versions of the same song: one at **70 BPM** and one at **170 BPM**."],
  ["production", "hard", "Mix a track so it sounds great on a **phone speaker and in a car**."],
  ["production", "hard", "Make a track where **every sound is your own voice**."],
  ["songwriting", "easy", "Write a 4-line chorus about today's weather."],
  ["songwriting", "easy", "Write new lyrics to a melody you already know."],
  ["songwriting", "easy", "Write a verse using only **one-syllable words**."],
  ["songwriting", "medium", "Write a full song (lyrics + melody) in **30 minutes** and post a voice memo."],
  ["songwriting", "medium", "Write a song where the title is the **last line**, not the first."],
  ["songwriting", "medium", "Write a verse that switches between **French and English**."],
  ["songwriting", "medium", "Write a song using only **three chords**."],
  ["songwriting", "hard", "Write a song where **every verse is a different person's point of view**."],
  ["songwriting", "hard", "Write a song with a **key change that means something** in the story."],
  ["songwriting", "hard", "Write a song in a genre you've **never tried**."],
  ["songwriting", "hard", "Write a song in **3/4 or 6/8 time** (a waltz feel)."],
  ["performance", "easy", "Record yourself playing or singing 30 seconds of a song you love."],
  ["performance", "easy", "Hum one new melody into your voice memos every day for a week."],
  ["performance", "medium", "Record a **one-take live version** of one of your songs: no edits!"],
  ["performance", "medium", "Do a stripped-down acoustic version of a song from #finished-tracks."],
  ["performance", "hard", "Play a song at an **open mic** and tell us how it went."],
  ["performance", "hard", "Perform a cover in a **totally different style** (e.g. a rap song as folk)."],
  ["collab", "easy", "Pair up with someone and **swap one sound each** to use in a beat."],
  ["collab", "medium", "**Collab chain**: start an 8-bar loop and pass it on for someone to add a part."],
  ["collab", "medium", "Find a vocalist or producer in #collabs and **finish one song together**."],
  ["collab", "hard", "Remix another member's track (**ask permission first!**)."],
  ["collab", "hard", "Write and record a song with **3+ people in one week**."],
];
const DIFF_BADGE = { easy: "🟢 Easy", medium: "🟡 Medium", hard: "🔴 Hard" };
const TYPE_BADGE = { production: "🎛️ Production", songwriting: "✍️ Songwriting", performance: "🎤 Performance", collab: "🤝 Collab" };

const GENRES = {
  "lo-fi hip hop": [70, 90], "trap": [130, 150], "house": [120, 128], "drum & bass": [170, 176],
  "boom bap": [85, 95], "pop": [100, 120], "country": [90, 120], "indie folk": [80, 110],
  "R&B": [65, 90], "reggaeton": [90, 100], "synthwave": [80, 118], "rock": [110, 140],
  "drill": [140, 145], "afrobeats": [100, 115], "ambient": [60, 90], "punk": [160, 200],
  "fiddle folk": [100, 130], "funk": [95, 115], "emo": [120, 160], "jazz": [100, 180],
};
const MINOR_LEANING = ["trap", "drill", "lo-fi hip hop", "synthwave", "R&B", "emo", "drum & bass", "ambient"];
const BEAT_TWISTS = [
  "use one sound you recorded outside", "no more than 4 tracks", "include a key change",
  "finish it in 30 minutes", "build it around a vocal chop", "include a fiddle or an acoustic guitar",
  "free plugins only", "start with the chorus", "no hi-hats allowed", "use your phone's voice memos for one part",
  "make the bass the lead", "add a 4-bar silence somewhere", "every section must be exactly 8 bars",
  "use an odd time signature for one section", "sample something from your kitchen", "no reverb allowed",
];

const HELP_SECTIONS = [
  { name: "🎹 Theory & production", value: "`/chords` every chord in a key\n`/chord` the notes in a chord (Am7, D/F#)\n`/scale` notes in a scale or mode\n`/progression` progressions by mood\n`/transpose` move chords up or down\n`/capo` easy guitar shapes for any key\n`/bpm` delay times & note lengths" },
  { name: "✍️ Songwriting", value: "`/prompt` prompts by theme, mood & more\n`/rhyme` rhymes, near rhymes, synonyms\n`/songtitle` title ideas built from your song\n`/challenge` challenges by type & difficulty\n`/roulette` random beat or song recipe" },
  { name: "🎸 Guitar tabs", value: "`/tab make` turn notes or a text tab into a real tab picture\n`/tab search` find tabs · `/tab view` · `/tab library`\n`/tab help` how to write them" },
  { name: "📍 Server", value: "`/gig` post a show card\n`/queue` listening party queue: `add` · `list` · `next` · `leave` · `clear`\n`/help` this list" },
];

// =====================================================================
// Word data (datamuse.com: free, no key)
// =====================================================================
async function datamuse(params, ms = 2200) {
  try {
    const res = await fetch(`https://api.datamuse.com/words?${new URLSearchParams(params)}`, { signal: AbortSignal.timeout(ms) });
    return res.ok ? await res.json() : [];
  } catch {
    return [];
  }
}
const freq = (w) => parseFloat((w.tags || []).find((t) => t.startsWith("f:"))?.slice(2) || "0");
const isPOS = (w, p) => (w.tags || []).includes(p);

// =====================================================================
// Song title generator
// =====================================================================
const STOP = new Set(("a an the and or but so to of in on at for with from by about as is are was were be been being am i me my mine you your yours " +
  "he him his she her hers it its we us our they them their this that these those there here what when where who why how not no yes do does did " +
  "done have has had just very really still all any some more most much many one two get got go going gonna wanna can can't cant dont don't im i'm " +
  "it's into out up down over under again then than too also like feel feeling song songs about want wanted make made know thing things way lot " +
  "even ever every never always time would could should will won't wont let lets let's yeah oh ooh baby gotta ill i'll youre you're " +
  "le la les un une des de du et ou mais je tu il elle on nous vous ils elles mon ma mes ton ta tes son sa ses ce cette ces que qui dans sur " +
  "avec pour pas plus est suis es sont était au aux en y ça ca pis " +
  "after before until while because around through without nothing something everyone everything someone anyone anything " +
  "you'd i'd he'd she'd we'd they'd i've you've we've it'd that's there's what's said says told say").split(" "));
const NO_ARTICLE = new Set(["home", "tonight", "today", "tomorrow", "yesterday", "midnight", "summer", "winter", "spring", "fall", "autumn"]);
const MOOD_ADJ = {
  sad: ["Hollow", "Fading", "Blue", "Empty", "Quiet", "Grey", "Broken", "Lonely"],
  happy: ["Golden", "Bright", "Sunny", "Easy", "Sweet", "Shining"],
  nostalgic: ["Old", "Faded", "Paper", "Polaroid", "Last", "Yesterday's"],
  dark: ["Black", "Midnight", "Cold", "Haunted", "Shadow", "Hollow"],
  hype: ["Loud", "Electric", "Wild", "Unstoppable", "Neon", "Fearless"],
  dreamy: ["Velvet", "Silver", "Floating", "Starlit", "Hazy", "Slow"],
  romantic: ["Tender", "Crimson", "Velvet", "Sweet", "Endless"],
  angry: ["Burning", "Reckless", "Bitter", "Savage", "Restless"],
  chill: ["Easy", "Slow", "Lazy", "Mellow", "Sunday"],
  hopeful: ["New", "Rising", "Brighter", "First", "Golden"],
  any: ["Midnight", "Golden", "Northern", "Quiet", "Last", "Wild", "Silver", "Slow"],
};
const MOOD_MATCH = [
  [/sad|heartbr|melanch|lonel|cry|depress|grief|blue/, "sad"], [/happy|joy|upbeat|fun|summer|bright/, "happy"],
  [/nostalg|bittersweet|memor|old|remember/, "nostalgic"], [/dark|eerie|haunt|creep|gloom/, "dark"],
  [/hype|energ|party|loud|confiden|banger/, "hype"], [/dream|ethereal|float|hazy|ambient/, "dreamy"],
  [/love|romant|tender|crush/, "romantic"], [/angr|rage|mad|furious|aggress/, "angry"],
  [/chill|calm|relax|lo-?fi|mellow|smooth/, "chill"], [/hope|uplift|inspir|optimis/, "hopeful"],
];
const PLACES = ["the Saint John", "Madawaska", "Route 2", "Grand Falls", "Edmundston", "the Valley"];
// Templates that read well with any noun, singular or plural
const T_POETIC = [
  (k) => `Somewhere Past the ${k}`, (k) => `${k} in the Rearview`, (k) => `Before the ${k}`, (k) => `${k} at Midnight`,
  (k) => `Chasing the ${k}`, (k) => `Ghosts of the ${k}`, (k) => `Letters to the ${k}`, (k) => `Nothing but the ${k}`,
  (k) => `All the Way to the ${k}`, (k) => `Beyond the ${k}`, (k) => `The ${k} and Me`, (k) => `The ${k} Between Us`,
];
const T_HOOK = [
  (k) => `Take Me Back to the ${k}`, (k) => `I Still Think About the ${k}`, (k) => `If the ${k} Could Talk`,
  (k) => `Stay Till the ${k}`, (k) => `Meet Me at the ${k}`, (k) => `Tell Me About the ${k}`, (k) => `Waiting on the ${k}`,
];
const T_PLACE = [
  (p) => `${p} in the Rearview`, (p) => `Somewhere Past ${p}`, (p) => `Leaving ${p}`, (p) => `${p} at Midnight`,
  (p) => `Back to ${p}`, (p) => `Last Night in ${p}`, (p) => `Postcards from ${p}`,
];
const T_GERUND = [(g) => `Still ${g}`, (g) => `Keep ${g}`, (g) => `${g} Home`, (g) => `Done ${g}`];
const POETIC_ADJ = new Set(("bright dim golden silver blue yellow white black red wild quiet cold warm deep wide mighty blinding broken empty " +
  "endless frozen burning lonely gentle restless faded hollow distant dark sweet bitter tired slow little last first old young open long " +
  "lost northern electric neon velvet paper crooked dusty muddy shining falling rising sleeping silent heavy tender fragile reckless sacred " +
  "secret hidden haunted holy fading flickering pale grey gray green stormy rusty sleepless").split(" "));
const FALLBACK_NOUNS = ["River", "Lights", "Road", "Fire", "Echoes", "Highway", "Stars"];

function readModal(i) {
  return readModalAny(i); // see 15-ui.js
}

async function makeTitles(s) {
  // 1. Score the user's words: favourite words > what it's about > lyrics
  const score = new Map();
  const add = (text, w) => {
    for (const word of (text || "").toLowerCase().match(/[a-zà-ÿ']+/g) || []) {
      if (word.length < 3 || STOP.has(word)) continue;
      score.set(word, (score.get(word) || 0) + w);
    }
  };
  add(s.words, 4); add(s.about, 2); add(s.lyrics, 1);
  // Words that only describe the vibe ("a hype song") aren't the subject
  for (const w of `${s.mood} ${s.genre}`.toLowerCase().match(/[a-zà-ÿ']+/g) || []) score.delete(w);
  const top = [...score.entries()].sort((a, b) => b[1] - a[1]).map(([w]) => w).slice(0, 8);
  const moodKey = MOOD_MATCH.find(([re]) => re.test((s.mood || "").toLowerCase()))?.[1] || "any";

  // 2. Word types for each word (noun / adjective / place), in parallel
  const info = await Promise.all(top.map((w) => datamuse({ sp: w, md: "pf", max: 1 })));
  const nouns = [], places = [], gerunds = [], adjs = [];
  top.forEach((w, n) => {
    const tags = info[n][0]?.word === w ? info[n][0].tags || [] : [];
    const word = cap(w);
    if (tags.includes("prop") || NO_ARTICLE.has(w)) places.push(word);
    else if (w.endsWith("ing") && w.length > 5) gerunds.push(word);
    else if (POETIC_ADJ.has(w) || (tags.find((t) => ["n", "v", "adj", "adv"].includes(t)) === "adj")) adjs.push(word);
    else if (tags.includes("n")) nouns.push(word);
  });

  // 3. Poetic adjectives that are actually used with the user's top nouns (e.g. "blinding headlights")
  const described = await Promise.all(nouns.slice(0, 2).map((nn) => datamuse({ rel_jjb: nn.toLowerCase(), md: "f", max: 60 })));
  const pairs = [];
  described.forEach((list, idx) => list.filter((w) => POETIC_ADJ.has(w.word)).slice(0, 4)
    .forEach((w) => pairs.push(`${cap(w.word)} ${nouns[idx]}`)));

  // 4. Natural word pairs straight from the text ("summer nights", "river road")
  const bigrams = [];
  for (const chunk of `${s.words}\n${s.about}\n${s.lyrics}`.split(/[\n,.;:!?()]+/)) {
    const ws = chunk.toLowerCase().match(/[a-zà-ÿ']+/g) || [];
    for (let k = 0; k + 1 < ws.length; k++) {
      if (!STOP.has(ws[k]) && !STOP.has(ws[k + 1]) && ws[k].length > 2 && ws[k + 1].length > 2) bigrams.push(titleCase(`${ws[k]} ${ws[k + 1]}`));
    }
  }

  // 5. Hooks from the lyrics: repeated short lines first, then the ends of long lines
  const hooks = [];
  if (s.lyrics) {
    const lines = s.lyrics.split(/\n|[.!?]/).map((l) => l.replace(/[^\p{L}\p{N}' ]/gu, "").trim()).filter(Boolean);
    const count = new Map();
    lines.forEach((l) => count.set(l.toLowerCase(), (count.get(l.toLowerCase()) || 0) + 1));
    const uniq = [...new Map(lines.map((l) => [l.toLowerCase(), l])).values()];
    uniq.sort((a, b) => count.get(b.toLowerCase()) - count.get(a.toLowerCase()));
    for (const l of uniq) {
      const words = l.split(/\s+/);
      if (words.length >= 2 && words.length <= 6) hooks.push(titleCase(l));
      else if (words.length > 6) {
        let tail = words.slice(-4);
        if (["and", "but", "so", "the", "a", "i", "you"].includes(tail[0].toLowerCase())) tail = tail.slice(1);
        if (tail.some((w) => !STOP.has(w.toLowerCase()))) hooks.push(titleCase(tail.join(" ")));
      }
    }
  }

  // 6. Build each section without repeats
  const nn = nouns.length ? nouns : FALLBACK_NOUNS.slice(0, 4);
  const adjPool = [...adjs, ...MOOD_ADJ[moodKey]];
  const seen = new Set();
  const take = (arr, n, keepOrder = false) => {
    const out = [];
    for (const t of keepOrder ? arr : shuffle(arr)) {
      const k = t.toLowerCase();
      if (!seen.has(k) && t.length <= 60) { seen.add(k); out.push(t); }
      if (out.length >= n) break;
    }
    return out;
  };
  const short = [...nn.slice(0, 3), ...places, ...bigrams, ...pairs, ...nn.slice(0, 3).flatMap((k) => adjPool.slice(0, 5).map((a) => `${a} ${k}`))];
  const poetic = [...nn.slice(0, 4).flatMap((k) => T_POETIC.map((f) => f(k))), ...places.flatMap((p) => T_PLACE.map((f) => f(p)))];
  const hookish = [...nn.slice(0, 3).flatMap((k) => T_HOOK.map((f) => f(k))), ...gerunds.flatMap((g) => T_GERUND.map((f) => f(g)))];
  const MONTHS = /^(january|february|march|april|may|june|july|august|september|october|november|december|home|tonight|today|tomorrow|yesterday|midnight|summer|winter|spring|fall|autumn)$/i;
  const realPlaces = places.filter((p) => !MONTHS.test(p));
  const local = realPlaces.length
    ? realPlaces.flatMap((p) => T_PLACE.map((f) => f(p)))
    : nn.slice(0, 2).flatMap((k) => [`${k} on ${pick(PLACES)}`, `Madawaska ${pick(["Nights", "Skies", "Blue", "Summer", "Winter"])}`]);

  return [
    hooks.length && { name: "🎤 From your lyrics", list: take(hooks, 3, true) },
    { name: "⚡ Short & punchy", list: take(short, 4) },
    { name: "🌙 Poetic", list: take(poetic, 3) },
    { name: "💬 Hook-style", list: take(hookish, 2) },
    { name: "📍 Local flavour", list: take(local, 1) },
  ].filter((x) => x && x.list.length);
}

function songtitleModal(prefill, customId) {
  const field = (id, label, style, required, max, placeholder) => ({
    type: 1,
    components: [{ type: 4, custom_id: id, label, style, required, max_length: max, placeholder, ...(prefill[id] ? { value: prefill[id] } : {}) }],
  });
  return {
    custom_id: customId,
    title: "Song title ideas",
    components: [
      field("about", "What's your song about?", 2, true, 400, "e.g. driving home after a breakup, missing summer nights by the river"),
      field("lyrics", "Lyrics so far (optional)", 2, false, 1500, "Paste a verse or your chorus. Repeated lines make great titles!"),
      field("mood", "Mood / vibe (optional)", 1, false, 60, "bittersweet, hype, dreamy, dark…"),
      field("genre", "Genre (optional)", 1, false, 40, "indie folk, trap, country, pop punk…"),
      field("words", "Words or images you want in it (optional)", 1, false, 100, "river, headlights, December…"),
    ],
  };
}

async function songtitleResult(s, id, ephemeral, type) {
  const sections = await makeTitles(s);
  const meta = [s.mood && `**Mood:** ${s.mood}`, s.genre && `**Genre:** ${s.genre}`].filter(Boolean).join("  ·  ");
  return send(card({
    title: "🏷️ Title ideas for your song",
    description: `> ${clip(s.about, 200).replace(/\n/g, " ")}${meta ? `\n${meta}` : ""}`,
    color: COLOR.write,
    fields: [
      ...sections.map((x) => ({ name: x.name, value: x.list.map((t) => `• *${t}*`).join("\n") })),
      { name: "💡 Tip", value: "The best title is usually the line people sing back. Try your favourite at the start or end of a chorus line." },
    ],
    footer: "/songtitle",
  }), {
    ephemeral,
    type,
    components: [{ type: 1, components: [
      { type: 2, style: 1, label: "More ideas", emoji: { name: "🔄" }, custom_id: `st_more:${id}:${ephemeral ? 1 : 0}` },
      { type: 2, style: 2, label: "Edit details", emoji: { name: "✏️" }, custom_id: `st_edit:${id}:${ephemeral ? 1 : 0}` },
    ] }],
  });
}

// =====================================================================
// Slash commands
// =====================================================================
async function handleCommand(i, env, ctx = {}) {
  const d = i.data;
  if (!ctx.reroll) await rerollSetup(i, env);
  switch (d.name) {
    case "help":
      return send(card({
        title: "🎶 NWNB Music bot",
        description: `Every command at a glance. Most have extra options: type the command and the options pop up.\nUse them in ${ch("bot")} to keep the other channels tidy.`,
        fields: HELP_SECTIONS, footer: "/help",
      }), { ephemeral: true });

    // ---------- theory & production ----------
    case "chords": {
      const key = opt(d, "key");
      const scale = opt(d, "scale") || "major";
      return send(card({
        title: `🎹 Chords in ${key} ${scale}`,
        description: chordsIn(key, scale).slice(0, 7).map((c) => `\`${c.num.padEnd(4)}\` **${c.chord}**`).join("\n"),
        fields: [{ name: "💡 Tip", value: scale === "minor"
          ? "In minor keys the v chord is often played major (V) for a stronger pull home. Try `/progression` for ideas."
          : "The I, IV, V and vi chords alone can carry a whole song. Try `/progression` for ideas." }],
        color: COLOR.theory, footer: "/chords",
      }));
    }
    case "progression": {
      const key = opt(d, "key") || pick(["C", "G", "D", "A", "E", "F"]);
      const wantScale = opt(d, "scale") || "any";
      const mood = opt(d, "mood") || "any";
      const n = opt(d, "count") || 1;
      let pool = PROGRESSIONS.filter((p) => (wantScale === "any" || p[0] === wantScale) && (mood === "any" || p[3].includes(mood)));
      if (!pool.length) pool = PROGRESSIONS.filter((p) => wantScale === "any" || p[0] === wantScale);
      const fields = pickN(pool, n).map(([scale, deg, name, moods]) => {
        const chords = chordsIn(key, scale);
        const [lo, hi] = TEMPO_FOR_MOOD[mood] || TEMPO_FOR_MOOD[moods[0]] || [80, 120];
        const bpm = lo + Math.floor(Math.random() * (hi - lo + 1));
        return {
          name,
          value: `**${deg.map((x) => chords[x].chord).join("  –  ")}**\n\`${deg.map((x) => chords[x].num).join(" – ")}\` · ${key} ${scale} · try ~${bpm} BPM · *${moods.join(", ")}*`,
        };
      });
      return send(card({ title: `🎼 Chord progression${n > 1 ? "s" : ""}${mood !== "any" ? ` · ${mood}` : ""}`, fields, color: COLOR.theory, footer: "/progression" }));
    }
    case "chord": {
      const c = parseChord(opt(d, "name"));
      if (!c) return oops("I couldn't read that chord. Try something like `C`, `Am7`, `F#m`, `Bbmaj7`, `Dsus4` or `G/B`.");
      const names = c.root.includes("b") || c.root === "F" ? FLAT : SHARP;
      const r = noteIndex(c.root);
      const full = `${c.root}${c.suffix}${c.bass ? "/" + c.bass : ""}`;
      const shape = !c.bass && chordShape(`${c.root}${c.suffix}`);
      let pic = null;
      if (shape) try { pic = await renderChordDiagram(full, shape); } catch (err) { console.log("chord picture", err?.stack || err); }
      return send(card({
        title: `🎹 ${c.root}${c.suffix}${c.bass ? "/" + c.bass : ""}`,
        description: `*${cap(c.type[1])} chord*`,
        fields: [
          { name: "Notes", value: c.type[0].map((iv) => `**${names[(r + iv) % 12]}** (${INTERVAL_NAMES[iv]})`).join("\n"), inline: true },
          c.bass && { name: "Bass note", value: `**${c.bass}**`, inline: true },
          shape && { name: "🎸 Guitar shape", value: `\`${shape.map((f) => (f === null ? "x" : f)).join(f10(shape) ? "." : "")}\` (low E to high e)` },
        ],
        color: COLOR.theory, footer: "/chord",
      }), pic ? { files: [{ name: "chord.png", data: pic }], thumb: "attachment://chord.png" } : {});
    }
    case "scale": {
      const key = opt(d, "key");
      const mode = opt(d, "mode") || "major";
      const flats = FLAT_KEYS[MINORISH.includes(mode) ? "minor" : "major"].includes(key) || key.includes("b");
      const names = flats ? FLAT : SHARP;
      const r = noteIndex(key);
      return send(card({
        title: `🎼 ${key} ${mode}`,
        description: `## ${MODES[mode].map((iv) => names[(r + iv) % 12]).join("  ·  ")}`,
        fields: [{ name: "💡 How it sounds", value: MODE_TIPS[mode] }],
        color: COLOR.theory, footer: "/scale",
      }));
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
      return send(card({
        title: `🔀 Transposed ${steps > 0 ? "up" : "down"} ${Math.abs(steps)} semitone${Math.abs(steps) === 1 ? "" : "s"}`,
        fields: [
          { name: "Before", value: `\`${clip(input, 300)}\`` },
          { name: "After", value: `**${clip(out, 300)}**` },
          bad.length && { name: "⚠️ Didn't recognise", value: bad.slice(0, 5).join(", ") },
        ],
        color: COLOR.theory, footer: "/transpose",
      }));
    }
    case "capo": {
      const key = opt(d, "key");
      const minor = opt(d, "scale") === "minor";
      const shapes = minor ? ["Em", "Am", "Dm", "Bm"] : ["G", "C", "D", "A", "E"];
      const k = noteIndex(key);
      const lines = shapes
        .map((s) => ({ s, fret: (k - noteIndex(s.replace("m", "")) + 12) % 12 }))
        .filter((x) => x.fret <= 7).sort((a, b) => a.fret - b.fret)
        .map((x) => x.fret === 0 ? `**No capo** → play **${x.s}** shapes` : `**Capo ${x.fret}** → play **${x.s}** shapes`);
      return send(card({
        title: `🎸 ${key}${minor ? " minor" : ""} on guitar`,
        description: lines.join("\n"),
        fields: [{ name: "💡 Tip", value: "Lower capo = fuller and warmer. Higher capo = brighter. Two guitars using different capo shapes sound huge together." }],
        color: COLOR.produce, footer: "/capo",
      }));
    }
    case "bpm": {
      const bpm = opt(d, "bpm");
      const q = 60000 / bpm;
      const row = (label, mult) => `\`${label.padEnd(5)}\` ${(q * mult).toFixed(1)} ms  ·  dotted ${(q * mult * 1.5).toFixed(1)}  ·  triplet ${(q * mult * 2 / 3).toFixed(1)}`;
      return send(card({
        title: `⏱️ ${bpm} BPM`,
        description: [row("1/1", 4), row("1/2", 2), row("1/4", 1), row("1/8", 0.5), row("1/16", 0.25)].join("\n"),
        fields: [
          { name: "LFO at 1/4", value: `${(bpm / 60).toFixed(2)} Hz`, inline: true },
          { name: "4 bars of 4/4", value: `${((q * 16) / 1000).toFixed(2)} s`, inline: true },
          { name: "Reverb pre-delay", value: `≈ ${(q / 16).toFixed(1)} ms`, inline: true },
          { name: "💡 Tip", value: "A 1/8 dotted delay gives that classic bouncing echo." },
        ],
        color: COLOR.produce, footer: "/bpm",
      }));
    }

    // ---------- songwriting ----------
    case "prompt": {
      const themeKey = opt(d, "theme") || pick(Object.keys(THEMES));
      const n = opt(d, "count") || 1;
      const moodKey = opt(d, "mood");
      const persp = opt(d, "perspective");
      const genre = opt(d, "genre");
      const lang = opt(d, "language") || "en";
      const twist = opt(d, "twist") ? pick(WRITING_TWISTS) : null;
      return send(card({
        title: `✍️ Songwriting prompt${n > 1 ? "s" : ""} · ${THEME_LABELS[themeKey]}`,
        description: pickN(THEMES[themeKey], n).map((s, k) => `${n > 1 ? `**${k + 1}.** ` : ""}Write about **${s}**.`).join("\n"),
        fields: [
          moodKey && { name: "🎭 Mood", value: cap(MOODS[moodKey]), inline: true },
          genre && { name: "🎧 Genre", value: clip(genre, 40), inline: true },
          persp && { name: "👁️ Point of view", value: PERSPECTIVES[persp] },
          twist && { name: "🌀 Twist", value: twist },
          LANG_LINES[lang] && { name: "🗣️ Language", value: LANG_LINES[lang] },
          { name: "📤 Share it", value: `Post your lyrics in ${ch("lyrics")} or a demo in ${ch("wip")}.` },
        ],
        color: COLOR.write, footer: "/prompt",
      }));
    }
    case "rhyme": {
      const word = clip(opt(d, "word").trim().toLowerCase(), 40);
      const type = opt(d, "type") || "both";
      const syll = opt(d, "syllables");
      const starts = (opt(d, "starts_with") || "").toLowerCase().replace(/[^a-z]/g, "").slice(0, 3);
      const topic = opt(d, "topic");
      const max = opt(d, "amount") || 30;
      const REL = { perfect: "rel_rhy", near: "rel_nry", soundslike: "sl", related: "rel_trg", synonyms: "ml" };
      const LABEL = { perfect: "Perfect rhymes", near: "Near / slant rhymes", soundslike: "Sounds like", related: "Related words", synonyms: "Similar meaning" };
      const kinds = type === "both" ? ["perfect", "near"] : [type];
      const results = await Promise.all(kinds.map((k) => datamuse({
        [REL[k]]: word, md: "fs", max: 300, ...(starts ? { sp: `${starts}*` } : {}), ...(topic ? { topics: clip(topic, 30) } : {}),
      })));
      const seen = new Set([word]);
      const fields = [];
      kinds.forEach((k, idx) => {
        let words = results[idx].filter((w) => w.word.split(" ").length <= 2 && !seen.has(w.word));
        const common = words.filter((w) => freq(w) >= 0.3);
        if (common.length >= 5) words = common;
        if (syll) words = words.filter((w) => w.numSyllables === syll);
        words = words.slice(0, max);
        words.forEach((w) => seen.add(w.word));
        if (!words.length) return;
        if (k === "perfect" || k === "near") {
          const groups = {};
          for (const w of words) (groups[w.numSyllables || 1] ||= []).push(w.word);
          for (const n of Object.keys(groups).sort((a, b) => a - b)) {
            fields.push({ name: `${LABEL[k]} · ${n} syllable${n === "1" ? "" : "s"}`, value: groups[n].join(", ") });
          }
        } else {
          fields.push({ name: LABEL[k], value: words.map((w) => w.word).join(", ") });
        }
      });
      if (!fields.length) return oops(`No results for **${word}** with those options. Try another word, a different type, or fewer filters.`);
      const filters = [syll && `${syll} syllable${syll === 1 ? "" : "s"}`, starts && `starts with "${starts}"`, topic && `topic: ${topic}`].filter(Boolean);
      const heading = type === "related" ? "Words related to" : type === "synonyms" ? "Words like" : type === "soundslike" ? "Sounds like" : "Rhymes for";
      return send(card({
        title: `✍️ ${heading} "${word}"`,
        description: filters.length ? `*${filters.join(" · ")}*` : null,
        fields: fields.slice(0, 10), color: COLOR.write, footer: "/rhyme",
      }));
    }
    case "songtitle":
      return json({ type: 9, data: songtitleModal({}, `st_modal:${(opt(d, "private") ?? true) ? 1 : 0}`) });
    case "challenge": {
      const type = opt(d, "type") || "any";
      const diff = opt(d, "difficulty") || "any";
      const time = opt(d, "time");
      let pool = CHALLENGES.filter((c) => (type === "any" || c[0] === type) && (diff === "any" || c[1] === diff));
      if (!pool.length) pool = CHALLENGES;
      const [t, df, text] = pick(pool);
      return send(card({
        title: "🏆 Your challenge",
        description: `### ${text}`,
        fields: [
          { name: "Type", value: TYPE_BADGE[t], inline: true },
          { name: "Difficulty", value: DIFF_BADGE[df], inline: true },
          time && { name: "⏳ Time limit", value: time, inline: true },
          { name: "📤 Share it", value: `Post the result in ${ch("wip")} or ${ch("finished")}.` },
        ],
        color: COLOR.write, footer: "/challenge",
      }));
    }
    case "roulette": {
      const genre = opt(d, "genre") || pick(Object.keys(GENRES));
      const mode = opt(d, "mode") || "beat";
      const twists = opt(d, "twists") ?? 1;
      const [lo, hi] = GENRES[genre];
      const bpm = lo + Math.floor(Math.random() * (hi - lo + 1));
      const scale = MINOR_LEANING.includes(genre) ? (Math.random() < 0.8 ? "minor" : "major") : (Math.random() < 0.6 ? "major" : "minor");
      const key = pick(["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]);
      const [, deg, pname] = pick(PROGRESSIONS.filter((p) => p[0] === scale && p[1].length <= 4));
      const chords = chordsIn(key, scale);
      const themeKey = pick(Object.keys(THEMES));
      return send(card({
        title: `🎰 Roulette · ${mode === "song" ? "write a song" : mode === "remix" ? "make a remix" : "make a beat"}`,
        fields: [
          { name: "🎧 Genre", value: `**${genre}**`, inline: true },
          { name: "⏱️ Tempo", value: `**${bpm} BPM**`, inline: true },
          { name: "🎹 Key", value: `**${key} ${scale}**`, inline: true },
          { name: "🎼 Chords", value: `**${deg.map((x) => chords[x].chord).join(" – ")}** · *${pname.toLowerCase()}*` },
          mode === "song" && { name: "✍️ Write about", value: `${cap(pick(THEMES[themeKey]))} *(${THEME_LABELS[themeKey].toLowerCase()})*` },
          mode === "remix" && { name: "🔁 Source", value: `Pick a track from ${ch("finished")} and **ask the artist first**.` },
          twists > 0 && { name: twists > 1 ? "🌀 Twists" : "🌀 Twist", value: pickN(BEAT_TWISTS, twists).map((t) => `• ${cap(t)}`).join("\n") },
          { name: "📤 Share it", value: `Post what you make in ${ch("wip")}!` },
        ],
        color: COLOR.produce, footer: "/roulette",
      }));
    }

    // ---------- server ----------
    case "gig": {
      const user = i.member?.user ?? i.user;
      const link = opt(d, "link");
      return send({
        ...card({
          title: `🎤 ${clip(opt(d, "who"), 240)}`,
          fields: [
            { name: "📍 Where", value: opt(d, "where"), inline: true },
            { name: "📅 When", value: opt(d, "when"), inline: true },
            opt(d, "price") && { name: "🎟️ Price", value: opt(d, "price"), inline: true },
            link && { name: "🔗 Info & tickets", value: link },
          ],
          color: COLOR.produce, footer: `Posted by ${user?.global_name || user?.username || "someone"}`,
        }),
        ...(link && /^https?:\/\//.test(link) ? { url: link } : {}),
      });
    }
    case "queue":
      return handleQueue(i, env);
    case "tab":
      return handleTab(i, env);
  }
  return oops("I don't know that command yet.");
}

// =====================================================================
// Listening party queue (Cloudflare KV)
// =====================================================================
const f10 = (shape) => shape.some((f) => f !== null && f > 9); // shapes with frets over 9 need dots between
const MANAGE_MESSAGES = 1n << 13n;
const isMod = (m) => (m?.roles || []).includes(MOD_ROLE) || (BigInt(m?.permissions || "0") & MANAGE_MESSAGES) !== 0n;

async function handleQueue(i, env) {
  if (!env.QUEUE) return oops("The queue isn't set up yet.");
  const sub = i.data.options?.[0];
  const key = `queue:${i.guild_id}`;
  const q = JSON.parse((await env.QUEUE.get(key)) || "[]");
  const save = () => env.QUEUE.put(key, JSON.stringify(q), { expirationTtl: 60 * 60 * 24 * 14 });
  const user = i.member?.user ?? i.user;
  const line = (e, n) => `\`${String(n).padStart(2)}\` <@${e.id}> · ${e.link}${e.note ? `\n      *${e.note}*` : ""}`;
  const qcard = (title, description, extra = {}) => card({ title, description, color: COLOR.server, footer: "/queue", ...extra });
  switch (sub?.name) {
    case "add": {
      if (q.length >= 50) return oops("The queue is full (50 tracks).");
      if (q.filter((e) => e.id === user.id).length >= 2) return oops("You already have 2 tracks in the queue. Let others go first!");
      const link = clip(opt(sub, "link"), 300);
      q.push({ id: user.id, link, note: clip(opt(sub, "note") || "", 100) });
      await save();
      return send(qcard("🎧 Added to the queue", `<@${user.id}> is **#${q.length}** in line.\n${link}`));
    }
    case "list":
      if (!q.length) return send(qcard("📭 The queue is empty", "Add a track with `/queue add`!"));
      return send(qcard(`📋 Listening party queue · ${q.length} track${q.length === 1 ? "" : "s"}`, q.slice(0, 20).map((e, n) => line(e, n + 1)).join("\n")));
    case "next": {
      if (!q.length) return send(qcard("🎉 That's a wrap!", "The queue is empty. Thanks for listening!"));
      const e = q.shift();
      await save();
      return send(qcard("▶️ Now playing", `<@${e.id}>'s track\n${e.link}${e.note ? `\n> ${e.note}` : ""}`, {
        fields: [{ name: "⏭️ Up next", value: q[0] ? `<@${q[0].id}>` : "Nobody: this is the last one!" }],
      }), { mentions: [e.id, q[0]?.id].filter(Boolean) });
    }
    case "leave": {
      const before = q.length;
      const left = q.filter((e) => e.id !== user.id);
      if (left.length === before) return oops("You don't have any tracks in the queue.");
      q.length = 0; q.push(...left);
      await save();
      return send(qcard("👋 Removed", `Took your track${before - left.length > 1 ? "s" : ""} out of the queue.`), { ephemeral: true });
    }
    case "clear":
      if (!isMod(i.member)) return oops("Only Mods can clear the queue.");
      await env.QUEUE.delete(key);
      return send(qcard("🧹 Queue cleared", "Fresh start for the next listening party."));
  }
  return oops("Unknown queue command.");
}

// =====================================================================
// Buttons & popups
// =====================================================================
async function handleButton(i, env) {
  const [kind, a, b] = (i.data.custom_id || "").split(":");
  // Old messages (sent before the new look) keep the old look when their buttons are pressed
  if (i.message && !(i.message.flags & V2)) UI.keepClassic = true;
  if (kind === "rr") return rerollPress(i, env, a);
  if (kind.startsWith("tab_")) return tabButton(i, env, kind, a, b);

  if (kind === "st_more" || kind === "st_edit") {
    const saved = env.QUEUE && (await env.QUEUE.get(`st:${a}`));
    if (!saved) return oops("These song details have expired. Run `/songtitle` again!");
    const s = JSON.parse(saved);
    if (kind === "st_edit") return json({ type: 9, data: songtitleModal(s, `st_modal:${b}:${a}`) });
    return songtitleResult(s, a, b === "1", 7);
  }

  if (kind !== "role" || !BUTTON_ROLES[a]) return oops("That button isn't set up.");
  if (!env.DISCORD_TOKEN) return oops("Role buttons aren't switched on yet. Ask a Mod.");
  const has = (i.member?.roles || []).includes(a);
  const res = await fetch(`https://discord.com/api/v10/guilds/${i.guild_id}/members/${i.member.user.id}/roles/${a}`, {
    method: has ? "DELETE" : "PUT",
    headers: { Authorization: `Bot ${env.DISCORD_TOKEN}`, "X-Audit-Log-Reason": "Role button" },
  });
  if (!res.ok) return oops(`Couldn't change your role (error ${res.status}). Ask a Mod.`);
  const name = BUTTON_ROLES[a];
  return send(card({
    title: has ? `Removed ${name}` : `Added ${name} ✅`,
    description: has ? "Tap the button again any time to get it back." : "Tap the same button again to remove it.",
    color: has ? COLOR.server : COLOR.ok,
  }), { ephemeral: true });
}

async function handleModal(i, env) {
  const [kind, priv, existingId, mode] = (i.data.custom_id || "").split(":");
  if (i.message && !(i.message.flags & V2)) UI.keepClassic = true;
  if (kind === "tab_modal") return tabModalSubmit(i, env, priv, existingId, mode); // tab_modal:<ref>:<private>:<new|edit>
  if (kind !== "st_modal") return oops("Unknown form.");
  const v = readModal(i);
  const s = { about: v.about || "", lyrics: v.lyrics || "", mood: v.mood || "", genre: v.genre || "", words: v.words || "" };
  const id = existingId || crypto.randomUUID().slice(0, 12);
  if (env.QUEUE) await env.QUEUE.put(`st:${id}`, JSON.stringify(s), { expirationTtl: 60 * 60 * 24 });
  // Submitted from "Edit details" on an earlier result → update that message; otherwise post a new one
  return songtitleResult(s, id, priv === "1", i.message ? 7 : 4);
}


// =====================================================================
// Scheduled posts (Cloudflare Cron Triggers, times in UTC)
//   */10 * * * *   welcome new members (reads join messages in #general)
//   0 13 * * 1     Monday: weekly challenge in #challenges (9 am Atlantic)
//   0 22 * * 3     Wednesday: WIP Wednesday in #works-in-progress (6 pm Atlantic)
//   0 20 * * 5     Friday: Friday Share in #general (4 pm Atlantic)
// =====================================================================
async function dapi(env, method, path, body) {
  const res = await fetch(`https://discord.com/api/v10${path}`, {
    method,
    headers: { Authorization: `Bot ${env.DISCORD_TOKEN}`, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) throw new Error(`${method} ${path} → ${res.status} ${await res.text()}`);
  return res.status === 204 ? null : res.json();
}

const dateLabel = (d = new Date()) => d.toLocaleDateString("en-CA", { month: "short", day: "numeric", timeZone: "America/Moncton" });

async function postWithThread(env, channel, embed, threadName) {
  const msg = await dapi(env, "POST", `/channels/${channel}/messages`, { embeds: [embed], allowed_mentions: { parse: [] } });
  if (threadName) await dapi(env, "POST", `/channels/${channel}/messages/${msg.id}/threads`, { name: threadName, auto_archive_duration: 10080 });
  return msg;
}

// Medium/hard challenges, rotating through the types: production, songwriting, performance, collab, …
const WEEKLY_CHALLENGES = (() => {
  const groups = ["production", "songwriting", "performance", "collab"].map((t) => CHALLENGES.filter((c) => c[0] === t && c[1] !== "easy"));
  const out = [];
  for (let k = 0; groups.some((g) => g[k]); k++) for (const g of groups) if (g[k]) out.push(g[k]);
  return out;
})();
const WIP_QUESTIONS = [
  "What's one sound you're obsessed with this week?", "What's the hardest part of the song you're working on?",
  "Share a screenshot of your session. Messy is fine!", "What's a lyric line you're proud of this week?",
  "What are you stuck on? Someone here might know.", "Drop a 15-second snippet, no context.",
  "What did you learn this week that changed how you make music?", "What's on repeat for inspiration right now?",
];
const FRIDAY_QUESTIONS = [
  "What did you make this week? Anything counts: a beat, a verse, a riff.", "What's the best song you heard this week?",
  "What are you listening to this weekend?", "Who in the server deserves a shout-out this week?",
  "Playing or going to any shows this weekend?", "What's one goal for your music next week?",
];

async function weeklyChallenge(env) {
  const n = parseInt((await env.QUEUE.get("weekly:challenge")) || "1") + 1;
  const [type, diff, text] = WEEKLY_CHALLENGES[(n - 2) % WEEKLY_CHALLENGES.length];
  await postWithThread(env, CH.challenges, card({
    title: `🏆 Weekly Challenge #${n}`,
    description: `### ${text}`,
    fields: [
      { name: "Type", value: TYPE_BADGE[type], inline: true },
      { name: "Difficulty", value: DIFF_BADGE[diff], inline: true },
      { name: "Deadline", value: "Sunday night", inline: true },
      { name: "📤 How to enter", value: "Post your entry **in the thread below** 👇 React 🔥 to your favourites. Everyone who enters gets bragging rights!" },
    ],
    color: COLOR.write, footer: "New challenge every Monday",
  }), `Challenge #${n} entries`);
  await env.QUEUE.put("weekly:challenge", String(n));
}

async function wipWednesday(env) {
  const n = parseInt((await env.QUEUE.get("weekly:wip")) || "0");
  await postWithThread(env, CH.wip, card({
    title: "🛠️ WIP Wednesday",
    description: `What are you working on this week? Share a snippet, a screenshot of your session, a voice memo or a lyric draft **in the thread below** 👇\n\n**This week's question:** ${WIP_QUESTIONS[n % WIP_QUESTIONS.length]}`,
    color: COLOR.produce, footer: "Every Wednesday",
  }), `WIP Wednesday · ${dateLabel()}`);
  await env.QUEUE.put("weekly:wip", String(n + 1));
}

async function fridayShare(env) {
  const n = parseInt((await env.QUEUE.get("weekly:friday")) || "0");
  const events = await dapi(env, "GET", `/guilds/${GUILD}/scheduled-events`).catch(() => []);
  const now = Date.now();
  const soon = events.filter((e) => { const t = Date.parse(e.scheduled_start_time); return t > now && t - now < 1000 * 60 * 60 * 36; });
  await postWithThread(env, CH.general, card({
    title: "🎉 Friday Share",
    description: `**${FRIDAY_QUESTIONS[n % FRIDAY_QUESTIONS.length]}**\nAnswer in the thread below 👇`,
    fields: soon.map((e) => ({
      name: `📅 Coming up: ${e.name}`,
      value: `<t:${Math.floor(Date.parse(e.scheduled_start_time) / 1000)}:F> · [Details](https://discord.com/events/${GUILD}/${e.id})` +
        (e.name.toLowerCase().includes("listening") ? "\nAdd your track to the line-up with `/queue add`!" : ""),
    })),
    color: COLOR.server, footer: "Every Friday",
  }), `Friday Share · ${dateLabel()}`);
  await env.QUEUE.put("weekly:friday", String(n + 1));
}

async function welcomeNewMembers(env) {
  const last = await env.QUEUE.get("welcome:last");
  const msgs = await dapi(env, "GET", `/channels/${CH.general}/messages?limit=50${last ? `&after=${last}` : ""}`);
  if (!msgs.length) return;
  const newest = msgs.reduce((a, m) => (BigInt(m.id) > BigInt(a) ? m.id : a), msgs[0].id);
  if (last) {
    const joins = msgs.filter((m) => m.type === 7 && !m.author.bot).sort((a, b) => (BigInt(a.id) < BigInt(b.id) ? -1 : 1));
    for (const m of joins.slice(0, 10)) {
      const name = m.author.global_name || m.author.username;
      await dapi(env, "POST", `/channels/${CH.general}/messages`, {
        content: `<@${m.author.id}>`,
        message_reference: { message_id: m.id, fail_if_not_exists: false },
        allowed_mentions: { users: [m.author.id] },
        embeds: [card({
          title: `👋 Welcome, ${clip(name, 60)}!`,
          description: "Glad you're here. Here's how to jump in:",
          fields: [
            { name: "🙋 Say hi", value: `Tell us what you make in ${ch("intro")}`, inline: true },
            { name: "🎭 Get roles", value: `Tap the buttons in ${ch("roles")}`, inline: true },
            { name: "🎵 Share music", value: `${ch("finished")} or ${ch("wip")}`, inline: true },
            { name: "🤖 Try the bot", value: "`/songtitle` · `/prompt` · `/chords` · `/help`" },
          ],
          color: COLOR.ok, footer: "Bienvenue! Le français est le bienvenu partout.",
        })],
      });
    }
  }
  await env.QUEUE.put("welcome:last", newest);
}

async function runScheduled(cron, env) {
  if (!env.DISCORD_TOKEN || !env.QUEUE) return console.log("missing DISCORD_TOKEN or QUEUE");
  if (cron === "*/10 * * * *") return welcomeNewMembers(env);
  if (cron === "0 13 * * 1") return weeklyChallenge(env);
  if (cron === "0 22 * * 3") return wipWednesday(env);
  if (cron === "0 20 * * 5") return fridayShare(env);
}

// =====================================================================
// Entry point
// =====================================================================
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

// ----- 15-ui.js -----
// =====================================================================
// The custom look: every reply is a styled panel (Discord "Components V2")
// with a picture banner for its command, a header, tidy sections and buttons.
// Set CLASSIC_UI=1 in Cloudflare to go back to the old embeds.
// =====================================================================
const V2 = 1 << 15; // IS_COMPONENTS_V2
const EPHEMERAL = 64;
const BANNER_VERSION = 1;
// Per request settings (set at the start of every request in the entry point)
const UI = { classic: false, banners: true, origin: "", type: 4, extraRows: null, keepClassic: false };

function uiReset(env, request) {
  UI.classic = env.CLASSIC_UI === "1" || env.CLASSIC_UI === "true";
  UI.banners = !(env.BANNERS === "0" || env.BANNERS === "false");
  UI.origin = new URL(request.url).origin;
  UI.type = 4;
  UI.extraRows = null;
  UI.keepClassic = false;
}

// Words drawn on each command's banner (see 45-banner.js)
const BANNERS = {
  help: ["NWNB MUSIC", "EVERY COMMAND"], chords: ["CHORDS", "THEORY"], progression: ["PROGRESSIONS", "THEORY"], chord: ["CHORD", "THEORY"],
  scale: ["SCALES", "THEORY"], transpose: ["TRANSPOSE", "THEORY"], capo: ["CAPO", "GUITAR"], bpm: ["BPM", "PRODUCTION"],
  prompt: ["PROMPTS", "SONGWRITING"], rhyme: ["RHYMES", "SONGWRITING"], songtitle: ["SONG TITLES", "SONGWRITING"],
  challenge: ["CHALLENGE", "SONGWRITING"], roulette: ["ROULETTE", "PRODUCTION"], gig: ["LIVE SHOW", "SERVER"],
  queue: ["LISTENING PARTY", "SERVER"], tab: ["TABS", "GUITAR"],
};
const bannerUrl = (key) => (UI.origin && BANNERS[key] ? `${UI.origin}/img/banner/${key}.png?v=${BANNER_VERSION}` : null);

const textBlock = (content) => ({ type: 10, content });
const divider = (big = false) => ({ type: 14, divider: true, spacing: big ? 2 : 1 });
const gap = () => ({ type: 14, divider: false, spacing: 1 });
const row = (...components) => ({ type: 1, components: components.flat().filter(Boolean).slice(0, 5) });
const button = (label, custom_id, { style = 2, emoji, disabled } = {}) =>
  ({ type: 2, style, label, custom_id, ...(emoji ? { emoji: { name: emoji } } : {}), ...(disabled ? { disabled: true } : {}) });
const linkButton = (label, url, emoji) => ({ type: 2, style: 5, label, url, ...(emoji ? { emoji: { name: emoji } } : {}) });

// Turn a card (the embed-like object from card()) into a styled panel
function panel(e, { components = [], banner, media, thumb } = {}) {
  const inner = [];
  let budget = 3900; // Discord allows 4000 characters of text per message
  const take = (s) => {
    s = String(s || "");
    if (budget <= 0) return "";
    if (s.length > budget) s = s.slice(0, Math.max(0, budget - 1)) + "…";
    budget -= s.length;
    return s;
  };
  if (banner) inner.push({ type: 12, items: [{ media: { url: banner }, description: e.title?.replace(/[^\w\s#'&-]/g, "").trim() || "banner" }] });
  const head = take(`## ${e.title || ""}`) + (e.description && e.description.length < 600 ? "\n" + take(e.description) : "");
  const accessory = thumb ? { type: 11, media: { url: thumb } } : !banner ? { type: 11, media: { url: ICON } } : null;
  if (accessory) inner.push({ type: 9, components: [textBlock(head)], accessory });
  else inner.push(textBlock(head));
  if (e.description && e.description.length >= 600) inner.push(textBlock(take(e.description)));
  const fields = e.fields || [];
  if (fields.length) inner.push(gap());
  for (let k = 0; k < fields.length; ) {
    if (fields[k].inline) {
      const group = [];
      while (k < fields.length && fields[k].inline) group.push(fields[k++]);
      inner.push(textBlock(take(group.map((f) => (String(f.value).includes("\n") ? `**${f.name}**\n${f.value}` : `**${f.name}**  ${f.value}`)).join("\n"))));
    } else {
      const f = fields[k++];
      const t = take(`**${f.name}**\n${f.value}`);
      if (t) inner.push(textBlock(t));
    }
  }
  if (media) inner.push({ type: 12, items: media.map((m) => ({ media: { url: m.url }, ...(m.description ? { description: m.description } : {}) })) });
  for (const r of components) inner.push(r);
  inner.push(divider());
  inner.push(textBlock(`-# ${e.footer?.text || BRAND}`));
  return { type: 17, accent_color: e.color ?? COLOR.server, components: inner };
}

// Every reply goes through here
function send(embed, { ephemeral = false, components, mentions, type, files, media, thumb, banner } = {}) {
  type = type ?? UI.type;
  components = [...(components || []), ...(UI.extraRows || [])];
  if (UI.classic || (type === 7 && UI.keepClassic)) {
    return withFiles(JSON.parse(sendClassicBody(embed, { ephemeral, components, mentions, type, files, thumb })), files);
  }
  const key = banner === undefined ? (embed.footer?.text || "").match(/^\/(\w+)/)?.[1] : banner;
  const url = UI.banners && key && embed.color !== COLOR.error ? bannerUrl(key) : null;
  const body = {
    type,
    data: {
      flags: V2 | (ephemeral ? EPHEMERAL : 0),
      components: [panel(embed, { components, banner: url, media, thumb })],
      allowed_mentions: mentions ? { users: mentions } : { parse: [] },
      ...(files?.length ? { attachments: files.map((f, n) => ({ id: n, filename: f.name })) } : type === 7 ? { attachments: [] } : {}),
    },
  };
  return withFiles(body, files);
}

// Old look, with any picture shown as the embed image
function sendClassicBody(embed, { ephemeral, components, mentions, type, files, thumb }) {
  const e = { ...embed };
  if (files?.length && files[0].name.endsWith(".png")) e[thumb ? "thumbnail" : "image"] = { url: `attachment://${files[0].name}` };
  return JSON.stringify({
    type,
    data: {
      embeds: [e],
      allowed_mentions: mentions ? { users: mentions } : { parse: [] },
      flags: ephemeral ? EPHEMERAL : 0,
      components: components.length ? components : [],
      ...(files?.length ? { attachments: files.map((f, n) => ({ id: n, filename: f.name })) } : type === 7 ? { attachments: [] } : {}),
    },
  });
}

// Replies with pictures are sent as a form with the files attached
function withFiles(body, files) {
  if (!files?.length) return json(body);
  const form = new FormData();
  form.append("payload_json", JSON.stringify(body));
  files.forEach((f, n) => form.append(`files[${n}]`, new Blob([f.data], { type: f.type || "image/png" }), f.name));
  return new Response(form);
}

// Who started the message a button sits on
const invokerOf = (i) => i.message?.interaction_metadata?.user?.id || i.message?.interaction?.user?.id;
const userOf = (i) => i.member?.user ?? i.user;
const nameOf = (u) => u?.global_name || u?.username || "someone";

// Read a popup's answers (works with both the old rows and the new labelled fields)
function readModalAny(i) {
  const out = {};
  const visit = (c) => {
    if (!c) return;
    if (c.custom_id && (c.value !== undefined || c.values !== undefined)) out[c.custom_id] = c.values ? c.values : String(c.value || "").trim();
    (c.components || []).forEach(visit);
    if (c.component) visit(c.component);
  };
  (i.data.components || []).forEach(visit);
  return out;
}

// ---------- "Another one" buttons ----------
const REROLL = new Set(["prompt", "challenge", "roulette", "progression"]);
async function rerollSetup(i, env) {
  if (!REROLL.has(i.data.name) || !env.QUEUE) return;
  const key = i.id;
  await env.QUEUE.put(`rr:${key}`, JSON.stringify({ name: i.data.name, options: i.data.options || [], user: userOf(i)?.id }), { expirationTtl: 60 * 60 * 24 * 7 });
  UI.extraRows = [row(button("Another one", `rr:${key}`, { style: 1, emoji: "🔄" }))];
}
async function rerollPress(i, env, key) {
  const saved = env.QUEUE && (await env.QUEUE.get(`rr:${key}`));
  if (!saved) return oops("This one is too old to re-roll. Run the command again!");
  const s = JSON.parse(saved);
  if (s.user && userOf(i)?.id !== s.user) return oops(`Only the person who ran it can re-roll this one. Try \`/${s.name}\` yourself!`);
  UI.type = 7;
  UI.extraRows = [row(button("Another one", `rr:${key}`, { style: 1, emoji: "🔄" }))];
  return handleCommand({ ...i, type: 2, data: { name: s.name, options: s.options } }, env, { reroll: true });
}

// ----- 20-raster.js -----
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

// ----- 30-tabs-parse.js -----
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

// ----- 40-tabs-render.js -----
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

// ----- 45-pictures.js -----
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

// ----- 50-tabs-cmd.js -----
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

// ----- 90-entry.js -----
// =====================================================================
// Slash command sync: the bot keeps its own command list up to date
// (every 10 minutes with the welcome check, or right away at /sync-commands).
// COMMANDS and COMMANDS_VERSION are added from bot/commands.json by tools/build.mjs.
// =====================================================================
async function syncCommands(env, force = false) {
  if (!env.DISCORD_TOKEN) return "discord token missing, so commands can't sync";
  const have = env.QUEUE && (await env.QUEUE.get("commands:version"));
  if (have === COMMANDS_VERSION && !force) return `up to date (version ${COMMANDS_VERSION})`;
  const app = await dapi(env, "GET", "/oauth2/applications/@me");
  const done = await dapi(env, "PUT", `/applications/${app.id}/guilds/${GUILD}/commands`, COMMANDS);
  if (env.QUEUE) await env.QUEUE.put("commands:version", COMMANDS_VERSION);
  return `synced ${done.length} commands (version ${COMMANDS_VERSION})`;
}

// Pictures the replies point to (banners). Cloudflare keeps a copy so each is drawn once.
async function servePicture(request, ctx) {
  const url = new URL(request.url);
  const m = /^\/img\/banner\/(\w+)\.png$/.exec(url.pathname);
  if (!m || !BANNERS[m[1]]) return new Response("Not found", { status: 404 });
  const cache = caches.default;
  const hit = await cache.match(request);
  if (hit) return hit;
  const png = await renderBanner(m[1]);
  const res = new Response(png, { headers: { "content-type": "image/png", "cache-control": "public, max-age=604800" } });
  ctx.waitUntil(cache.put(request, res.clone()));
  return res;
}

export default {
  async fetch(request, env, ctx) {
    uiReset(env, request);
    if (request.method !== "POST") {
      const path = new URL(request.url).pathname;
      if (path.startsWith("/img/")) return servePicture(request, ctx);
      // Health check: says whether the bot token works, never shows it
      if (path === "/health") {
        if (!env.DISCORD_TOKEN) return new Response("discord token: missing");
        const r = await fetch("https://discord.com/api/v10/users/@me", { headers: { Authorization: `Bot ${env.DISCORD_TOKEN}` } });
        const have = env.QUEUE && (await env.QUEUE.get("commands:version"));
        return new Response(`discord token: ${r.ok ? "ok" : `not working (${r.status})`}\nqueue storage: ${env.QUEUE ? "ok" : "missing"}\n` +
          `commands: ${have === COMMANDS_VERSION ? "up to date" : "waiting to sync (open /sync-commands or wait up to 10 minutes)"} (version ${COMMANDS_VERSION})\n` +
          `look: ${UI.classic ? "classic" : "new panels"}${UI.banners ? " with banners" : ""}`);
      }
      // Open this address once after an update to load new slash commands right away
      if (path === "/sync-commands") {
        try { return new Response(`commands: ${await syncCommands(env)}`); } catch (e) { return new Response(`commands: sync failed (${e.message})`, { status: 500 }); }
      }
      return new Response("NWNB Music bot is running 🎶");
    }
    const body = await request.text();
    if (!(await verify(request, body, env.DISCORD_PUBLIC_KEY))) return new Response("Bad signature", { status: 401 });
    const i = JSON.parse(body);
    try {
      if (i.type === 1) return json({ type: 1 }); // PING from Discord
      if (i.type === 2) return await handleCommand(i, env);
      if (i.type === 3) return await handleButton(i, env);
      if (i.type === 4) return await tabAutocomplete(i, env); // typing in a name box
      if (i.type === 5) return await handleModal(i, env);
    } catch (err) {
      console.log("error", err?.stack || err);
      return oops("Something went wrong on my side. Try again in a moment!");
    }
    return oops("Unsupported interaction.");
  },
  async scheduled(event, env, ctx) {
    ctx.waitUntil(runScheduled(event.cron, env).catch((e) => console.log("scheduled error", e?.stack || e)));
    if (event.cron === "*/10 * * * *") ctx.waitUntil(syncCommands(env).then((r) => console.log("commands", r)).catch((e) => console.log("command sync error", e?.stack || e)));
  },
};

// ----- slash commands (from bot/commands.json) -----
const COMMANDS_VERSION = "399b65ad";
const COMMANDS = [{"name":"help","description":"See every bot command"},{"name":"chords","description":"Every chord in a key","options":[{"type":3,"name":"key","description":"Root note","required":true,"choices":[{"name":"C","value":"C"},{"name":"C#","value":"C#"},{"name":"D","value":"D"},{"name":"Eb","value":"Eb"},{"name":"E","value":"E"},{"name":"F","value":"F"},{"name":"F#","value":"F#"},{"name":"G","value":"G"},{"name":"Ab","value":"Ab"},{"name":"A","value":"A"},{"name":"Bb","value":"Bb"},{"name":"B","value":"B"}]},{"type":3,"name":"scale","description":"Major or minor (default major)","required":false,"choices":[{"name":"major","value":"major"},{"name":"minor","value":"minor"}]}]},{"name":"progression","description":"Chord progressions to write over, by mood","options":[{"type":3,"name":"mood","description":"The feel you want","required":false,"choices":[{"name":"Happy","value":"happy"},{"name":"Sad","value":"sad"},{"name":"Dark","value":"dark"},{"name":"Dreamy","value":"dreamy"},{"name":"Epic","value":"epic"},{"name":"Jazzy","value":"jazzy"},{"name":"Bluesy","value":"bluesy"},{"name":"Uplifting","value":"uplifting"},{"name":"Tense","value":"tense"}]},{"type":3,"name":"key","description":"Root note (default: random easy key)","required":false,"choices":[{"name":"C","value":"C"},{"name":"C#","value":"C#"},{"name":"D","value":"D"},{"name":"Eb","value":"Eb"},{"name":"E","value":"E"},{"name":"F","value":"F"},{"name":"F#","value":"F#"},{"name":"G","value":"G"},{"name":"Ab","value":"Ab"},{"name":"A","value":"A"},{"name":"Bb","value":"Bb"},{"name":"B","value":"B"}]},{"type":3,"name":"scale","description":"Major, minor or either (default either)","required":false,"choices":[{"name":"major","value":"major"},{"name":"minor","value":"minor"},{"name":"either","value":"any"}]},{"type":4,"name":"count","description":"How many progressions (1-3)","required":false,"min_value":1,"max_value":3}]},{"name":"chord","description":"The notes in a chord, e.g. Am7, Cmaj9, D/F#","options":[{"type":3,"name":"name","description":"Chord name, e.g. Am7","required":true,"max_length":12}]},{"name":"scale","description":"The notes in a scale or mode","options":[{"type":3,"name":"key","description":"Root note","required":true,"choices":[{"name":"C","value":"C"},{"name":"C#","value":"C#"},{"name":"D","value":"D"},{"name":"Eb","value":"Eb"},{"name":"E","value":"E"},{"name":"F","value":"F"},{"name":"F#","value":"F#"},{"name":"G","value":"G"},{"name":"Ab","value":"Ab"},{"name":"A","value":"A"},{"name":"Bb","value":"Bb"},{"name":"B","value":"B"}]},{"type":3,"name":"mode","description":"Scale / mode (default major)","required":false,"choices":[{"name":"major","value":"major"},{"name":"minor","value":"minor"},{"name":"major pentatonic","value":"major pentatonic"},{"name":"minor pentatonic","value":"minor pentatonic"},{"name":"blues","value":"blues"},{"name":"dorian","value":"dorian"},{"name":"mixolydian","value":"mixolydian"},{"name":"lydian","value":"lydian"},{"name":"phrygian","value":"phrygian"},{"name":"harmonic minor","value":"harmonic minor"}]}]},{"name":"transpose","description":"Move a chord progression up or down","options":[{"type":3,"name":"chords","description":"Chords separated by spaces, e.g. C G Am F","required":true,"max_length":200},{"type":4,"name":"semitones","description":"Half-steps to move (-11 to 11; 2 = up a whole step)","required":true,"min_value":-11,"max_value":11}]},{"name":"capo","description":"Easy guitar shapes + capo for any key","options":[{"type":3,"name":"key","description":"Key you want to play in","required":true,"choices":[{"name":"C","value":"C"},{"name":"C#","value":"C#"},{"name":"D","value":"D"},{"name":"Eb","value":"Eb"},{"name":"E","value":"E"},{"name":"F","value":"F"},{"name":"F#","value":"F#"},{"name":"G","value":"G"},{"name":"Ab","value":"Ab"},{"name":"A","value":"A"},{"name":"Bb","value":"Bb"},{"name":"B","value":"B"}]},{"type":3,"name":"scale","description":"Major or minor (default major)","required":false,"choices":[{"name":"major","value":"major"},{"name":"minor","value":"minor"}]}]},{"name":"bpm","description":"Delay times and note lengths for a tempo","options":[{"type":4,"name":"bpm","description":"Tempo (20-300)","required":true,"min_value":20,"max_value":300}]},{"name":"prompt","description":"A songwriting prompt: pick a theme, mood, point of view and more","options":[{"type":3,"name":"theme","description":"What to write about (default: random)","required":false,"choices":[{"name":"Love","value":"love"},{"name":"Heartbreak","value":"heartbreak"},{"name":"Friendship","value":"friendship"},{"name":"Family","value":"family"},{"name":"Home & hometown","value":"home"},{"name":"Leaving / moving on","value":"leaving"},{"name":"Nature","value":"nature"},{"name":"The road","value":"road"},{"name":"Party & good times","value":"party"},{"name":"Growing up","value":"growing_up"},{"name":"Nostalgia","value":"nostalgia"},{"name":"Hope","value":"hope"},{"name":"Loss & grief","value":"loss"},{"name":"Confidence","value":"confidence"},{"name":"Rebellion","value":"rebellion"},{"name":"Small-town life","value":"small_town"},{"name":"Dreams & ambition","value":"dreams"},{"name":"Winter","value":"winter"},{"name":"Summer","value":"summer"},{"name":"Mental health","value":"mind"}]},{"type":3,"name":"mood","description":"The feeling of the song","required":false,"choices":[{"name":"Happy","value":"happy"},{"name":"Sad","value":"sad"},{"name":"Angry","value":"angry"},{"name":"Nostalgic","value":"nostalgic"},{"name":"Hopeful","value":"hopeful"},{"name":"Dark","value":"dark"},{"name":"Romantic","value":"romantic"},{"name":"Chill","value":"chill"},{"name":"Hype","value":"hype"},{"name":"Funny","value":"funny"}]},{"type":3,"name":"perspective","description":"Point of view","required":false,"choices":[{"name":"First person (I)","value":"first"},{"name":"To someone (you)","value":"second"},{"name":"A story (she / he / they)","value":"third"},{"name":"Duet (two sides)","value":"duet"},{"name":"From an object or place","value":"object"}]},{"type":3,"name":"genre","description":"Genre to write it in, e.g. country, trap, folk","required":false,"max_length":40},{"type":3,"name":"language","description":"Language","required":false,"choices":[{"name":"English","value":"en"},{"name":"Français","value":"fr"},{"name":"Both / bilingue","value":"bi"}]},{"type":5,"name":"twist","description":"Add a writing challenge to the prompt","required":false},{"type":4,"name":"count","description":"How many prompts (1-3)","required":false,"min_value":1,"max_value":3}]},{"name":"rhyme","description":"Rhymes, near rhymes, sound-alikes and related words","options":[{"type":3,"name":"word","description":"The word","required":true,"max_length":40},{"type":3,"name":"type","description":"What kind of words (default: perfect + near rhymes)","required":false,"choices":[{"name":"Perfect + near rhymes","value":"both"},{"name":"Perfect rhymes only","value":"perfect"},{"name":"Near / slant rhymes","value":"near"},{"name":"Sounds like","value":"soundslike"},{"name":"Related words (for imagery)","value":"related"},{"name":"Similar meaning","value":"synonyms"}]},{"type":4,"name":"syllables","description":"Only words with this many syllables","required":false,"min_value":1,"max_value":5},{"type":3,"name":"starts_with","description":"Only words starting with these letters","required":false,"max_length":3},{"type":3,"name":"topic","description":"Lean towards a topic, e.g. ocean, winter, love","required":false,"max_length":30},{"type":4,"name":"amount","description":"How many words (5-60, default 30)","required":false,"min_value":5,"max_value":60}]},{"name":"songtitle","description":"Title ideas built from YOUR song (opens a form)","options":[{"type":5,"name":"private","description":"Only you see the ideas (default: yes)","required":false}]},{"name":"challenge","description":"A music challenge: pick the type, difficulty and time","options":[{"type":3,"name":"type","description":"Kind of challenge","required":false,"choices":[{"name":"Production","value":"production"},{"name":"Songwriting","value":"songwriting"},{"name":"Performance","value":"performance"},{"name":"Collab","value":"collab"},{"name":"Any","value":"any"}]},{"type":3,"name":"difficulty","description":"How hard","required":false,"choices":[{"name":"Easy","value":"easy"},{"name":"Medium","value":"medium"},{"name":"Hard","value":"hard"},{"name":"Any","value":"any"}]},{"type":3,"name":"time","description":"Time limit","required":false,"choices":[{"name":"30 minutes","value":"30 minutes"},{"name":"1 hour","value":"1 hour"},{"name":"1 day","value":"1 day"},{"name":"1 week","value":"1 week"},{"name":"No limit","value":"No limit"}]}]},{"name":"roulette","description":"A random recipe: genre, tempo, key, chords and twists","options":[{"type":3,"name":"genre","description":"Lock the genre (default: random)","required":false,"choices":[{"name":"lo-fi hip hop","value":"lo-fi hip hop"},{"name":"trap","value":"trap"},{"name":"house","value":"house"},{"name":"drum & bass","value":"drum & bass"},{"name":"boom bap","value":"boom bap"},{"name":"pop","value":"pop"},{"name":"country","value":"country"},{"name":"indie folk","value":"indie folk"},{"name":"R&B","value":"R&B"},{"name":"reggaeton","value":"reggaeton"},{"name":"synthwave","value":"synthwave"},{"name":"rock","value":"rock"},{"name":"drill","value":"drill"},{"name":"afrobeats","value":"afrobeats"},{"name":"ambient","value":"ambient"},{"name":"punk","value":"punk"},{"name":"fiddle folk","value":"fiddle folk"},{"name":"funk","value":"funk"},{"name":"emo","value":"emo"},{"name":"jazz","value":"jazz"}]},{"type":3,"name":"mode","description":"What to make","required":false,"choices":[{"name":"A beat","value":"beat"},{"name":"A song (with lyrics)","value":"song"},{"name":"A remix","value":"remix"}]},{"type":4,"name":"twists","description":"How many twists (0-3, default 1)","required":false,"min_value":0,"max_value":3}]},{"name":"tab","description":"Make, search and share guitar tabs as real tab pictures","options":[{"type":1,"name":"make","description":"Make a tab picture (leave notes empty to paste a tab in a popup)","options":[{"type":3,"name":"notes","description":"Quick notes, e.g. 6:0 5:2 4:2h4 | x32010 Am  (see /tab help)","required":false,"max_length":1500},{"type":3,"name":"title","description":"Song or riff name","required":false,"max_length":80},{"type":3,"name":"artist","description":"Artist (optional)","required":false,"max_length":60},{"type":3,"name":"tuning","description":"Tuning (standard if left out)","required":false,"choices":[{"name":"Standard (E A D G B E)","value":"standard"},{"name":"Drop D","value":"dropd"},{"name":"Half step down","value":"halfdown"},{"name":"DADGAD","value":"dadgad"},{"name":"Open G","value":"openg"},{"name":"Open D","value":"opend"},{"name":"Drop C","value":"dropc"},{"name":"Bass (E A D G)","value":"bass"},{"name":"5-string bass","value":"bass5"},{"name":"7-string","value":"seven"},{"name":"Ukulele (G C E A)","value":"ukulele"}]},{"type":4,"name":"tempo","description":"Tempo in BPM (optional)","required":false,"min_value":20,"max_value":320},{"type":5,"name":"private","description":"Only you see it at first (you can post it after)","required":false}]},{"type":1,"name":"search","description":"Search tabs saved in this server, plus links to big tab sites","options":[{"type":3,"name":"query","description":"Song, artist or riff","required":true,"max_length":80}]},{"type":1,"name":"view","description":"Show a saved tab","options":[{"type":3,"name":"name","description":"Start typing a tab name","required":true,"autocomplete":true,"max_length":100},{"type":5,"name":"private","description":"Only you see it","required":false}]},{"type":1,"name":"library","description":"Browse every tab saved in this server"},{"type":1,"name":"delete","description":"Delete a tab you saved (Mods can delete any)","options":[{"type":3,"name":"name","description":"Start typing a tab name","required":true,"autocomplete":true,"max_length":100}]},{"type":1,"name":"help","description":"How to write tabs for the bot, with an example"}]},{"name":"gig","description":"Post a show announcement card","options":[{"type":3,"name":"who","description":"Artist / band","required":true,"max_length":100},{"type":3,"name":"where","description":"Venue and town","required":true,"max_length":100},{"type":3,"name":"when","description":"Date and time, e.g. Sat Dec 19, 8 pm","required":true,"max_length":100},{"type":3,"name":"price","description":"Cover / ticket price","required":false,"max_length":50},{"type":3,"name":"link","description":"Tickets or info link","required":false,"max_length":300}]},{"name":"queue","description":"Listening party queue","options":[{"type":1,"name":"add","description":"Add your track to the queue","options":[{"type":3,"name":"link","description":"Link to the track","required":true,"max_length":300},{"type":3,"name":"note","description":"Anything to say about it","required":false,"max_length":100}]},{"type":1,"name":"list","description":"Show the queue"},{"type":1,"name":"next","description":"Play the next track"},{"type":1,"name":"leave","description":"Remove your tracks from the queue"},{"type":1,"name":"clear","description":"Clear the whole queue (Mods only)"}]}];

// ----- font data (Inter, SIL Open Font License 1.1, see tools/OFL.txt) -----
const FONT_DATA = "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";
