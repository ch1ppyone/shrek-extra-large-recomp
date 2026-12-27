#!/bin/sh
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Homebrew's sdl2-compat loads SDL3 by name beside the test executable.
if [ "$(uname -s)" = Darwin ] && pkg-config --exists sdl3; then
    ln -s "$(pkg-config --variable=libdir sdl3)/libSDL3.dylib" "$work/libSDL3.dylib"
fi
"${CXX:-c++}" -std=c++20 -O1 -fsanitize=address,undefined -I"$root/../tools/gcn-recomp/runtime" \
    "$root/tests/audio-51.cpp" $(pkg-config --cflags --libs-only-L sdl2) -lSDL2 -o "$work/check"
SDL_AUDIODRIVER=dummy GCN_VOLUME=0 GCN_AUDIO_DEVICE= GCN_AUDIO_CHANNELS= "$work/check"
