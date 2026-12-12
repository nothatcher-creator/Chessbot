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
