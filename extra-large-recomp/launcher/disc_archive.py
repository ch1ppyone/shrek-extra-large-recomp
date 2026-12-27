"""Import one GameCube image. Archive names never become output paths."""
import contextlib
import os
from pathlib import Path
import shutil
import stat
import subprocess
import sys
import tempfile
import zipfile
import zlib

import library as lib

INVALID = "Выберите ZIP или 7z с одним образом ISO или CISO без пароля."
TOOLS = "Для импорта 7z установите 7-Zip или bsdtar."
SPACE = "Недостаточно места для распаковки образа."
UNSAFE = "Небезопасный путь импорта образа."
# A CISO can end with one rounded block, a block map and NKit metadata.
LIMIT = lib.DISC_SIZE + (32 << 20) + 0x8000 + 0x240


def _select(entries):
    selected = None
    for i, (name, size, directory) in enumerate(entries):
        parts = name.removesuffix("/").split("/")
        if (i >= 256 or len(name) > 512 or not name.isprintable()
                or any(c in name for c in "\\:*?[]")
                or any(p in ("", ".", "..") or p.startswith(("-", "@")) for p in parts)):
            raise ValueError(INVALID)
        if not directory and name.lower().endswith((".iso", ".ciso")):
            if selected or not 0x8000 <= size <= LIMIT:
                raise ValueError(INVALID)
            selected = name, size
    if not selected:
        raise ValueError(INVALID)
    return selected


def _copy(stream, output, size):
    if shutil.disk_usage(output.parent).free < size:
        raise ValueError(SPACE)
    with output.open("xb") as dest:
        while size:
            block = stream.read(min(size, 1 << 20))
            if not block:
                raise ValueError(INVALID)
            dest.write(block)
            size -= len(block)
        if stream.read(1):
            raise ValueError(INVALID)
        dest.flush()
        os.fsync(dest.fileno())


def _zip(archive, output):
    try:
        with zipfile.ZipFile(archive) as pack:
            if len(pack.infolist()) > 256:
                raise ValueError(INVALID)
            entries = []
            for item in pack.infolist():
                kind = stat.S_IFMT(item.external_attr >> 16)
                if (kind not in (0, stat.S_IFREG, stat.S_IFDIR) or item.flag_bits & 1
                        or item.orig_filename != item.filename):
                    raise ValueError(INVALID)
                entries.append((item.filename, item.file_size, item.is_dir()))
            name, size = _select(entries)
            # ZIP's BZIP2/LZMA readers can inflate more than the requested chunk.
            if pack.getinfo(name).compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
                raise ValueError(INVALID)
            with pack.open(name) as stream:
                _copy(stream, output, size)
    except (zipfile.BadZipFile, zlib.error, NotImplementedError, EOFError) as err:
        raise ValueError(INVALID) from err


def _tool():
    if lib.BUNDLED:
        return str(lib.ROOT / "tools/7za.exe"), False
    if sys.platform == "darwin":
        return "/usr/bin/tar", True
    for name in ("7zz", "7z", "bsdtar"):
        found = shutil.which(name)
        if found:
            return found, name == "bsdtar"
    if os.name == "nt":
        for path, tar in ((Path(os.environ.get("ProgramFiles", r"C:\Program Files")) / "7-Zip/7z.exe", False),
                          (Path(os.environ.get("SystemRoot", r"C:\Windows")) / "System32/tar.exe", True)):
            if path.is_file():
                return str(path), tar
    raise ValueError(TOOLS)


@contextlib.contextmanager
def _stdout(args):
    with subprocess.Popen(args, creationflags=lib.NO_CONSOLE, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL) as proc:
        try:
            yield proc.stdout
            if proc.wait():
                raise ValueError(INVALID)
        finally:
            if proc.poll() is None:
                proc.kill()


def _entries(listing, tar):
    if tar:
        for line in listing.splitlines():
            fields = line.split(None, 8)
            if len(fields) != 9 or fields[0][0] not in "-d" or not fields[4].isdecimal():
                raise ValueError(INVALID)
            yield fields[8], int(fields[4]), fields[0][0] == "d"
    else:
        for record in listing.strip().split("\n\n"):
            fields = dict(line.split(" = ", 1) for line in record.splitlines() if " = " in line)
            attrs = fields.get("Attributes", "")
            if (not fields.get("Size", "").isdecimal() or fields.get("Encrypted") == "+"
                    or " l" in attrs or "Symbolic Link" in fields or "Hard Link" in fields):
                raise ValueError(INVALID)
            yield fields.get("Path", ""), int(fields["Size"]), attrs.startswith("D")


def _seven(archive, output):
    with archive.open("rb") as stream:
        if stream.read(6) != b"7z\xbc\xaf'\x1c":
            raise ValueError(INVALID)
    tool, tar = _tool()
    options = ["-p-", "-t7z", "--", str(archive)]
    listing = [tool, "-tvf", str(archive), "--numeric-owner"] if tar else [
        tool, "l", "-ba", "-slt", "-sccUTF-8", *options]
    with _stdout(listing) as stream:
        data = stream.read(65537)
        if len(data) > 65536:
            raise ValueError(INVALID)
    name, size = _select(_entries(data.decode("utf-8").replace("\r\n", "\n"), tar))
    # Request a literal member and copy stdout only. Never unpack paths to disk.
    extract = [tool, "-xOf", str(archive), "--", name] if tar else [
        tool, "x", "-so", "-spd", "-bd", *options, name]
    with _stdout(extract) as stream:
        _copy(stream, output, size)


def import_archive(home: Path, archive: Path) -> tuple[str, Path]:
    unpack = {".zip": _zip, ".7z": _seven}.get(archive.suffix.lower())
    if not unpack or not archive.is_file() or archive.stat().st_size > LIMIT + (16 << 20):
        raise ValueError(INVALID)
    home.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=home) as scratch:
        image = Path(scratch) / "disc"
        unpack(archive.resolve(), image)
        region = lib.verify_image(image)
        with image.open("rb") as stream:
            suffix = ".ciso" if stream.read(4) == b"CISO" else ".iso"
        root = lib.region_home(home, region)
        folder = root / "imports"
        target = folder / (region + suffix)
        if (root.is_symlink() or folder.is_symlink() or target.is_symlink()
                or (target.exists() and target.samefile(archive))):
            raise ValueError(UNSAFE)
        folder.mkdir(parents=True, exist_ok=True)
        image.replace(target)
        return region, target
