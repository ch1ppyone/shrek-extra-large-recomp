#!/bin/sh
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -I"$runtime" "$root/tests/hd-texture.cpp" \
    "$runtime/gx/texture.cpp" -o "$work/check"
(cd "$work" && GCN_HD_DIR=. ./check)
