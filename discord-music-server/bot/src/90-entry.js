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
