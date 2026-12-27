#!/bin/sh
# Synthetic SDL states only. No devices or input logs are opened.
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -I"$root/../tools/gcn-recomp/runtime" \
    "$root/tests/controller.cpp" $(pkg-config --cflags --libs-only-L sdl2) -lSDL2 -o "$work/check"
GCN_PAD_BUTTONS=lefttrigger,x,b,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,a,righttrigger \
    GCN_PAD_DEADZONE=0 GCN_PAD_C_DEADZONE=31129 "$work/check"
