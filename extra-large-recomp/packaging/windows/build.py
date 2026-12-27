"""Build the offline Windows installer from the source allowlist and pinned dependencies."""
import argparse
import hashlib
from pathlib import Path
import runpy
import shutil
import subprocess
import tempfile

import python_runtime
import toolchain


HERE = Path(__file__).resolve().parent
BUNDLE = runpy.run_path(str(HERE.parent / "bundle.py"))
OUTPUT = "Shrek-Extra-Large-Launcher-x64.exe"


def stage(cache, root):
    python_runtime.build(cache, root / "python")
    toolchain.build(cache, root / "tools")
    dtk = toolchain.fetch(cache, "https://github.com/encounter/decomp-toolkit/releases/download/v1.9.1/dtk-windows-x86_64.exe",
                          "1782c628bbd13dc4ecd831ab33d96d5c818e7331942a89a7d344bfd148c78f6a")
    # DTK needs the same app-local VCRUNTIME140.dll as Python.
    shutil.copyfile(dtk, root / "python/dtk.exe")
    shutil.copyfile(HERE / "DTK-LICENSE.txt", root / "python/DTK-LICENSE.txt")
    extra = toolchain.fetch(cache, "https://github.com/ip7z/7zip/releases/download/26.06/7z2606-extra.7z",
                            "396c180f12d2247c24b0b1fcd482c6fc2a2700f61211ffede1061dd971f5e104")
    seven = shutil.which("7zz") or "7z"
    for src, dst in (("x64/7za.exe", "7za.exe"), ("License.txt", "7-Zip-LICENSE.txt")):
        (root / "tools" / dst).write_bytes(subprocess.check_output([seven, "x", "-so", extra, src]))
    for name, path in BUNDLE["game_sources"]():
        if "/packaging/linux/" in name or name.endswith(("/build-deck.sh", "/requirements.txt")):
            continue
        target = root / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(BUNDLE["source_bytes"](name, path))
    shutil.copyfile(HERE / "NOTICES.txt", root / "NOTICES.txt")
    art = root / BUNDLE["ART"][0]
    subprocess.run(["ffmpeg", "-v", "error", "-i", art, "-vf",
                    "scale=128:96:flags=lanczos,pad=128:128:0:16:color=0x00000000",
                    "-frames:v", "1", "-pix_fmt", "bgra", "-c:v", "bmp", root / "Shrek.ico"], check=True)


def uninstall_list(root):
    # Remove exactly our files. Keep the player library and any user additions.
    paths = sorted(root.rglob("*"), reverse=True)
    for path in paths:
        name = path.relative_to(root).as_posix().replace("/", "\\")
        if path.is_symlink() or any(c in name for c in '"$\r\n'):
            raise ValueError(f"Unexpected installer path: {name}")
        command = "RMDir" if path.is_dir() else "Delete"
        yield f'{command} "$INSTDIR\\{name}"\n'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, default=BUNDLE["DEFAULT"].parents[1] / "win-cache")
    parser.add_argument("--output", type=Path, default=BUNDLE["DEFAULT"].parent / OUTPUT)
    args = parser.parse_args()
    args.cache.mkdir(parents=True, exist_ok=True)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="shrek-installer-") as work:
        work = Path(work)
        stage(args.cache.resolve(), work / "app")
        (work / "files.nsh").write_text("".join(uninstall_list(work / "app")), encoding="utf-8")
        shutil.copyfile(HERE / "setup.nsi", work / "setup.nsi")
        subprocess.run(["makensis", "-V3", "setup.nsi"], cwd=work, check=True)
        with (work / "Launcher.exe").open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        with tempfile.TemporaryDirectory(dir=args.output.parent) as tmp:
            package = Path(tmp) / OUTPUT
            shutil.copyfile(work / "Launcher.exe", package)
            package.replace(args.output)
    args.output.with_suffix(".exe.sha256").write_text(f"{digest}  {args.output.name}\n", encoding="utf-8")
    print(args.output, args.output.stat().st_size, digest)


if __name__ == "__main__":
    main()
