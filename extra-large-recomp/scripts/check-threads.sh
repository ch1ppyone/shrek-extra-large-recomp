#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
runtime="$root/../tools/gcn-recomp/runtime"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Drop guest entry points so the isolated scheduler test needs no generated code.
case $(uname -s) in
    Darwin) strip=-Wl,-dead_strip ;;
    *) strip=-Wl,--gc-sections ;;
esac
"${CXX:-c++}" -std=c++20 -pthread -ffunction-sections -fdata-sections "$strip" \
    -I"$runtime/.." "$root/tests/threads.cpp" "$runtime/platform.cpp" -o "$work/check"
(cd "$work" && ./check)
