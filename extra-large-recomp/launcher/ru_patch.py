"""Rebuild the verified Russian overlay from a GS9E6S ISO or CISO."""
import contextlib
import hashlib
import io
import os
from pathlib import Path
import struct
import sys
import tempfile
import zipfile
import zlib

import library

PATCH_SHA256 = "b390fbd408b6ce83756e3c6fa1151f3d679a5e106bbba36b43c6a6b8db224926"
LIMIT = 8 << 20
INVALID = "Выберите актуальный Shrek-RU-patch.zip без изменений."
SOURCE = "Данные диска не совпадают с GS9E6S."
MISMATCH = "Не удалось точно восстановить перевод. Проверьте версию zlib."
FST_SHA256 = "ef95d5e1b895c4d4805edd7ab9cc46af7d8cb2ed61d6627c5a2a7c707adb9499"
HEADER = struct.Struct(">II32s32sI")  # Disc offset, size, input/output SHA-256, changes
CHANGE = struct.Struct(">4I")  # Directory field, output start/end, inflated XOR length


def _verified_bytes(archive):
    with archive.open("rb") as stream:
        data = stream.read(LIMIT + 1)
    if len(data) <= LIMIT and hashlib.sha256(data).hexdigest() == PATCH_SHA256:
        return data
    return None


def is_patch(archive: Path) -> bool:
    return _verified_bytes(archive) is not None


@contextlib.contextmanager
def disc_image(image):
    library.verify_image(image)
    from dol import DiscImage  # Loaded from the bundled runtime by verify_image.
    disc = DiscImage(image)
    with contextlib.closing(disc.f):
        offset, size = struct.unpack(">II", disc.read(0x424, 8))
        if (offset, size) != (0x20440, 1088):
            raise ValueError(SOURCE)
        fst = disc.read(offset, size)
        if hashlib.sha256(fst).hexdigest() != FST_SHA256:
            raise ValueError(SOURCE)
        yield disc, fst


def xor_data(base, delta):
    # Changes are relative to the inflated entry. Added bytes have a zero base.
    n = len(delta)
    return (int.from_bytes(base[:n], "little") ^ int.from_bytes(delta, "little")).to_bytes(n, "little")


def rebuild(disc, delta):
    offset, size, before, after, count = HEADER.unpack_from(delta)
    raw = bytearray(disc.read(offset, size))
    if hashlib.sha256(raw).digest() != before:
        raise ValueError(SOURCE)
    pos = HEADER.size
    for _ in range(count):
        field, start, end, length = CHANGE.unpack_from(delta, pos)
        pos += CHANGE.size
        old, _, packed = struct.unpack_from(">III", raw, field)
        data = xor_data(zlib.decompress(raw[old:old + packed]), delta[pos:pos + length])
        pos += length
        blob = zlib.compress(data, 9)
        if len(blob) > end - start:
            raise ValueError(MISMATCH)
        raw[start:end] = blob.ljust(end - start, b"\xa5")
        struct.pack_into(">5I", raw, field, start, length, len(blob), 1, zlib.crc32(data) ^ 0xffffffff)
    if pos != len(delta) or hashlib.sha256(raw).digest() != after:
        raise ValueError(MISMATCH)
    return raw


def install_ru_patch(home: Path, image: Path, archive: Path) -> str:
    # Verify the exact bytes being parsed before trusting any offsets or lengths.
    data = _verified_bytes(archive)
    if data is None:
        raise ValueError(INVALID)
    if archive.resolve().is_relative_to((home / "mods/ru").resolve()):
        raise ValueError("Выберите отдельную библиотеку и ZIP вне папки перевода.")
    with tempfile.TemporaryDirectory(dir=home) as scratch:
        local = Path(scratch) / "Shrek-RU-local.zip"
        with disc_image(image) as (disc, _), zipfile.ZipFile(io.BytesIO(data)) as patch:
            with zipfile.ZipFile(local, "w") as out:
                for name in library.RU_FILES:
                    out.writestr(name, rebuild(disc, patch.read(name + ".delta")))
                out.writestr("cinema.bin", patch.read("cinema.bin"))
        return library.install_ru(home, local)


if __name__ == "__main__":
    try:
        print("SHA-256", install_ru_patch(*map(Path, sys.argv[1:])))
    except (ValueError, OSError, ImportError, zipfile.BadZipFile) as err:
        from english import TEXT
        message = str(err)
        raise SystemExit(TEXT.get(message, message) if os.getenv("SHREK_UI", "en") == "en" else message)
