#!/usr/bin/env python3
"""Reproducible desktop source ZIP using the local, patched runtime."""
import argparse
import hashlib
from pathlib import Path
import re
import tempfile
import zipfile


HERE = Path(__file__).resolve().parent
PORT = HERE.parent
ROOT = PORT.parent
GCN = ROOT / "tools/gcn-recomp"
DEFAULT = ROOT / "workspace/builds/build/public/Shrek-Launcher-Source.zip"
TOP = "Shrek-Extra-Large"
PRIVATE = re.compile(rb"(?i)(?:/(?:Users|Volumes)/|/home/[\w.-]+/|[A-Z]:[\\/]Users[\\/])")
ART = ("extra-large-recomp/launcher/art/logo.png", "extra-large-recomp/launcher/art/swamp.png")


def source_bytes(name, path):
    """Apply the same path and content checks to the ZIP and source export."""
    if path.resolve() != path or any(part.startswith(".") and part != ".dockerignore"
                                     for part in path.relative_to(ROOT).parts):
        raise ValueError(f"Unexpected source path: {name}")
    data = path.read_bytes()
    if PRIVATE.search(data):
        raise ValueError(f"Local path in {name}")
    if name in ART:
        if (path != ROOT / name or not data.startswith(b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR")
                or not data.endswith(b"\0\0\0\0IEND\xaeB\x60\x82")):
            raise ValueError(f"Invalid launcher PNG: {name}")
    elif b"\x00" in data:
        raise ValueError(f"Binary data in {name}")
    return data


def sources():
    metadata = HERE if (HERE / "Start.cmd").is_file() else ROOT
    for name in ("bootstrap.py", "Start.command", "Start.cmd", "README.md"):
        yield name, metadata / name
    yield "Start.sh", metadata / "Start.command"
    yield from game_sources()


def game_sources():
    for name in ART:
        yield name, ROOT / name
    yield "tools/gcn-recomp/LICENSE-APACHE", (HERE if (HERE / "LICENSE-APACHE").is_file() else GCN) / "LICENSE-APACHE"
    # Keep both the modified and new local sources. The upstream checkout alone
    # lacks e.g. the stage-reset hooks and mod overlays used by this port.
    for base, patterns in (
        (PORT, ("CMakeLists.txt", "tests/branches.cpp",
                "analysis/dtk/GS9E6S.map", "analysis/gcn/tables/*.txt",
                "analysis/dtk/GS9P6S.map", "analysis/gcn/GS9P6S/tables/*.txt", "scripts/disc-id.py",
                "src/*.h", "src/intro.cpp", "src/language.cpp", "src/card-ru.cpp", "src/system-ru.cpp",
                "src/book-prompts.cpp", "src/prompt-text.cpp",
                "launcher/*.py", "launcher/requirements.txt",
                "scripts/build-deck.sh", "packaging/linux/.dockerignore",
                "packaging/linux/Dockerfile", "packaging/linux/Play.sh")),
        (GCN, ("CMakeLists.txt", "LICENSE", "recomp/*.py", "runtime/**/*.h",
               "runtime/**/*.c", "runtime/**/*.cpp", "android/audio_aaudio.cpp",
               "tools/shader_keys.cpp")),
    ):
        for pattern in patterns:
            files = sorted(base.glob(pattern))
            if not files:
                raise FileNotFoundError(base / pattern)
            for path in files:
                yield path.relative_to(ROOT).as_posix(), path


def bundle(output):
    output.parent.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        archive = Path(tmp) / output.name
        with zipfile.ZipFile(archive, "w") as package:
            for name, path in sorted(sources()):
                data = source_bytes(name, path)
                if name.endswith(".cmd"):
                    data = data.replace(b"\r\n", b"\n").replace(b"\n", b"\r\n")
                info = zipfile.ZipInfo(f"{TOP}/{name}")
                info.create_system = 3
                info.external_attr = (0o100755 if name.endswith((".sh", ".command")) else 0o100644) << 16
                package.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
        digest = hashlib.sha256(archive.read_bytes()).hexdigest()
        archive.replace(output)
    output.with_suffix(output.suffix + ".sha256").write_text(f"{digest}  {output.name}\n", encoding="ascii")
    print(f"{output.name}  {output.stat().st_size} bytes  {digest}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=DEFAULT)
    bundle(parser.parse_args().out)
