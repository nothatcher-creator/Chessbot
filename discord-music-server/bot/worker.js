// Discord bot for Northwest New Brunswick Music, as a Cloudflare Worker.
// Discord sends every slash command and button press here (Interactions Endpoint URL).
//
// Settings (Cloudflare → Worker → Settings → Variables and Secrets):
//   DISCORD_PUBLIC_KEY  plain text  the app's Public Key (General Information page)
//   DISCORD_TOKEN       secret      the bot token, only needed for the role buttons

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

async function handleCommand(i) {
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
  }
  return privateReply("I don't know that command yet.");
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
    if (i.type === 2) return handleCommand(i);
    if (i.type === 3) return handleButton(i, env);
    return privateReply("Unsupported interaction.");
  },
};
