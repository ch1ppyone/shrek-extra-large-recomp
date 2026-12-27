#!/bin/sh
# Cross-build a single local Windows x64 executable with MinGW-w64.
set -eu
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
    echo "Usage: $0 <game.iso|game.ciso>" >&2
    exit 2
fi
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
build="$root/../workspace/builds/build/windows-x64"
case "$1" in /*) image=$1 ;; *) image=$PWD/$1 ;; esac

# SDL2 is configured in a child CMake process and must use the same toolchain.
export CMAKE_TOOLCHAIN_FILE="$root/scripts/windows-x64.cmake"
export CMAKE_BUILD_PARALLEL_LEVEL="${CMAKE_BUILD_PARALLEL_LEVEL:-5}"
disc=$(python3 -B "$root/scripts/disc-id.py" "$image")
[ "$disc" != GS9P6S ] || build="$build/GS9P6S"
cmake -S "$root" -B "$build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$CMAKE_TOOLCHAIN_FILE" -DGCN_OPENXR=OFF -DGCN_BENCH_ONLY=OFF \
    -DGAME_ISO:FILEPATH="$image"
cmake --build "$build" --target shrek
x86_64-w64-mingw32-objdump -f "$build/shrek.exe" | grep 'file format pei-x86-64'
printf '%s\n' "$build/shrek.exe"
