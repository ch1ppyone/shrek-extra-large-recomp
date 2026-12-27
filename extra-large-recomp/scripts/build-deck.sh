#!/bin/sh
# Build the user's copy with an isolated Debian x86-64 toolchain.
set -eu
[ "$#" -eq 2 ] && [ -f "$1" ] || { echo "Usage: $0 game.iso|game.ciso output-directory" >&2; exit 2; }
src=$(CDPATH='' cd -- "$(dirname "$0")/.." && pwd)
root=$(dirname "$src")
image=$(CDPATH='' cd -- "$(dirname "$1")" && pwd)/$(basename "$1")
mkdir -p "$2"
out=$(CDPATH='' cd -- "$2" && pwd)
if [ -z "${SHREK_DECK_IMAGE:-}" ]; then
    SHREK_DECK_IMAGE=extra-large-deck:local
    docker build --platform linux/amd64 -t "$SHREK_DECK_IMAGE" "$src/packaging/linux"
fi
docker run --rm --platform linux/amd64 --network=none --user "$(id -u):$(id -g)" \
  -e HOME=/tmp -e PYTHONDONTWRITEBYTECODE=1 \
  --mount "type=bind,src=$src,dst=/src/extra-large-recomp,readonly" \
  --mount "type=bind,src=$root/tools/gcn-recomp,dst=/src/tools/gcn-recomp,readonly" \
  --volume "$image:/disc/game.iso:ro" \
  --mount "type=bind,src=$out,dst=/out" -w /src/extra-large-recomp "$SHREK_DECK_IMAGE" \
  sh -ec 'python3 launcher/library.py build /out /disc/game.iso
    region=$(python3 -B scripts/disc-id.py /disc/game.iso)
    dest=/out
    if [ "$region" = GS9P6S ]; then dest=/out/GS9P6S; fi
    readelf -h "$dest/shrek" | grep "Advanced Micro Devices X86-64"
    ldd "$dest/shrek" > "$dest/libraries.txt"
    if grep "not found" "$dest/libraries.txt"; then exit 1; fi
    sed "s/^region=GS9E6S$/region=$region/" packaging/linux/Play.sh > "$dest/Play.sh"
    chmod +x "$dest/Play.sh"'
