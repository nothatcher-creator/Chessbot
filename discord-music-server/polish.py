#!/usr/bin/env python3
"""
Fifth step: makes the server look polished and consistent.

- Bot profile: name, avatar, About Me
- Channel / category names in one style (emoji・name)
- #welcome, #rules and #pick-your-roles rebuilt with banner art and cards
- Every other guide post the bot made turned into a colour-coded card
- Discord's welcome screen and new-member onboarding (role questions)

Usage: python3 polish.py --guild <server id>   (token from DISCORD_BOT_TOKEN or prompt)
Note: after this runs, channel names change, so the older setup scripts (which look channels up by name) won't find them.
"""

import argparse
import base64
import getpass
import json
import os
import re
import time
import urllib.request
import uuid
from pathlib import Path

from setup_server import Discord, API

HERE = Path(__file__).parent
BRAND = "Northwest New Brunswick Music"
COLOR = {"info": 0x3FB6D9, "write": 0xE0607E, "produce": 0xFF9E5E, "local": 0x7C5CFF, "staff": 0x95A5A6, "ok": 0x43B581}

CATEGORY_NAMES = {
    "📌 Info": "📌 START HERE", "💬 Hangout": "💬 COMMUNITY", "📍 Local Scene": "📍 LOCAL SCENE",
    "🎵 Share Your Music": "🎵 SHARE YOUR MUSIC", "✍️ Songwriting": "✍️ SONGWRITING", "🎛️ Production": "🎛️ PRODUCTION",
    "🔊 Voice": "🔊 VOICE & STAGE", "🛡️ Mod": "🛡️ STAFF",
}
CHANNEL_NAMES = {
    "welcome": "👋・welcome", "rules": "📜・rules", "announcements": "📣・announcements", "pick-your-roles": "🎭・pick-your-roles",
    "general": "💬・general", "introductions": "🙋・introductions", "memes": "😂・memes", "now-playing": "🎧・now-playing",
    "bot-commands": "🤖・bot-commands",
    "gigs-and-shows": "🎤・gigs-and-shows", "open-mics-and-jams": "🎸・open-mics-and-jams", "local-artists": "⭐・local-artists",
    "buy-sell-trade": "💸・buy-sell-trade", "in-person-meetups": "🤘・in-person-meetups", "merch": "👕・merch",
    "finished-tracks": "🎉・finished-tracks", "works-in-progress": "🛠️・works-in-progress", "feedback": "🗣️・feedback",
    "song-recommendations": "💿・song-recommendations", "playlists": "📀・playlists",
    "lyrics": "✍️・lyrics", "melodies-and-chords": "🎹・melodies-and-chords", "collabs": "🤝・collabs", "challenges": "🏆・challenges",
    "production-help": "🎛️・production-help", "mixing-and-mastering": "🎚️・mixing-and-mastering",
    "samples-and-loops": "🥁・samples-and-loops", "gear-and-plugins": "🔌・gear-and-plugins",
    "Hangout": "🔊 Hangout", "Listening Party": "🎧 Listening Party", "Studio Session": "🎙️ Studio Session",
    "Jam Room": "🎸 Jam Room", "Showcase Stage": "🎤 Showcase Stage",
    "mod-chat": "💬・mod-chat", "mod-log": "📋・mod-log", "discord-updates": "📢・discord-updates",
}
CATEGORY_COLOR = {
    "📌 START HERE": "info", "💬 COMMUNITY": "info", "📍 LOCAL SCENE": "local", "🎵 SHARE YOUR MUSIC": "write",
    "✍️ SONGWRITING": "write", "🎛️ PRODUCTION": "produce", "🛡️ STAFF": "staff",
}
ROLE_INFO = [
    ("Producer", "🎛️", "You make beats, tracks and arrangements"),
    ("Songwriter", "✍️", "Lyrics, melodies and song ideas"),
    ("Vocalist", "🎤", "You sing or rap"),
    ("Instrumentalist", "🎸", "Guitar, piano, drums, bass, fiddle, anything"),
    ("Beatmaker", "🥁", "Drums, loops and sampling"),
    ("DJ", "💿", "Mixing sets, playlists, finding music"),
    ("Listener", "🎧", "Here for the vibes and the feedback (a very important job!)"),
]
RULES_EN = [
    ("Be kind", "Everyone is at a different level. Encourage each other. No bullying, harassment or hate."),
    ("Honest, constructive feedback", "Say what works, then what could be better, and how. Critique the music, never the person."),
    ("Give before you take", "Asking for feedback? Give some to someone else first."),
    ("Respect people's work", "Don't reupload, sample or release anyone's music without their permission."),
    ("Stay on topic", "Use the right channel so things are easy to find."),
    ("No spam", "Sharing your music is the whole point, but don't flood channels or advertise in DMs."),
    ("Keep it safe", "No NSFW content, scams or sharing anyone's personal info. Follow Discord's [Terms](https://discord.com/terms) and [Guidelines](https://discord.com/guidelines)."),
]
RULES_FR = [
    ("Sois gentil·le", "Tout le monde est à un niveau différent. On s'encourage. Pas d'intimidation, de harcèlement ni de haine."),
    ("Des commentaires honnêtes et constructifs", "Dis ce qui marche, puis ce qui pourrait être mieux, et comment. On critique la musique, jamais la personne."),
    ("Donne avant de recevoir", "Tu demandes des commentaires? Commente d'abord la toune de quelqu'un d'autre."),
    ("Respecte le travail des autres", "Pas de repartage, d'échantillonnage ou de sortie de la musique de quelqu'un sans sa permission."),
    ("Reste dans le sujet", "Utilise le bon salon pour que tout soit facile à trouver."),
    ("Pas de spam", "Partager ta musique, c'est le but, mais n'inonde pas les salons et pas de pub en message privé."),
    ("La sécurité d'abord", "Pas de contenu NSFW, d'arnaques ni d'infos personnelles. Respecte les [Conditions](https://discord.com/terms) et les [Lignes directrices](https://discord.com/guidelines) de Discord."),
]


_seq = [0]


def snow():
    """A fresh snowflake-style ID for new onboarding questions and answers."""
    _seq[0] += 1
    return ((int(time.time() * 1000) - 1420070400000) << 22) + _seq[0]


def card(title=None, description=None, fields=None, color="info", image=None, footer=True):
    e = {"color": COLOR[color]}
    if title: e["title"] = title
    if description: e["description"] = description
    if fields: e["fields"] = [{"name": n, "value": v, "inline": i} for n, v, i in fields]
    if image: e["image"] = {"url": image}
    if footer: e["footer"] = {"text": BRAND}
    return e


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--guild")
    args = p.parse_args()
    g = args.guild or input("Server ID: ").strip()
    token = os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip()
    api = Discord(token)

    def soft(method, path, body=None):
        """Like api.request, but reports an error instead of stopping."""
        try:
            return api.request(method, path, body)
        except SystemExit as e:
            print(f"  ! {e}")
            return None

    def post_file(channel_id, file_path, payload=None):
        boundary = uuid.uuid4().hex
        data = file_path.read_bytes()
        body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n"
                f"{json.dumps(payload or {})}\r\n--{boundary}\r\nContent-Disposition: form-data; name=\"files[0]\"; "
                f"filename=\"{file_path.name}\"\r\nContent-Type: image/png\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
        req = urllib.request.Request(f"{API}/channels/{channel_id}/messages", data=body, method="POST")
        req.add_header("Authorization", f"Bot {token}")
        req.add_header("User-Agent", "DiscordBot (https://github.com, 1.0) music-server-setup")
        req.add_header("Content-Type", f"multipart/form-data; boundary={boundary}")
        with urllib.request.urlopen(req) as r:
            return json.loads(r.read())

    me = api.request("GET", "/users/@me")
    roles = {r["name"]: r["id"] for r in api.request("GET", f"/guilds/{g}/roles")}

    # 1. Bot profile
    print("Bot profile")
    icon = base64.b64encode((HERE / "assets" / "icon.png").read_bytes()).decode()
    soft("PATCH", "/users/@me", {"username": "NWNB Music", "avatar": f"data:image/png;base64,{icon}"})
    soft("PATCH", "/applications/@me", {"description":
        "The official bot of Northwest New Brunswick Music 🎶\n"
        "Chords, scales, rhymes, song title ideas, writing prompts, challenges, gig cards and the listening party queue.\n"
        "Type /help to see everything."})
    print("  ✓ name, avatar and About Me")

    # 2. Names
    print("\nNames")
    chans = api.request("GET", f"/guilds/{g}/channels")
    for c in chans:
        new = CATEGORY_NAMES.get(c["name"]) if c["type"] == 4 else CHANNEL_NAMES.get(c["name"])
        if new and new != c["name"]:
            soft("PATCH", f"/channels/{c['id']}", {"name": new})
            print(f"  {c['name']}  →  {new}")
    chans = api.request("GET", f"/guilds/{g}/channels")
    by = {}
    for c in chans:
        base = re.sub(r"^.*?・", "", c["name"])
        base = re.sub(r"^\S+ ", "", base) if c["type"] in (2, 13) else base
        by[base] = c
    cats = {c["id"]: c["name"] for c in chans if c["type"] == 4}
    m = lambda name: f"<#{by[name]['id']}>"

    def clear_bot_messages(cid):
        for msg in api.request("GET", f"/channels/{cid}/messages?limit=50"):
            if msg["author"]["id"] == me["id"]:
                soft("DELETE", f"/channels/{cid}/messages/{msg['id']}")

    # 3. #welcome
    print("\n#welcome")
    wid = by["welcome"]["id"]
    clear_bot_messages(wid)
    post_file(wid, HERE / "assets" / "banners" / "welcome.png")
    api.request("POST", f"/channels/{wid}/messages", {"embeds": [
        card("👋 Welcome to Northwest New Brunswick Music",
             "The home of the northwest New Brunswick music scene, from Edmundston to Grand Falls and everywhere in between.\n\n"
             "Producers, songwriters, singers, players, DJs and listeners: **everyone is welcome, whatever your level.**\n\n"
             "💬 *Bienvenue! Le français est le bienvenu partout sur le serveur.*",
             [("1️⃣ Read the rules", m("rules"), True), ("2️⃣ Pick your roles", m("pick-your-roles"), True), ("3️⃣ Say hi", m("introductions"), True)],
             footer=False),
        card("🧭 Find your way around", None, [
            ("🎵 Share your music", f"{m('finished-tracks')} · {m('works-in-progress')} · {m('feedback')}", False),
            ("✍️ Write", f"{m('lyrics')} · {m('melodies-and-chords')} · {m('collabs')} · {m('challenges')}", False),
            ("🎛️ Produce", f"{m('production-help')} · {m('mixing-and-mastering')} · {m('samples-and-loops')} · {m('gear-and-plugins')}", False),
            ("📍 Local scene", f"{m('gigs-and-shows')} · {m('open-mics-and-jams')} · {m('local-artists')} · {m('in-person-meetups')} · {m('buy-sell-trade')}"
             + (f" · {m('merch')}" if "merch" in by else ""), False),
            ("💬 Hang out", f"{m('general')} · {m('memes')} · {m('now-playing')} · {m('bot-commands')}", False),
            ("🔊 Voice & stage", f"{m('Listening Party')} for listening parties · {m('Showcase Stage')} for showcases · {m('Jam Room')} to jam", False),
        ], color="local", footer=False),
        card("🤖 Meet the bot",
             "Type **`/help`** anywhere to see every command. A few favourites:\n"
             "`/songtitle` title ideas built from your own song\n`/prompt` songwriting prompts by theme and mood\n"
             "`/rhyme` rhymes, near rhymes and related words\n`/chords` `/scale` `/capo` theory in a second\n"
             "`/queue` the listening party queue", color="produce"),
    ], "allowed_mentions": {"parse": []}})
    print("  ✓ banner + 3 cards")

    # 4. #rules
    print("\n#rules")
    rid = by["rules"]["id"]
    clear_bot_messages(rid)
    post_file(rid, HERE / "assets" / "banners" / "rules.png")
    mod = f"<@&{roles['Mod']}>"
    api.request("POST", f"/channels/{rid}/messages", {"embeds": [
        card("📜 Server rules", "By being here you agree to these. They keep this a great place to make music.",
             [(f"{n + 1}. {t}", d, False) for n, (t, d) in enumerate(RULES_EN)], footer=False),
        card("📜 Règlements", "En étant ici, tu acceptes ces règlements.",
             [(f"{n + 1}. {t}", d, False) for n, (t, d) in enumerate(RULES_FR)], color="local", footer=False),
        card("⚖️ How rules are enforced",
             f"**Warning → timeout → kick or ban.** Spam bots and scams are removed straight away.\n"
             f"Mods ({mod}) have the final say. Questions or a problem with someone? Message a Mod.\n\n"
             f"*Avertissement → exclusion temporaire → expulsion ou bannissement. Une question? Écris à un Mod.*",
             color="staff"),
    ], "allowed_mentions": {"parse": []}})
    print("  ✓ banner + English, French and enforcement cards")

    # 5. #pick-your-roles
    print("\n#pick-your-roles")
    pid = by["pick-your-roles"]["id"]
    clear_bot_messages(pid)
    post_file(pid, HERE / "assets" / "banners" / "roles.png")
    buttons = [{"type": 2, "style": 2 if name == "Listener" else 1, "label": name, "emoji": {"name": e}, "custom_id": f"role:{roles[name]}"}
               for name, e, _ in ROLE_INFO]
    api.request("POST", f"/channels/{pid}/messages", {
        "embeds": [card("🎭 Pick your roles",
                        "**Tap a button to add a role, tap it again to remove it.** Pick as many as you like!\n"
                        "Roles show what you do and make it easy to find people for collabs: e.g. *\"need a @Vocalist for a chorus\"*.",
                        [(f"{e} {name}", desc, True) for name, e, desc in ROLE_INFO])],
        "components": [{"type": 1, "components": buttons[i:i + 4]} for i in range(0, len(buttons), 4)],
    })
    print("  ✓ banner + card + buttons")

    # 6. Turn every other guide post into a card
    print("\nGuide posts → cards")
    skip = {wid, rid, pid}
    for c in chans:
        if c["id"] in skip:
            continue
        cat = cats.get(c.get("parent_id"), "")
        color = CATEGORY_COLOR.get(cat, "info")
        targets = []
        if c["type"] == 0:
            targets = [(c["id"], msg) for msg in api.request("GET", f"/channels/{c['id']}/messages?limit=50")
                       if msg["author"]["id"] == me["id"] and msg["type"] == 0 and msg["content"]]
        elif c["type"] == 15:  # forum: the pinned guide thread's first post
            threads = api.request("GET", f"/guilds/{g}/threads/active").get("threads", []) + \
                      (soft("GET", f"/channels/{c['id']}/threads/archived/public") or {}).get("threads", [])
            for t in threads:
                if t["parent_id"] == c["id"] and t.get("owner_id") == me["id"]:
                    msg = soft("GET", f"/channels/{t['id']}/messages/{t['id']}")
                    if msg and msg["content"]:
                        targets.append((t["id"], msg))
        for tid, msg in targets:
            text = msg["content"]
            if c["name"].endswith("bot-commands"):
                emb = card("🤖 Bot commands", f"Use the bot here so the other channels stay tidy. Type **`/help`** any time.", [
                    ("🎹 Theory & production", "`/chords` `/chord` `/scale` `/progression`\n`/transpose` `/capo` `/bpm`", True),
                    ("✍️ Songwriting", "`/prompt` `/rhyme` `/songtitle`\n`/challenge` `/roulette`", True),
                    ("📍 Server", "`/gig` `/queue` `/help`", True),
                    ("💡 Tip", "Most commands have extra options. Type the command and the options pop up.", False),
                ], color="produce")
            else:
                title = None
                if text.startswith("# "):
                    title, _, text = text.partition("\n")
                    title = title[2:].strip()
                emb = card(title, text.strip() or None, color=color)
            r = soft("PATCH", f"/channels/{tid}/messages/{msg['id']}", {"content": "", "embeds": [emb], "flags": 0})
            if r:
                print(f"  ✓ {c['name']}")

    # 7. Server description + welcome screen
    print("\nWelcome screen")
    soft("PATCH", f"/guilds/{g}", {"description": "The home of the northwest New Brunswick music scene. Make music, share songs, find your people. 🎶"})
    soft("PATCH", f"/guilds/{g}/welcome-screen", {
        "enabled": True,
        "description": "Make music, share songs and find your people in northwest New Brunswick 🎶",
        "welcome_channels": [
            {"channel_id": by["rules"]["id"], "description": "Read the rules", "emoji_name": "📜"},
            {"channel_id": by["pick-your-roles"]["id"], "description": "Pick your roles", "emoji_name": "🎭"},
            {"channel_id": by["introductions"]["id"], "description": "Introduce yourself", "emoji_name": "🙋"},
            {"channel_id": by["finished-tracks"]["id"], "description": "Hear what people are making", "emoji_name": "🎉"},
            {"channel_id": by["bot-commands"]["id"], "description": "Try the music bot", "emoji_name": "🤖"},
        ],
    })
    print("  ✓ description + welcome screen")

    # 8. Onboarding: new members pick roles as they join
    print("\nOnboarding")
    public = [c["id"] for c in chans if c["type"] in (0, 15) and cats.get(c.get("parent_id")) != "🛡️ STAFF"]
    r = soft("PUT", f"/guilds/{g}/onboarding", {
        "enabled": True, "mode": 0, "default_channel_ids": public,
        "prompts": [{
            "id": str(snow()), "type": 0, "title": "What do you do in music?", "single_select": False, "required": False, "in_onboarding": True,
            "options": [{"id": str(snow()), "title": name, "description": desc[:100], "emoji": {"name": e}, "role_ids": [roles[name]], "channel_ids": []}
                        for name, e, desc in ROLE_INFO],
        }],
    })
    print("  ✓ role question on join" if r else "  (skipped)")

    print("\nDone! 🎶")


if __name__ == "__main__":
    main()
