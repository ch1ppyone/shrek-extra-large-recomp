#!/bin/sh
set -eu
if [ "$(uname -s)" != Darwin ]; then
    echo 'SKIP  CGL requires macOS'
    exit 0
fi
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -O1 -Wl,-dead_strip -I"$runtime" "$root/tests/pixel-lighting.cpp" \
    "$runtime/gx/shadergen.cpp" "$runtime/gx/render_gl.cpp" -framework OpenGL -o "$work/check"
# Exercise the old-cache rejection and both directions of the lighting switch.
export TEST_PIXEL_CACHE="$work/shaders.bin"
printf 'invalid cache header' > "$TEST_PIXEL_CACHE"
"$work/check"
"$work/check" --lighting=pixel
GCN_XF_SYNC=1 "$work/check" --lighting=pixel --aa=msaa4 --filter=8x --aspect=16:9 --refresh=120
"$work/check" --lighting=vertex
