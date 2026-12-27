#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -pthread -I"$runtime" "$root/tests/memcard.cpp" \
    "$runtime/hw/memcard.cpp" "$runtime/platform.cpp" -o "$work/check"
(cd "$work" && ./check)
