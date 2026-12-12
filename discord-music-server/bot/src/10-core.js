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

