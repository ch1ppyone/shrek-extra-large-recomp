#!/bin/sh
# Exercise the real key label mappings against a synthetic guest string table.
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"${CXX:-c++}" -std=c++20 -O1 -fsanitize=address,undefined -I"$root/src" \
    "$root/tests/prompt-text.cpp" "$root/src/prompt-text.cpp" "$root/src/book-prompts.cpp" -o "$work/check"
"$work/check"
