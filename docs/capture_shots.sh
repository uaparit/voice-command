#!/bin/bash
# Captures real emulator screenshots of the README view set.
# Builds the watch app in screenshot mode (SB_SHOTS: fixed demo texts, Select = next view,
# Back = previous) and steps through the views with emu-button + screenshot.
#
# Needs a working pebble emulator (a GUI/display); it hangs headless (e.g. in CI).
# Usage: docs/capture_shots.sh [emery|gabbro]
set -euo pipefail
PLAT=${1:-emery}
cd "$(dirname "$0")/../watch-app"
OUT="$(cd "$(dirname "$0")" && pwd)/../docs/screenshots"

SB_SHOTS=1 pebble build
pebble install --emulator "$PLAT"
sleep 4  # let the firmware settle on the first view

# One name per SB_SHOTS view (index 0..7); "-" = skip (round README uses only 1/3/5/8)
if [ "$PLAT" = gabbro ]; then
  names=(gabbro_1 - gabbro_3 - gabbro_5 - - gabbro_8)
else
  names=(emery_1 emery_2 emery_3 emery_4 emery_5 emery_6 emery_7 emery_8)
fi

for i in "${!names[@]}"; do
  [ "$i" = 3 ] && sleep 3  # view 3 is the "sent" animation: wait until it settles
  if [ "${names[$i]}" != "-" ]; then
    pebble screenshot --emulator "$PLAT" --scale 2 "$OUT/${names[$i]}.png"
  fi
  pebble emu-button --emulator "$PLAT" click select
  sleep 1
done

# IMPORTANT: rebuild the normal release pbw, so build/ never keeps the SB_SHOTS
# test build around (that must never reach the store or a GitHub release).
pebble build
echo "Done. Screenshots in $OUT (build/ restored to the normal release build)."
