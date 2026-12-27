"""Rebuild the verified Russian overlay from a USA or European ISO or CISO."""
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

PATCH_SHA256 = "42f9aba1fd6848bdfdf76a9a987b373f5605cff0df11c4a5478696f5f618fa7c"
PAL_PATCH_SHA256 = "871f574712ab7d82c4edf277a75183cbbb1a084fe6d7b8425c85a419aa5b390d"
# Local imports also accept the new book layout before the release catalog switches.
LOCAL_PATCH_SHA256 = "d6504ba4d6c6bb285063bb5f4eaa9c96188f2557ec0d37efb473494c3e4b56cc"
LOCAL_PAL_PATCH_SHA256 = "7698e30465fcb2d32fc01aff3a66fff7855ff8cf837b93faca4a9d931b2377a9"
LIMIT = 8 << 20
INVALID = "Выберите актуальный Shrek-RU-patch.zip без изменений."
SOURCE = "Патч не соответствует данным диска. Проверьте регион и образ."
MISMATCH = "Не удалось точно восстановить перевод. Проверьте версию zlib."
FST = {
    library.USA: (1088, "ef95d5e1b895c4d4805edd7ab9cc46af7d8cb2ed61d6627c5a2a7c707adb9499"),
    library.PAL: (2720, "da7fc45e53607a29474c3522b95214ee853feb05eac1ce4ed5f097eb558ead89"),
}
HEADER = struct.Struct(">II32s32sI")  # Disc offset, size, input/output SHA-256, changes
CHANGE = struct.Struct(">4I")  # Directory field, output start/end, inflated XOR length


def _verified_bytes(archive):
    with archive.open("rb") as stream:
        data = stream.read(LIMIT + 1)
    if len(data) <= LIMIT:
        digest = hashlib.sha256(data).hexdigest()
        if digest in (PATCH_SHA256, LOCAL_PATCH_SHA256):
            return library.USA, data
        if digest in (PAL_PATCH_SHA256, LOCAL_PAL_PATCH_SHA256):
            return library.PAL, data
    return None


def is_patch(archive: Path) -> bool:
    return _verified_bytes(archive) is not None


@contextlib.contextmanager
def disc_image(image, region=library.USA):
    if library.verify_image(image) != region:
        raise ValueError(SOURCE)
    length, expected = FST[region]
    from dol import DiscImage  # Loaded from the bundled runtime by verify_image.
    disc = DiscImage(image)
    with contextlib.closing(disc.f):
        offset, size = struct.unpack(">II", disc.read(0x424, 8))
        if (offset, size) != (0x20440, length):
            raise ValueError(SOURCE)
        fst = disc.read(offset, size)
        if hashlib.sha256(fst).hexdigest() != expected:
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
    verified = _verified_bytes(archive)
    if verified is None:
        raise ValueError(INVALID)
    region, data = verified
    if archive.resolve().is_relative_to((library.region_home(home, region) / "mods/ru").resolve()):
        raise ValueError("Выберите отдельную библиотеку и ZIP вне папки перевода.")
    with tempfile.TemporaryDirectory(dir=home) as scratch:
        local = Path(scratch) / "Shrek-RU-local.zip"
        with disc_image(image, region) as (disc, _), zipfile.ZipFile(io.BytesIO(data)) as patch:
            with zipfile.ZipFile(local, "w") as out:
                for name in library.RU_FILES:
                    out.writestr(name, rebuild(disc, patch.read(name + ".delta")))
        return library.install_ru(home, local, region)


if __name__ == "__main__":
    try:
        print("SHA-256", install_ru_patch(*map(Path, sys.argv[1:])))
    except (ValueError, OSError, ImportError, zipfile.BadZipFile) as err:
        from english import TEXT
        message = str(err)
        raise SystemExit(TEXT.get(message, message) if os.getenv("SHREK_UI", "en") == "en" else message)
