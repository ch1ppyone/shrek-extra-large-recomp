#!/usr/bin/env python3
"""Stage private x64 build tools. Only the packager needs internet access."""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile


LLVM = "llvm-mingw-20261215-ucrt-x86_64"
CMAKE = "cmake-3.31.9-windows-x86_64"
SDL = "SDL2-2.30.9/x86_64-w64-mingw32"
PACKAGES = (
    (f"https://github.com/mstorsjo/llvm-mingw/releases/download/20261215/{LLVM}.zip",
     "3a8a99a53ba23f48e8f9c41214e3170a97aeb1b0b7d9dd2eb4e2c514669a2797"),
    (f"https://github.com/Kitware/CMake/releases/download/v3.31.9/{CMAKE}.zip",
     "dc16867d0c0ffb35026976aff119335d5b47def44e76ae82ffafdc1f98b3d59d"),
    ("https://github.com/libsdl-org/SDL/releases/download/release-2.30.9/SDL2-devel-2.30.9-mingw.zip",
     "492abbc78bbcad000d224cc56a200938f8be09a4a9aae253defa6035cbf68d9d"),
    ("https://github.com/ninja-build/ninja/releases/download/v1.13.1/ninja-win.zip",
     "26a40fa8595694dec2fad4911e62d29e10525d2133c9a4230b66397774ae25bf"),
    ("https://raw.githubusercontent.com/ninja-build/ninja/v1.13.1/COPYING",
     "eb7e9ab9690124c5c9f42bdc81383d886a3dede26345b6ed15bbad7caf81f7ea"),
)
# Clang's Windows driver invokes clang-23 and ld.lld relative to its own prefix.
LLVM_BIN = set("""
    clang.exe clang++.exe clang-23.exe ld.lld.exe llvm-ar.exe llvm-ranlib.exe
    llvm-rc.exe llvm-windres.exe llvm-cvtres.exe windres.exe ar.exe ranlib.exe
    llvm-nm.exe llvm-strip.exe llvm-objcopy.exe llvm-dlltool.exe
    x86_64-pc-windows-gnu.cfg x86_64-w64-windows-gnu.cfg mingw32-common.cfg
    libLLVM-23.dll libclang-cpp.dll libunwind.dll libc++.dll libwinpthread-1.dll
""".split())


def fetch(cache, url, expected):
    target = cache / url.rsplit("/", 1)[1]
    with tempfile.TemporaryDirectory(dir=cache) as tmp:
        path = target if target.exists() else Path(tmp) / target.name
        if path != target:
            subprocess.run(["curl", "--fail", "--location", "--proto", "=https", "--proto-redir", "=https",
                            "--retry", "2", "--output", str(path), url], check=True)
        with path.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
                raise ValueError(f"SHA-256 mismatch for {path.name}")
        if path != target:
            path.replace(target)
    return target


def member(name):
    if name.startswith(LLVM + "/"):
        rel = name[len(LLVM) + 1:]
        if (rel == "LICENSE.TXT" or (rel.startswith("bin/") and rel[4:] in LLVM_BIN)
                or rel.startswith(("include/", "lib/clang/23/include/", "x86_64-w64-mingw32/lib/",
                                   "x86_64-w64-mingw32/share/mingw32/"))
                or rel == "lib/clang/23/lib/windows/libclang_rt.builtins-x86_64.a"):
            return "llvm/" + rel
    elif name.startswith(CMAKE + "/"):
        rel = name[len(CMAKE) + 1:]
        if (rel == "bin/cmake.exe" or rel.startswith("share/")
                or rel.startswith("doc/cmake/") and "/html/" not in rel and not rel.endswith(".qch")):
            return "cmake/" + rel
    elif name.startswith(SDL + "/"):
        rel = name[len(SDL) + 1:]
        if rel.startswith(("include/", "lib/cmake/", "share/licenses/")) or rel.endswith((".dll", ".a")):
            return "sdl/" + rel
    elif name == "ninja.exe":
        return name


def build(cache, out):
    if out.exists() and any(out.iterdir()):
        raise ValueError(f"Use an empty destination: {out}")
    cache.mkdir(parents=True, exist_ok=True)
    out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
        root = Path(tmp) / "tools"
        for url, expected in PACKAGES:
            package = fetch(cache, url, expected)
            if package.name == "COPYING":
                shutil.copyfile(package, root / "ninja-LICENSE.txt")
                continue
            with zipfile.ZipFile(package) as archive:
                for entry in archive.infolist():
                    dest = member(entry.filename)
                    if dest and not entry.is_dir():
                        path = root / dest
                        path.parent.mkdir(parents=True, exist_ok=True)
                        with archive.open(entry) as src, path.open("xb") as dst:
                            shutil.copyfileobj(src, dst)
        for file in (*(f"llvm/bin/{name}" for name in LLVM_BIN),
                     "llvm/LICENSE.TXT", "llvm/x86_64-w64-mingw32/share/mingw32/COPYING",
                     "sdl/lib/libSDL2.a", "sdl/include/SDL2/SDL.h", "sdl/lib/cmake/SDL2/SDL2Config.cmake",
                     "sdl/share/licenses/SDL2/LICENSE.txt", "cmake/bin/cmake.exe", "cmake/doc/cmake/Copyright.txt",
                     "ninja.exe", "ninja-LICENSE.txt"):
            if not (root / file).stat().st_size:
                raise ValueError(f"Missing toolchain file: {file}")
        # gcn-recomp checks this marker before using an installed SDL2 prefix.
        (root / "sdl/built").write_bytes(b"2.30.9\n")
        if out.exists():
            out.rmdir()
        root.rename(out)
    print(f"Windows x64 tools: {out}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: toolchain.py <cache> <out>")
    build(Path(sys.argv[1]), Path(sys.argv[2]))
