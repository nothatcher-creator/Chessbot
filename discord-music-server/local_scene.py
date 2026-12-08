#!/usr/bin/env python3
"""
Third step: adds the Local Scene channels, the server icon, the role order,
role buttons in #pick-your-roles and the bot's slash commands.

Usage: python3 local_scene.py --guild <server id>  (token from DISCORD_BOT_TOKEN or prompt)
"""

import argparse
import base64
import getpass
import os
from pathlib import Path

from setup_server import Discord, TEXT

HERE = Path(__file__).parent

CATEGORY = "📍 Local Scene"
CHANNELS = [
    ("gigs-and-shows", "Concerts and shows around the northwest: Edmundston, Grand Falls, Saint-Quentin and beyond.", """\
# 🎤 Gigs & shows
Post upcoming shows in the area, yours or anyone's. Use the bot to make a tidy card:
`/gig` → fill in who, where, when 🎟️

Played a show? Post photos and clips afterwards too!"""),
    ("open-mics-and-jams", "Where and when to play live.", """\
# 🎸 Open mics & jams
Know a bar, café, school, church hall or festival with an open mic or jam night? Post it here with:
• 📍 Place + town
• 📅 Day / how often
• 🎶 What kind of music, and whether gear is provided

Going to one? Say so here so others can come support you."""),
    ("local-artists", "Shout out musicians from the region.", """\
# ⭐ Local artists
Shout out musicians, bands, producers and DJs from northwest New Brunswick, past or present. Drop a link and tell us why people should listen.
Discovering each other is how a local scene grows 🌲"""),
    ("buy-sell-trade", "Used gear, instruments, lessons.", """\
# 💸 Buy / sell / trade
Selling an amp? Looking for a cheap keyboard? Offering lessons?
```
Selling / Buying / Trading:
Item:
Condition:
Price:
Town (for pickup):
```
Meet in public places for in-person sales, and mods aren't responsible for deals. Be fair and honest 🤝"""),
    ("in-person-meetups", "Plan real-life jams and recording days.", """\
# 🤘 In-person meetups
Plan jam sessions, recording days, songwriting nights or going to a show together.
```
What:
Where (town / place):
When:
Bring:
Who's in? React ✋
```
Meet in public or with people you know, and tell someone where you're going. Have fun!"""),
]

ROLE_ORDER = ["Music", "Mod", "Producer", "Songwriter", "Vocalist", "Instrumentalist", "Beatmaker", "DJ", "Listener"]
BUTTON_ROLES = [  # (role, emoji, button style: 1 blue, 2 grey, 3 green)
    ("Producer", "🎛️", 1), ("Songwriter", "✍️", 1), ("Vocalist", "🎤", 1), ("Instrumentalist", "🎸", 1),
    ("Beatmaker", "🥁", 1), ("DJ", "💿", 1), ("Listener", "🎧", 2),
]

ROLES_MESSAGE = """\
# 🎭 Pick your roles
**Tap the buttons below** to add a role. Tap again to remove it. Pick as many as you like!

🎛️ **Producer**: you make beats, tracks, arrangements
✍️ **Songwriter**: lyrics, melodies, song ideas
🎤 **Vocalist**: you sing or rap
🎸 **Instrumentalist**: guitar, piano, drums, bass, anything
🥁 **Beatmaker**: drums, loops, sampling
💿 **DJ**: mixing sets, playlists, finding music
🎧 **Listener**: you're here for the vibes and the feedback (very important job!)

Roles make it easy to find people for collabs: you can @mention a role, e.g. "need a @Vocalist for a chorus"."""

COMMANDS = [
    {"name": "chords", "description": "Show the chords in a key",
     "options": [
         {"type": 3, "name": "key", "description": "Root note", "required": True,
          "choices": [{"name": n, "value": n} for n in ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]]},
         {"type": 3, "name": "scale", "description": "Major or minor", "required": False,
          "choices": [{"name": "major", "value": "major"}, {"name": "minor", "value": "minor"}]}]},
    {"name": "prompt", "description": "Get a random songwriting prompt"},
    {"name": "challenge", "description": "Get a random production / songwriting challenge"},
    {"name": "progression", "description": "Get a random chord progression to write over",
     "options": [{"type": 3, "name": "key", "description": "Root note (default C)", "required": False,
                  "choices": [{"name": n, "value": n} for n in ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]]}]},
    {"name": "gig", "description": "Post a show announcement card",
     "options": [
         {"type": 3, "name": "who", "description": "Artist / band", "required": True},
         {"type": 3, "name": "where", "description": "Venue and town", "required": True},
         {"type": 3, "name": "when", "description": "Date and time, e.g. Sat Dec 19, 8 pm", "required": True},
         {"type": 3, "name": "price", "description": "Cover / ticket price", "required": False},
         {"type": 3, "name": "link", "description": "Tickets or info link", "required": False}]},
]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--guild")
    args = p.parse_args()
    guild = args.guild or input("Server ID: ").strip()
    api = Discord(os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip())

    channels = api.request("GET", f"/guilds/{guild}/channels")
    roles = {r["name"]: r["id"] for r in api.request("GET", f"/guilds/{guild}/roles")}

    # Local Scene category, placed right after Hangout
    print("Local Scene")
    cat = next((c for c in channels if c["type"] == 4 and c["name"] == CATEGORY), None)
    if not cat:
        cat = api.request("POST", f"/guilds/{guild}/channels", {"name": CATEGORY, "type": 4})
    for name, topic, post in CHANNELS:
        if any(c["name"] == name and c.get("parent_id") == cat["id"] for c in channels):
            print(f"  = #{name}")
            continue
        ch = api.request("POST", f"/guilds/{guild}/channels",
                         {"name": name, "type": TEXT, "parent_id": cat["id"], "topic": topic})
        msg = api.request("POST", f"/channels/{ch['id']}/messages", {"content": post, "flags": 4})
        api.request("PUT", f"/channels/{ch['id']}/messages/pins/{msg['id']}")
        print(f"  + #{name} (with pinned guide)")

    order = ["📌 Info", "💬 Hangout", CATEGORY, "🎵 Share Your Music", "✍️ Songwriting", "🎛️ Production", "🔊 Voice"]
    cats = {c["name"]: c["id"] for c in api.request("GET", f"/guilds/{guild}/channels") if c["type"] == 4}
    api.request("PATCH", f"/guilds/{guild}/channels",
                [{"id": cats[n], "position": i} for i, n in enumerate(order) if n in cats])
    print("  category order updated")

    # Icon
    icon = base64.b64encode((HERE / "assets" / "icon.png").read_bytes()).decode()
    api.request("PATCH", f"/guilds/{guild}", {"icon": f"data:image/png;base64,{icon}"})
    print("\nServer icon set")

    # Role order: bot on top so it can hand out the others
    n = len(ROLE_ORDER)
    api.request("PATCH", f"/guilds/{guild}/roles",
                [{"id": roles[r], "position": n - i} for i, r in enumerate(ROLE_ORDER) if r in roles])
    print("Role order set")

    # Role buttons on the existing #pick-your-roles message
    pick = next(c for c in channels if c["name"] == "pick-your-roles")
    msgs = api.request("GET", f"/channels/{pick['id']}/messages?limit=10")
    me = api.request("GET", "/users/@me")["id"]
    target = next((m for m in msgs if m["author"]["id"] == me and m["type"] == 0), None)
    buttons = [{"type": 2, "style": s, "label": r, "emoji": {"name": e}, "custom_id": f"role:{roles[r]}"}
               for r, e, s in BUTTON_ROLES]
    rows = [{"type": 1, "components": buttons[i:i + 4]} for i in range(0, len(buttons), 4)]
    body = {"content": ROLES_MESSAGE, "components": rows}
    if target:
        api.request("PATCH", f"/channels/{pick['id']}/messages/{target['id']}", body)
    else:
        target = api.request("POST", f"/channels/{pick['id']}/messages", body)
        api.request("PUT", f"/channels/{pick['id']}/messages/pins/{target['id']}")
    print("Role buttons added to #pick-your-roles")
    # Members shouldn't chat in the roles channel now that buttons do the work
    api.request("PUT", f"/channels/{pick['id']}/permissions/{guild}",
                {"type": 0, "allow": "0", "deny": str(1 << 11)})

    # Slash commands (guild commands show up instantly)
    app = api.request("GET", "/applications/@me")["id"]
    api.request("PUT", f"/applications/{app}/guilds/{guild}/commands", COMMANDS)
    print("Slash commands registered: " + ", ".join("/" + c["name"] for c in COMMANDS))


if __name__ == "__main__":
    main()
