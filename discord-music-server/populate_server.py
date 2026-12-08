#!/usr/bin/env python3
"""
Second step after setup_server.py: removes the template's leftover channels
and fills the music server with starter posts, pinned guides and an event.

Usage: python3 populate_server.py --guild <server id>   (token from DISCORD_BOT_TOKEN or prompt)
Channels that already have messages are skipped, so it is safe to re-run.
"""

import argparse
import getpass
import os
import sys

from setup_server import Discord  # reuses the API helper (rate limits, errors)

# Leftover categories from Discord's server template; their channels are deleted too.
OLD_CATEGORIES = ["Information", "Text Channels", "Voice Channels"]

# Listening party: Friday 11 Dec 2026, 8–10 pm (UTC-4). Discord shows it in each person's own time.
EVENT = {
    "name": "🎧 Friday Listening Party",
    "description": "Bring a track (yours or one you love). We take turns playing them in the Listening Party voice channel and talk about them. Works-in-progress welcome!",
    "voice_channel": "Listening Party",
    "start": "2026-12-12T00:00:00+00:00",
    "end": "2026-12-12T02:00:00+00:00",
}

# channel name -> list of (message, pin?). {#name} becomes a clickable channel link.
POSTS = {
    "announcements": [("""\
# 🎉 The server is open!
Welcome to the crew. This is our spot to **make music, share songs and help each other get better**.

📅 **First listening party:** this Friday in 🔊 Listening Party. Check the Events tab at the top of the channel list.
🏆 **First challenge is live** in {#challenges}. Deadline Sunday 20 December.

Start with {#welcome}, grab your roles in {#pick-your-roles}, and say hi in {#introductions} 👋""", False)],

    "pick-your-roles": [("""\
# 🎭 Pick your roles
Reply here with the roles that fit you (as many as you like) and a Mod will add them:

🟣 **Producer**: you make beats, tracks, arrangements
🔵 **Songwriter**: lyrics, melodies, song ideas
🩷 **Vocalist**: you sing or rap
🟠 **Instrumentalist**: guitar, piano, drums, bass, anything
🟢 **Beatmaker**: drums, loops, sampling
🟡 **DJ**: mixing sets, playlists, finding music
⚪ **Listener**: you're here for the vibes and the feedback (very important job!)

Roles make it easy to find people for {#collabs}: you can @mention a role, e.g. "need a @Vocalist for a chorus".""", True)],

    "general": [("Hey everyone 👋 This is the place for chatting about anything. Music talk is welcome everywhere, but there are dedicated channels for sharing tracks, songwriting and production. What's everyone working on right now?", False)],

    "introductions": [("""\
# 👋 Introduce yourself!
Copy this and fill it in:
```
Name / nickname:
What I make (or want to make):
Instruments / gear / apps I use:
3 artists I love:
A song of mine (if you want to share):
What I'd like to get better at:
```""", True)],

    "memes": [("Music memes, studio fails, \"it sounded good at 3am\" moments. Post them here 😂", False)],

    "now-playing": [("🎧 What are you listening to right now? Drop a link and one line on why it slaps.", False)],

    "finished-tracks": [("""\
# 🎉 Finished tracks
Done with a song? Celebrate it here! Please include:
• 🎵 Title + link (or upload the file)
• 🎤 Who made it (tag your collaborators)
• 💬 One sentence about the song: the story, the vibe, what you're proud of

Everyone: listen, react, and leave some love ❤️ Want detailed critique instead? Use {#feedback}.""", True)],

    "works-in-progress": [("""\
# 🛠️ Works in progress
Demos, loops, voice memos, half-finished ideas: rough is fine, that's the point.
Tell us what stage it's at and what you're unsure about. Stuck on what comes next? People here can suggest directions.""", True)],

    "feedback": [("""\
# 🗣️ How feedback works here
**Asking for feedback?** Post:
• Link or file
• Genre / what you're going for (a reference track helps a lot)
• What you specifically want feedback on: mix, lyrics, vocals, arrangement, everything?
• **Give feedback on someone else's track first** 🙏

**Giving feedback?** Use the sandwich:
1. Something that works ✅
2. Something to improve, and *how* (timestamps help: "at 1:12 the vocal gets buried")
3. Something that stood out to you ✨

Be honest, be kind. We're all here to get better.""", True)],

    "song-recommendations": [("🎵 Share songs everyone should hear! Bonus points for telling us *what* to listen for: the bassline, the vocal production, a weird chord change, the drop. \n\nFirst theme: **a song with production you wish you'd made.** Go 👇", False)],

    "playlists": [("📀 Share your playlists: for working out, for writing, for studying, for 2am. Also a good place to build collaborative playlists for the server's listening parties.", False)],

    "lyrics": [("""\
# ✍️ Lyrics
Share lyrics, get help with a line that isn't working, or find a rhyme. Stuck? Try a prompt:

1. Write about a place you can never go back to
2. A love song where you never say the word "love"
3. Start with the line: *"The streetlights knew before I did"*
4. Write from the point of view of an object in your room
5. A song about a text you never sent
6. Describe one moment in slow motion
7. Write about your hometown in exactly 8 lines
8. An argument told from both sides, verse 1 and verse 2
9. A hype song about something boring
10. Write a chorus using only one-syllable words

**Tip:** write the chorus first. If the chorus is strong, the verses just have to lead into it.""", True)],

    "melodies-and-chords": [("""\
# 🎹 Chord progressions to steal
(all in C major / A minor. Transpose to whatever key you want)

**Pop / everything:** C – G – Am – F  (I – V – vi – IV)
**Emotional:** Am – F – C – G  (vi – IV – I – V)
**50s / doo-wop:** C – Am – F – G  (I – vi – IV – V)
**Jazzy:** Dm7 – G7 – Cmaj7  (ii – V – I)
**Dark / minor:** Am – F – C – G  (i – VI – III – VII), also great for trap and drill
**Moody minor:** Am – Dm – Em  (i – iv – v), swap Em for E to add tension
**12-bar blues:** C C C C | F F C C | G F C C

**Melody tips**
• Write the melody over the chords by *singing*, not clicking notes in
• Repetition is good: repeat a short idea, then change it slightly
• Land on a chord tone on strong beats; use other notes to pass between them
• Leave space. Rests make melodies catchy

Free theory lessons: musictheory.net · learningmusic.ableton.com""", True)],

    "collabs": [("""\
# 🤝 Collabs
Looking for someone to work with? Post this:
```
Looking for: (vocalist / producer / lyrics / guitar / mixing…)
Project: (genre, vibe, reference track)
What I've got so far: (link if you have one)
Timeline: (no rush / by a date)
```
Tip: @mention a role (like @Vocalist) to reach the right people. When it's done, post it in {#finished-tracks} and tag everyone who worked on it!""", True)],

    "challenges": [("""\
# 🏆 Challenge #1: One Sample, One Song
**Make a track (any length, any genre) using only ONE sound** as the source: a recording of anything (a door, your voice, a kettle, a pencil tapping). Chop it, pitch it, stretch it, layer it. Everything must come from that one sound.

📅 **Deadline:** Sunday 20 December
📤 **Submit:** post your track here with a photo or description of the original sound
🗳️ **Voting:** react 🔥 on your favourites. Winner picks the next challenge!

Not a producer? Alternative: **write a full song (lyrics + melody) in 30 minutes** and post a voice memo.

Have fun, it doesn't need to be polished 🎶""", True)],

    "production-help": [("""\
# 🎛️ Getting started: free & cheap tools
**Make music on your phone 📱**
• **BandLab**: free, Android/iPhone/web, full multitrack studio with collaboration built in (great for working together!)
• **GarageBand**: free on iPhone/iPad/Mac
• **FL Studio Mobile**: paid, great for beats
• **Koala Sampler**: cheap, super fun for sampling

**On a computer 💻**
• **BandLab** (web) / **GarageBand** (Mac): free
• **Reaper**: full DAW, long free trial, cheap licence
• **LMMS**: free, beat-making
• **Audacity**: free audio recording and editing

**Learn**
• learningmusic.ableton.com: free interactive basics of beats, melody and chords
• musictheory.net: free theory and ear training

Stuck on something? Ask below. Say what app you use and what you're trying to do. Screenshots help!""", True)],

    "mixing-and-mastering": [("""\
# 🎚️ 10 beginner mixing tips
1. **Use reference tracks.** Compare your mix to a pro song in the same genre, at the same volume.
2. **Balance volume first.** Most of a good mix is just faders and panning.
3. **Cut before you boost.** Remove muddy frequencies instead of adding more.
4. **High-pass everything that isn't bass or kick** to clear out low-end mud.
5. **Kick and bass need their own space.** Pick which one owns the lowest frequencies.
6. **Don't over-compress.** If it sounds squashed and lifeless, back off.
7. **Check in mono.** If something disappears, fix it.
8. **Mix at low volume** and take breaks. Your ears get tired and lie to you.
9. **Leave headroom.** Don't let the master clip; aim for peaks around -6 dB before mastering.
10. **Test everywhere:** phone speaker, earbuds, car, laptop.

Post your mix questions below with a link and what's bugging you.""", True)],

    "samples-and-loops": [("""\
# 🥁 Samples & loops
Share your own sounds, drum kits, presets and loops here.

**Free sources**
• **BandLab Sounds**: free royalty-free loops
• **Freesound.org**: huge free library (check each sound's licence; some need credit)
• **Looperman**: free loops and acapellas from other users (read their terms)
• **Your phone's voice recorder**: record the world around you and make it into sounds!

⚠️ **Sampling real songs** is fine for practice and fun, but releasing it publicly needs permission (clearance). When in doubt, ask.""", True)],

    "gear-and-plugins": [("""\
# 🔌 Free plugins worth getting
**Synths:** Vital · Surge XT
**Instruments:** Spitfire LABS (pianos, strings, textures)
**Effects:** Valhalla Supermassive (reverb/delay) · TDR Nova (EQ) · Kilohearts Essentials (a whole bundle)

Share your setup! Post a photo of your studio / desk / phone setup, even if it's just a phone and earbuds. Everyone starts somewhere 🎧""", True)],
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--guild")
    parser.add_argument("--keep-old", action="store_true", help="Don't delete the template's leftover channels")
    args = parser.parse_args()
    guild = args.guild or input("Server ID: ").strip()
    token = os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip()
    api = Discord(token)

    channels = api.request("GET", f"/guilds/{guild}/channels")
    cats = {c["id"]: c["name"] for c in channels if c["type"] == 4}

    # 1. Remove the template's leftover categories and everything in them
    if not args.keep_old:
        print("Removing leftover template channels")
        old_cat_ids = {cid for cid, name in cats.items() if name in OLD_CATEGORIES}
        for c in channels:
            if c.get("parent_id") in old_cat_ids:
                api.request("DELETE", f"/channels/{c['id']}")
                print(f"  - {cats[c['parent_id']]} / {c['name']}")
        for cid in old_cat_ids:
            api.request("DELETE", f"/channels/{cid}")
            print(f"  - category {cats[cid]}")
        channels = [c for c in channels if c["id"] not in old_cat_ids and c.get("parent_id") not in old_cat_ids]

    by_name = {c["name"]: c["id"] for c in channels if c["type"] in (0, 2)}

    # 2. Join messages go to the new #general
    if "general" in by_name:
        api.request("PATCH", f"/guilds/{guild}", {"system_channel_id": by_name["general"]})
        print("\nJoin messages now go to #general")

    # 3. Starter posts
    print("\nPosts")
    for channel, posts in POSTS.items():
        cid = by_name.get(channel)
        if not cid:
            print(f"  ? #{channel} not found, skipped")
            continue
        if api.request("GET", f"/channels/{cid}/messages?limit=1"):
            print(f"  = #{channel} already has messages, skipped")
            continue
        for text, pin in posts:
            for name, ref in by_name.items():
                text = text.replace("{#" + name + "}", f"<#{ref}>")
            if len(text) > 2000:
                sys.exit(f"Message for #{channel} is too long ({len(text)} chars)")
            msg = api.request("POST", f"/channels/{cid}/messages", {"content": text, "flags": 4})  # 4 = no link previews
            if pin:
                api.request("PUT", f"/channels/{cid}/messages/pins/{msg['id']}")
            print(f"  + #{channel}{' (pinned)' if pin else ''}")

    # 4. Listening party event
    print("\nEvents")
    events = api.request("GET", f"/guilds/{guild}/scheduled-events")
    if any(e["name"] == EVENT["name"] for e in events):
        print(f"  = {EVENT['name']} already exists")
    elif EVENT["voice_channel"] in by_name:
        api.request("POST", f"/guilds/{guild}/scheduled-events", {
            "name": EVENT["name"],
            "description": EVENT["description"],
            "channel_id": by_name[EVENT["voice_channel"]],
            "entity_type": 2,  # voice
            "privacy_level": 2,
            "scheduled_start_time": EVENT["start"],
            "scheduled_end_time": EVENT["end"],
        })
        print(f"  + {EVENT['name']}")

    print("\nDone! 🎶")


if __name__ == "__main__":
    main()
