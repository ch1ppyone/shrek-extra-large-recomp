#!/bin/sh
# Real GL attachments, synthetic geometry, no game, frontend, window or audio.
set -eu
if [ "$(uname -s)" != Darwin ]; then
    echo 'SKIP  CGL requires macOS'
    exit 0
fi
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -O0 -fsanitize=address,undefined -I"$runtime" \
    "$root/tests/msaa.cpp" "$runtime/gx/shadergen.cpp" -framework OpenGL -o "$work/check"
for mode in off msaa2 msaa4 msaa8; do
    "$work/check" "--aa=$mode"
done
