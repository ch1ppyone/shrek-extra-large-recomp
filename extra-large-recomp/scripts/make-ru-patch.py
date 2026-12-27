#!/usr/bin/env python3
"""Build a release delta from the developer's disc and verified local overlay."""
import argparse
import hashlib
import io
from pathlib import Path
import struct
import sys
import zipfile
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "launcher"))
import library
import ru_patch as patch


def locations(fst):
    count = struct.unpack_from(">I", fst, 8)[0]
    for pos in range(12, count * 12, 12):
        key, offset, size = struct.unpack_from(">3I", fst, pos)
        if key >> 24 == 0:
            name = fst[12 * count + key:].split(b"\0", 1)[0].decode("ascii")
            yield name, (offset, size)


def make_delta(disc, offset, size, target):
    source = disc.read(offset, size)
    if len(source) != size or len(target) != size or source[:8] != target[:8]:
        raise ValueError(patch.SOURCE)
    count, magic = struct.unpack_from(">II", source)
    if magic != 0xAAC90001 or (count + 1) * 128 > size:
        raise ValueError(patch.SOURCE)
    records = {i * 128 + 108: struct.unpack_from(">5I", source, i * 128 + 108)
               for i in range(1, count + 1)}
    changes = []
    for field, info in records.items():
        old, _, packed, flags, _ = info
        out = struct.unpack_from(">5I", target, field)
        if info == out:
            continue
        start, length, stored, new_flags, _ = out
        if flags != 1 or new_flags != 1:
            raise ValueError("Expected a compressed LMP entry")
        end = min((entry[0] for entry in records.values() if entry[0] > old), default=size)
        original = zlib.decompress(source[old:old + packed])
        translated = zlib.decompress(target[start:start + stored])
        changes.append(patch.CHANGE.pack(field, start, end, length) + patch.xor_data(original, translated))
    header = patch.HEADER.pack(offset, size, hashlib.sha256(source).digest(),
                               hashlib.sha256(target).digest(), len(changes))
    delta = header + b"".join(changes)
    if not changes or patch.rebuild(disc, delta) != target:
        raise ValueError(patch.MISMATCH)
    return delta


def build(image, overlay):
    payload = io.BytesIO()
    digest = hashlib.sha256()
    with patch.disc_image(image) as (disc, fst), zipfile.ZipFile(payload, "w") as out:
        files = dict(locations(fst))
        for name in library.RU_ASSETS:
            raw = (overlay / name).read_bytes()
            digest.update(name.encode("ascii") + b"\0" + struct.pack(">I", len(raw)))
            digest.update(raw)
            if name != "cinema.bin":
                raw = make_delta(disc, *files[name], raw)
                name += ".delta"
            # Explicit metadata makes repeated builds deterministic across hosts.
            entry = zipfile.ZipInfo(name)
            entry.create_system = 3
            out.writestr(entry, raw, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    if digest.hexdigest() != library.RU_PACK_SHA256:
        raise ValueError("Local overlay does not match RU_PACK_SHA256")
    if payload.tell() > patch.LIMIT:
        raise ValueError("Patch exceeds the launcher download limit")
    return payload.getvalue()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image", type=Path)
    parser.add_argument("--overlay", type=Path, default=library.RU)
    parser.add_argument("--output", type=Path,
                        default=library.ROOT / "workspace/builds/build/Shrek-RU-patch.zip")
    args = parser.parse_args()
    if args.output.suffix.lower() != ".zip" or args.output.resolve() == args.image.resolve():
        parser.error("Choose a separate output ZIP")
    result = build(args.image, args.overlay)
    library.write_file(args.output, result)
    print(args.output, len(result), hashlib.sha256(result).hexdigest())
