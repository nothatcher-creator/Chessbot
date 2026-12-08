#!/usr/bin/env python3
"""
Fourth step: Community mode, Mod area + AutoMod, forum channels for feedback
and collabs, a Stage channel, #bot-commands, custom emojis and French rules.

Usage: python3 upgrade.py --guild <server id>   (token from DISCORD_BOT_TOKEN or prompt)
Safe to re-run: existing things are skipped.
"""

import argparse
import base64
import getpass
import os
import sys
from pathlib import Path

from setup_server import Discord, TEXT

HERE = Path(__file__).parent
VIEW_CHANNEL = 1 << 10
FORUM, STAGE = 15, 13

MOD_CATEGORY = "🛡️ Mod"
MOD_CHANNELS = [
    ("mod-chat", "Private chat for Mods.", """\
# 🛡️ Mod guide
**Your job:** keep the server friendly and on-topic. You're a helper, not a cop.

• **Warn first.** A friendly DM or reply fixes most problems.
• **Timeout** (right-click / long-press → Timeout) for people who keep going after a warning.
• **Kick or ban** only for spam bots, scams, hate or harassment, and mention it here.
• **AutoMod** blocks spam, scam links, slurs and mass-mentions automatically. Alerts land in #mod-log.
• **Unsure?** Ask in here before acting.
• Hand out the **Mod** role only to people everyone trusts."""),
    ("mod-log", "AutoMod alerts land here.", None),
    ("discord-updates", "Notices from Discord about the server (Community updates).", None),
]

FORUMS = {
    "feedback": {
        "parent": "🎵 Share Your Music",
        "topic": "One post per track. Say what you want feedback on and pick tags. Give feedback on someone else's track too 🙏",
        "tags": [("Full song", "🎵"), ("Mix & master", "🎚️"), ("Lyrics", "✍️"), ("Vocals", "🎤"),
                 ("Beat", "🥁"), ("Arrangement", "🎼"), ("Quick listen", "⚡")],
        "guide_title": "📌 How feedback works (read me)",
    },
    "collabs": {
        "parent": "✍️ Songwriting",
        "topic": "One post per project. Say what you need, share what you've got, tag it.",
        "tags": [("Need vocals", "🎤"), ("Need a producer", "🎛️"), ("Need lyrics", "✍️"),
                 ("Need instruments", "🎸"), ("Need mixing", "🎚️"), ("Open to anything", "🤝")],
        "guide_title": "📌 How collabs work (read me)",
    },
}

STAGE_NAME = "Showcase Stage"
BOT_COMMANDS_POST = """\
# 🤖 Bot commands
Use the music bot here so the other channels stay clean:
• `/chords` → every chord in a key, e.g. `/chords key:G scale:minor`
• `/progression` → a random chord progression to write over
• `/prompt` → a random songwriting prompt
• `/challenge` → a random production / songwriting challenge
• `/gig` → posts a show card (use it in #gigs-and-shows)"""

FRENCH_RULES = """\
# 📜 Règlements (en français)
1. **Sois gentil·le.** Tout le monde est à un niveau différent. On s'encourage.
2. **Des commentaires honnêtes et constructifs.** Dis ce qui marche, puis ce qui pourrait être mieux.
3. **Donne avant de recevoir.** Si tu demandes des commentaires, commente aussi la toune de quelqu'un d'autre.
4. **Respecte le travail des autres.** Pas de repartage, d'échantillonnage ou de sortie de la musique de quelqu'un d'autre sans permission.
5. **Reste dans le sujet de chaque salon** pour que tout soit facile à trouver.
6. **Pas de spam.** Partager ta musique, c'est le but, mais n'inonde pas les salons.
7. **Pas de contenu haineux ou NSFW.**

💬 Le français est le bienvenu partout sur le serveur! Amusez-vous et faites de la belle musique 🎶"""

EMOJIS = ["nwnb", "pine", "river", "moose", "mic", "guitar", "headphones", "vinyl", "piano",
          "banger", "soundwave", "metronome", "drums"]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--guild")
    args = p.parse_args()
    g = args.guild or input("Server ID: ").strip()
    api = Discord(os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip())
    me = api.request("GET", "/users/@me")["id"]

    guild = api.request("GET", f"/guilds/{g}")
    roles = {r["name"]: r["id"] for r in api.request("GET", f"/guilds/{g}/roles")}
    chans = api.request("GET", f"/guilds/{g}/channels")
    cat_id = lambda name: next(c["id"] for c in chans if c["type"] == 4 and c["name"] == name)
    find = lambda name, types: next((c for c in chans if c["name"] == name and c["type"] in types), None)

    # 1. Mod category (hidden from everyone except Mods)
    print("Mod area")
    mod_cat = find(MOD_CATEGORY, (4,))
    if not mod_cat:
        mod_cat = api.request("POST", f"/guilds/{g}/channels", {
            "name": MOD_CATEGORY, "type": 4,
            "permission_overwrites": [
                {"id": g, "type": 0, "allow": "0", "deny": str(VIEW_CHANNEL)},
                {"id": roles["Mod"], "type": 0, "allow": str(VIEW_CHANNEL), "deny": "0"}]})
        chans.append(mod_cat)
    for name, topic, post in MOD_CHANNELS:
        ch = find(name, (TEXT,))
        if ch:
            print(f"  = #{name}")
            continue
        ch = api.request("POST", f"/guilds/{g}/channels",
                         {"name": name, "type": TEXT, "parent_id": mod_cat["id"], "topic": topic})
        chans.append(ch)
        if post:
            m = api.request("POST", f"/channels/{ch['id']}/messages", {"content": post})
            api.request("PUT", f"/channels/{ch['id']}/messages/pins/{m['id']}")
        print(f"  + #{name} (Mods only)")

    # 2. Community mode (needed for forums and Stage channels)
    print("\nCommunity")
    if "COMMUNITY" in guild["features"]:
        print("  = already on")
        updates = find("discord-updates", (TEXT,))["id"]
        if guild.get("public_updates_channel_id") != updates:
            api.request("PATCH", f"/guilds/{g}", {"public_updates_channel_id": updates})
            print("  ~ Discord's notices now go to the private #discord-updates")
    else:
        api.request("PATCH", f"/guilds/{g}", {
            "features": guild["features"] + ["COMMUNITY"],
            "verification_level": max(guild["verification_level"], 1),
            "explicit_content_filter": 2,
            "default_message_notifications": 1,
            "rules_channel_id": find("rules", (TEXT,))["id"],
            "public_updates_channel_id": find("discord-updates", (TEXT,))["id"],
        })
        print("  + turned on (verified email required, media scanned, notifications: @mentions only)")

    # 3. AutoMod
    print("\nAutoMod")
    log = find("mod-log", (TEXT,))["id"]
    block = {"type": 1, "metadata": {"custom_message": "Blocked by AutoMod. Ask a Mod if this was a mistake."}}
    alert = {"type": 2, "metadata": {"channel_id": log}}
    rules = [
        {"name": "Spam", "trigger_type": 3, "actions": [block, alert]},
        {"name": "Mention spam", "trigger_type": 5,
         "trigger_metadata": {"mention_total_limit": 6, "mention_raid_protection_enabled": True},
         "actions": [block, alert, {"type": 3, "metadata": {"duration_seconds": 600}}]},
        {"name": "Slurs & sexual content", "trigger_type": 4, "trigger_metadata": {"presets": [2, 3]},
         "actions": [block, alert]},
        {"name": "Scam links", "trigger_type": 1,
         "trigger_metadata": {"keyword_filter": ["free nitro", "nitro giveaway", "steam gift", "*airdrop*"]},
         "actions": [block, alert]},
    ]
    existing = {r["name"] for r in api.request("GET", f"/guilds/{g}/auto-moderation/rules")}
    for r in rules:
        if r["name"] in existing:
            print(f"  = {r['name']}")
            continue
        api.request("POST", f"/guilds/{g}/auto-moderation/rules",
                    {**r, "event_type": 1, "enabled": True, "exempt_roles": [roles["Mod"]]})
        print(f"  + {r['name']}")

    # 4. Forums replace the #feedback and #collabs text channels
    print("\nForums")
    renamed = {}
    for name, spec in FORUMS.items():
        if find(name, (FORUM,)):
            print(f"  = #{name} is already a forum")
            continue
        old = find(name, (TEXT,))
        guide = None
        if old:
            msgs = api.request("GET", f"/channels/{old['id']}/messages?limit=50")
            if any(m["author"]["id"] != me for m in msgs):
                print(f"  ! #{name} has members' messages, left as is")
                continue
            guide = next((m["content"] for m in msgs if m["author"]["id"] == me and m["type"] == 0), None)
        forum = api.request("POST", f"/guilds/{g}/channels", {
            "name": name, "type": FORUM, "parent_id": cat_id(spec["parent"]), "topic": spec["topic"],
            "available_tags": [{"name": t, "emoji_name": e} for t, e in spec["tags"]],
            "default_reaction_emoji": {"emoji_name": "🔥"},
            **({"position": old["position"]} if old else {}),
        })
        if guide:
            th = api.request("POST", f"/channels/{forum['id']}/threads", {
                "name": spec["guide_title"], "message": {"content": guide, "flags": 4}})
            api.request("PATCH", f"/channels/{th['id']}", {"flags": 2, "locked": True})  # pinned + locked
        if old:
            api.request("DELETE", f"/channels/{old['id']}")
            renamed[old["id"]] = forum["id"]
        chans.append(forum)
        print(f"  + #{name} is now a forum with tags ({', '.join(t for t, _ in spec['tags'])})")

    # Fix links to the old channels inside the bot's posts
    if renamed:
        for c in api.request("GET", f"/guilds/{g}/channels"):
            if c["type"] != TEXT:
                continue
            for m in api.request("GET", f"/channels/{c['id']}/messages?limit=50"):
                if m["author"]["id"] != me or m["type"] != 0:
                    continue
                new = m["content"]
                for o, n in renamed.items():
                    new = new.replace(f"<#{o}>", f"<#{n}>")
                if new != m["content"]:
                    api.request("PATCH", f"/channels/{c['id']}/messages/{m['id']}", {"content": new})
                    print(f"  ~ fixed links in #{c['name']}")

    # 5. Stage channel
    print("\nStage")
    if find(STAGE_NAME, (STAGE,)):
        print(f"  = {STAGE_NAME}")
    else:
        api.request("POST", f"/guilds/{g}/channels", {"name": STAGE_NAME, "type": STAGE, "parent_id": cat_id("🔊 Voice"),
                                                      "topic": "Listening parties and showcases"})
        print(f"  + 🎙️ {STAGE_NAME}")

    # 6. #bot-commands
    print("\nBot commands channel")
    if find("bot-commands", (TEXT,)):
        print("  = #bot-commands")
    else:
        ch = api.request("POST", f"/guilds/{g}/channels", {
            "name": "bot-commands", "type": TEXT, "parent_id": cat_id("💬 Hangout"),
            "topic": "Use /chords, /progression, /prompt and /challenge here."})
        m = api.request("POST", f"/channels/{ch['id']}/messages", {"content": BOT_COMMANDS_POST})
        api.request("PUT", f"/channels/{ch['id']}/messages/pins/{m['id']}")
        print("  + #bot-commands")

    # 7. French rules
    print("\nFrench rules")
    rules_ch = find("rules", (TEXT,))["id"]
    if any("Règlements" in m["content"] for m in api.request("GET", f"/channels/{rules_ch}/messages?limit=20")):
        print("  = already posted")
    else:
        m = api.request("POST", f"/channels/{rules_ch}/messages", {"content": FRENCH_RULES})
        api.request("PUT", f"/channels/{rules_ch}/messages/pins/{m['id']}")
        print("  + posted and pinned in #rules")

    # 8. Emojis
    print("\nEmojis")
    have = {e["name"] for e in api.request("GET", f"/guilds/{g}/emojis")}
    for name in EMOJIS:
        if name in have:
            print(f"  = :{name}:")
            continue
        img = base64.b64encode((HERE / "assets" / "emojis" / "png" / f"{name}.png").read_bytes()).decode()
        api.request("POST", f"/guilds/{g}/emojis", {"name": name, "image": f"data:image/png;base64,{img}", "roles": []})
        print(f"  + :{name}:")

    print("\nDone! 🎶")


if __name__ == "__main__":
    main()
