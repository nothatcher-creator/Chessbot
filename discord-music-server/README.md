# 🎶 Music server setup

`setup_server.py` turns an empty Discord server into a place for you and your friends to make and share music.

## What it creates

**Roles:** Mod, Producer, Songwriter, Vocalist, Instrumentalist, Beatmaker, DJ, Listener (each with its own colour)

| Category | Channels |
|---|---|
| 📌 Info | #welcome, #rules, #announcements (only admins can post in these three), #pick-your-roles |
| 💬 Hangout | #general, #introductions, #memes, #now-playing |
| 🎵 Share Your Music | #finished-tracks, #works-in-progress, #feedback, #song-recommendations, #playlists |
| ✍️ Songwriting | #lyrics, #melodies-and-chords, #collabs, #challenges |
| 🎛️ Production | #production-help, #mixing-and-mastering, #samples-and-loops, #gear-and-plugins |
| 🔊 Voice | Hangout, Listening Party, Studio Session, Jam Room |

It also posts a welcome message and the server rules. To change anything, edit the `ROLES`, `LAYOUT`, `WELCOME_MESSAGE` or `RULES_MESSAGE` sections at the top of the script.

## Steps (about 5 minutes)

### 1. Create the server
In Discord, click **+** at the bottom of the server list → **Create My Own** → **For me and my friends**. Give it a name and an icon.

### 2. Make a bot to do the setup
1. Go to https://discord.com/developers/applications and click **New Application**. Call it something like "Server Setup".
2. Open the **Bot** tab and click **Reset Token**, then **Copy**. Keep the token private: it works like a password. Don't paste it into chats.
3. Open **OAuth2 → URL Generator**. Tick **bot**, then under Bot Permissions tick **Administrator**.
4. Open the generated link at the bottom, pick your new server and click **Authorize**.

### 3. Get your server ID
In Discord: **User Settings → Advanced → Developer Mode** (turn it on). Then right-click your server icon → **Copy Server ID**.

### 4. Run the script
You need Python 3 (from https://python.org). Nothing else needs to be installed.

```bash
python3 setup_server.py --dry-run   # optional: preview, changes nothing
python3 setup_server.py             # asks for the server ID and the token
```

On Windows, use `py` instead of `python3`.

### 5. Tidy up
- Delete Discord's default **Text Channels** and **Voice Channels** categories (and the channels in them) if you don't want them.
- Give yourself and your friends roles: **Server Settings → Members**, or right-click a person → **Roles**.
- Reset the bot token in the Developer Portal once setup is done, and put the new one in Cloudflare as `DISCORD_TOKEN` (see "The bot" below). Keep the bot in the server: it runs the role buttons and commands.

You can run the script again safely. It skips anything that already exists, so it only adds what's missing.

## Ideas for later
- Turn on **Community** (Server Settings → Enable Community) to get a **Stage** channel for listening parties and **Forum** channels. A forum works well for #feedback because every track gets its own thread.
- Add a self-role bot such as Carl-bot so people can pick their roles by clicking reactions in #pick-your-roles.
- Run a weekly challenge in #challenges, for example "make a 60-second beat using only one sample".

## The bot (`bot/worker.js`)
A Cloudflare Worker that answers Discord interactions, so it needs no computer running.
It is deployed as `nwnb-music-bot` at https://nwnb-music-bot.nwnb-music.workers.dev/, which is set as the app's
Interactions Endpoint URL in the Discord Developer Portal.

- Commands: `/help`, `/chords`, `/chord`, `/scale`, `/progression`, `/transpose`, `/capo`, `/bpm`, `/rhyme`, `/prompt`, `/songtitle`, `/challenge`, `/roulette`, `/gig`, `/queue` (defined in `bot/commands.json`, registered with `register_commands.py`)
- `/queue` stores the listening party queue in the Cloudflare KV namespace `nwnb-music-queue` (binding `QUEUE`)
- Role buttons in #pick-your-roles (only the roles listed in `BUTTON_ROLES` can be picked)
- Settings in Cloudflare → Workers & Pages → nwnb-music-bot → Settings → Variables and Secrets:
  `DISCORD_PUBLIC_KEY` (plain text) and `DISCORD_TOKEN` (secret, the bot token, needed for role buttons)

To change the bot on a phone: Workers & Pages → nwnb-music-bot → Edit code, paste the new `worker.js`, Deploy.

## Polish (`polish.py`)
Bot profile (NWNB Music), `emoji・name` channel names, banner art (`assets/banners`), card-style guide posts,
welcome screen and onboarding (role question for new members). After this, channels have new names, so the
earlier setup scripts (which find channels by name) are for reference only.
Commands are defined in `bot/commands.json`; after changing them run `register_commands.py`.
