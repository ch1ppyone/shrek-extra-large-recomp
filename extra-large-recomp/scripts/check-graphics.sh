#!/bin/sh
# Synthetic GX and DVD commands. No game, disc, window or audio device.
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
set -- "$root/tests/graphics-options.cpp" "$runtime/hw/di.cpp"
if [ "$(uname -s)" = Darwin ]; then
    set -- "$@" "$runtime/gx/render_gl.cpp" "$runtime/gx/shadergen.cpp" -framework OpenGL
fi
"${CXX:-c++}" -std=c++20 -O0 -fsanitize=address,undefined -I"$runtime" "$@" -o "$work/check"
"$work/check" --aspect=21:9
if [ "$(uname -s)" = Darwin ]; then "$work/check" --aspect=16:10; fi
