#!/usr/bin/env python3
"""Registers the bot's slash commands from bot/commands.json in one server.
Usage: python3 register_commands.py --guild <server id>   (token from DISCORD_BOT_TOKEN or prompt)"""
import argparse, getpass, json, os
from pathlib import Path
from setup_server import Discord

p = argparse.ArgumentParser(); p.add_argument("--guild"); a = p.parse_args()
g = a.guild or input("Server ID: ").strip()
api = Discord(os.environ.get("DISCORD_BOT_TOKEN") or getpass.getpass("Bot token (hidden): ").strip())
cmds = json.loads((Path(__file__).parent / "bot" / "commands.json").read_text())
app = api.request("GET", "/applications/@me")["id"]
done = api.request("PUT", f"/applications/{app}/guilds/{g}/commands", cmds)
print("Registered:", " ".join("/" + c["name"] for c in done))
