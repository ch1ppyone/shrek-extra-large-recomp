#!/bin/sh
# Direct launch on the Deck with no compiler or Python on the handheld.
set -eu
here=$(CDPATH='' cd -- "$(dirname "$0")" && pwd)
disc=${SHREK_DISC:-"$here/game.iso"}
if [ ! -f "$disc" ] && [ -f "$here/game.ciso" ]; then disc="$here/game.ciso"; fi
[ -f "$disc" ] || { echo "Place your GS9E6S game.iso or game.ciso beside Play.sh" >&2; exit 1; }
home=${SHREK_HOME:-"${XDG_DATA_HOME:-$HOME/.local/share}/ShrekExtraLarge"}
mkdir -p "$home/slot1"
cd "$home/slot1"
exec "$here/shrek" "$disc" --no-input-log --fullscreen --aspect=16:10 "$@"
