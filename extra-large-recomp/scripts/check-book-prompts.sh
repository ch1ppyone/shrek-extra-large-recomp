#!/bin/sh
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -O1 -fsanitize=address,undefined -I"$root/src" \
    "$root/tests/book-prompts.cpp" "$root/src/book-prompts.cpp" -o "$work/check"
"$work/check"
