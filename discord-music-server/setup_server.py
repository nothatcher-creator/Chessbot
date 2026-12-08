#!/usr/bin/env python3
"""
Sets up a Discord server for making and sharing music with friends.

It creates roles, categories, text channels and voice channels, makes the
info channels read-only, and posts a welcome message and rules.

Uses only the Python standard library (Python 3.8+). It is safe to run more
than once: anything that already exists (matched by name) is skipped.

Usage:
    python3 setup_server.py --dry-run          # show what would be created
    python3 setup_server.py                    # asks for server ID and bot token
    python3 setup_server.py --guild 1234567890 # token from DISCORD_BOT_TOKEN or prompt
"""

import argparse
import getpass
import json
import os
import sys
import time
import urllib.error
import urllib.request

API = "https://discord.com/api/v10"

# Channel types
TEXT, VOICE, CATEGORY = 0, 2, 4

# Permission bits
SEND_MESSAGES = 1 << 11
KICK_MEMBERS = 1 << 1
MANAGE_MESSAGES = 1 << 13
MUTE_MEMBERS = 1 << 22
DEAFEN_MEMBERS = 1 << 23
MOVE_MEMBERS = 1 << 24
MODERATE_MEMBERS = 1 << 40
MANAGE_THREADS = 1 << 34
MANAGE_NICKNAMES = 1 << 27

# ---------------------------------------------------------------------------
# Server layout: edit these lists to change what gets created.
# ---------------------------------------------------------------------------

ROLES = [
    # name, colour (hex), show separately in member list
    ("Mod", 0xE74C3C, True),
    ("Producer", 0x9B59B6, True),
    ("Songwriter", 0x3498DB, True),
    ("Vocalist", 0xE91E63, True),
    ("Instrumentalist", 0xE67E22, True),
    ("Beatmaker", 0x1ABC9C, True),
    ("DJ", 0xF1C40F, True),
    ("Listener", 0x95A5A6, False),
]

MOD_PERMISSIONS = (
    KICK_MEMBERS | MANAGE_MESSAGES | MUTE_MEMBERS | DEAFEN_MEMBERS
    | MOVE_MEMBERS | MODERATE_MEMBERS | MANAGE_THREADS | MANAGE_NICKNAMES
)

# Each category: (name, [channels]); each channel: (type, name, topic, read_only)
LAYOUT = [
    ("📌 Info", [
        (TEXT, "welcome", "Start here 👋", True),
        (TEXT, "rules", "Keep it chill, keep it musical.", True),
        (TEXT, "announcements", "Server news, events and challenges.", True),
        (TEXT, "pick-your-roles", "Tell us what you do: producer, songwriter, vocalist…", False),
    ]),
    ("💬 Hangout", [
        (TEXT, "general", "Talk about anything.", False),
        (TEXT, "introductions", "Who are you and what do you make?", False),
        (TEXT, "memes", "Music memes and everything else.", False),
        (TEXT, "now-playing", "What are you listening to right now?", False),
    ]),
    ("🎵 Share Your Music", [
        (TEXT, "finished-tracks", "Post your finished songs and releases 🎉", False),
        (TEXT, "works-in-progress", "Demos, snippets and rough ideas.", False),
        (TEXT, "feedback", "Ask for honest, constructive feedback on your tracks.", False),
        (TEXT, "song-recommendations", "Share songs and artists everyone should hear.", False),
        (TEXT, "playlists", "Share your playlists.", False),
    ]),
    ("✍️ Songwriting", [
        (TEXT, "lyrics", "Share and workshop lyrics.", False),
        (TEXT, "melodies-and-chords", "Melody ideas, chord progressions, music theory.", False),
        (TEXT, "collabs", "Looking for someone to work with? Post here.", False),
        (TEXT, "challenges", "Weekly song challenges and prompts.", False),
    ]),
    ("🎛️ Production", [
        (TEXT, "production-help", "Stuck on something? Ask here.", False),
        (TEXT, "mixing-and-mastering", "Mixing and mastering tips and questions.", False),
        (TEXT, "samples-and-loops", "Share samples, loops, presets and sound packs.", False),
        (TEXT, "gear-and-plugins", "Instruments, mics, DAWs, plugins.", False),
    ]),
    ("🔊 Voice", [
        (VOICE, "Hangout", None, False),
        (VOICE, "Listening Party", None, False),
        (VOICE, "Studio Session", None, False),
        (VOICE, "Jam Room", None, False),
    ]),
]

WELCOME_MESSAGE = """\
# 🎶 Welcome!
This is our place to **make music, share songs and hang out**.

**Getting started**
1. Read <#rules>
2. Tell us what you do in <#pick-your-roles> (producer, songwriter, vocalist, beatmaker…)
3. Say hi in <#introductions>

**Where things go**
🎵 Finished songs → <#finished-tracks>
🛠️ Demos and ideas → <#works-in-progress>
🗣️ Want opinions? → <#feedback>
🤝 Want to team up? → <#collabs>
🎧 Hang out and listen together in the **Listening Party** voice channel
"""

RULES_MESSAGE = """\
# 📜 Rules
1. **Be kind.** Everyone is at a different level. Encourage each other.
2. **Feedback is honest and constructive.** Say what works, then what could be better.
3. **Give before you take.** If you post in #feedback, give feedback on someone else's track too.
4. **Respect people's work.** Don't reupload, sample or release someone else's music without permission.
5. **Keep channels on topic** so things are easy to find.
6. **No spam or self-promo spam.** Sharing your music is the whole point, just don't flood channels.
7. **No hateful or NSFW content.**

Have fun and make cool stuff 🎶
"""


class Discord:
    def __init__(self, token, dry_run=False):
        self.token = token
        self.dry_run = dry_run
        self._fake_id = 0

    def request(self, method, path, body=None):
        if self.dry_run and method != "GET":
            self._fake_id += 1
            return {"id": f"dry-run-{self._fake_id}"}
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(API + path, data=data, method=method)
        req.add_header("Authorization", f"Bot {self.token}")
        req.add_header("User-Agent", "DiscordBot (https://github.com, 1.0) music-server-setup")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        for _ in range(6):
            try:
                with urllib.request.urlopen(req) as resp:
                    raw = resp.read()
                    return json.loads(raw) if raw else None
            except urllib.error.HTTPError as e:
                text = e.read().decode(errors="replace")
                if e.code == 429:  # rate limited: wait and retry
                    try:
                        wait = float(json.loads(text).get("retry_after", 2))
                    except ValueError:
                        wait = 2
                    time.sleep(wait + 0.25)
                    continue
                if e.code == 401:
                    sys.exit("Error: the bot token was rejected. Copy it again from the Developer Portal (Bot → Reset Token).")
                if e.code == 403:
                    sys.exit(f"Error: missing permission for {method} {path}. Make sure the bot was invited with Administrator.\n{text}")
                if e.code == 404 and path.startswith("/guilds/"):
                    sys.exit("Error: server not found. Check the server ID and that the bot has been invited to it.")
                sys.exit(f"Error {e.code} on {method} {path}: {text}")
        sys.exit("Error: still rate limited after several retries. Wait a minute and run the script again.")


def main():
    parser = argparse.ArgumentParser(description="Set up a music-sharing Discord server.")
    parser.add_argument("--guild", help="Server ID (right-click the server icon → Copy Server ID)")
    parser.add_argument("--dry-run", action="store_true", help="Print what would be created without touching Discord")
    parser.add_argument("--no-messages", action="store_true", help="Don't post the welcome and rules messages")
    args = parser.parse_args()

    if args.dry_run:
        token, guild = "", args.guild or "000000000000000000"
        print("DRY RUN: nothing will be changed.\n")
    else:
        guild = args.guild or input("Server ID: ").strip()
        token = os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip()
        if not guild.isdigit():
            sys.exit("Error: the server ID should be a long number.")

    api = Discord(token, dry_run=args.dry_run)

    if args.dry_run:
        existing_roles, existing_channels = [], []
    else:
        server = api.request("GET", f"/guilds/{guild}")
        print(f"Setting up “{server['name']}”…\n")
        existing_roles = api.request("GET", f"/guilds/{guild}/roles")
        existing_channels = api.request("GET", f"/guilds/{guild}/channels")

    everyone_role_id = guild  # the @everyone role always has the server's ID

    # Roles
    print("Roles")
    role_names = {r["name"].lower() for r in existing_roles}
    for name, colour, hoist in ROLES:
        if name.lower() in role_names:
            print(f"  = {name} (already exists)")
            continue
        body = {"name": name, "color": colour, "hoist": hoist, "mentionable": True}
        if name == "Mod":
            # Start from @everyone's permissions and add moderation powers
            base = next((int(r["permissions"]) for r in existing_roles if r["id"] == everyone_role_id), 0)
            body["permissions"] = str(base | MOD_PERMISSIONS)
        api.request("POST", f"/guilds/{guild}/roles", body)
        print(f"  + {name}")

    # Categories and channels
    def find(name, ctype, parent=None):
        for c in existing_channels:
            if c["name"].lower() == name.lower() and c["type"] == ctype and (parent is None or c.get("parent_id") == parent):
                return c
        return None

    read_only = [{"id": everyone_role_id, "type": 0, "allow": "0", "deny": str(SEND_MESSAGES)}]
    channel_ids = {}

    for position, (cat_name, channels) in enumerate(LAYOUT):
        print(f"\n{cat_name}")
        cat = find(cat_name, CATEGORY)
        if not cat:
            cat = api.request("POST", f"/guilds/{guild}/channels",
                              {"name": cat_name, "type": CATEGORY, "position": position})
            existing_channels.append({**cat, "name": cat_name, "type": CATEGORY})
        cat_id = cat["id"]

        for ctype, name, topic, is_read_only in channels:
            existing = find(name, ctype, cat_id)
            if existing:
                print(f"  = {name} (already exists)")
                channel_ids[name] = existing["id"]
                continue
            body = {"name": name, "type": ctype, "parent_id": cat_id}
            if topic:
                body["topic"] = topic
            if is_read_only:
                body["permission_overwrites"] = read_only
            ch = api.request("POST", f"/guilds/{guild}/channels", body)
            channel_ids[name] = ch["id"]
            marker = "🔊" if ctype == VOICE else "#"
            print(f"  + {marker}{name}{'  (read-only)' if is_read_only else ''}")

    # Welcome and rules messages
    if not args.no_messages:
        print("\nMessages")

        def fill(text):
            for name, cid in channel_ids.items():
                text = text.replace(f"<#{name}>", f"<#{cid}>")
            return text

        for channel, text in (("welcome", WELCOME_MESSAGE), ("rules", RULES_MESSAGE)):
            cid = channel_ids.get(channel)
            if not cid:
                continue
            already = [] if args.dry_run else api.request("GET", f"/channels/{cid}/messages?limit=5")
            if already:
                print(f"  = #{channel} already has messages, skipped")
                continue
            api.request("POST", f"/channels/{cid}/messages", {"content": fill(text)})
            print(f"  + posted in #{channel}")

    print("\nDone! 🎶")
    if not args.dry_run:
        print("Tip: you can delete Discord's default “Text Channels” / “Voice Channels” categories if you don't want them,")
        print("and kick the bot once you're happy (Server Settings → Members).")


if __name__ == "__main__":
    main()
