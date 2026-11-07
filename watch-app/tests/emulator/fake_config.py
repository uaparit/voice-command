#!/usr/bin/env python3
# Usage (emulator running, app installed):
#   tests/emulator/fake_config.py save url=<URL> token=<TOKEN> [service=true servicePort=1821]
#   tests/emulator/fake_config.py cancel
# Simulates "open and save the settings on the phone":
# pebble emu-app-config, the browser is replaced by an immediate response.
# Run it with the Python of your pebble-tool installation. Platform: EMU=gabbro (default emery).
import os, sys, json, urllib.parse
import pebble_tool.commands.emucontrol as ec

mode = sys.argv[1]
values = dict(a.split("=", 1) for a in sys.argv[2:] if "=" in a)
for k, v in values.items():  # like the real page: true/false and numbers as JSON values
    values[k] = {"true": True, "false": False}.get(v, int(v) if v.isdigit() else v)


def fake_open(self, url, callback):
    print("Got config URL (%d characters)" % len(url))
    if mode == "cancel":
        callback("")
    else:
        callback(urllib.parse.quote(json.dumps(values)))


ec.BrowserController.open_config_page = fake_open
from pebble_tool import run_tool
sys.argv = ["pebble", "emu-app-config", "--emulator", os.environ.get("EMU", "emery")]
run_tool()
