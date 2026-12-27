"""Archive import uses the normal revision check before replacing a playable disc."""
import hashlib
import io
import os
from pathlib import Path
import shutil
import stat
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "launcher"))
import disc_archive as archive
import library as lib


def disc(region, compressed=False):
    data = bytearray(65536)
    data[:6] = data[2048:2054] = region.encode()
    data[28:32] = bytes.fromhex("c2339f3d")
    struct.pack_into(">I", data, 0x420, 2048)
    if not compressed:
        return data
    return struct.pack("<4sIB", b"CISO", len(data), 1).ljust(0x8000, b"\0") + data


class DiscArchives(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.home = self.root / "library"
        self.path = self.root / "disc.ZIP"
        revisions = {k: (6, hashlib.sha1(k.encode()).hexdigest()) for k in lib.DISCS}
        for field, value in (("DISCS", revisions), ("DISC_SIZE", 65536)):
            swap = patch.object(lib, field, value)
            swap.start()
            self.addCleanup(swap.stop)

    def pack(self, name, data, *other):
        with zipfile.ZipFile(self.path, "w", zipfile.ZIP_DEFLATED) as z:
            z.writestr(name, data)
            for key in other:
                z.writestr(key, data)

    def test_disc_name_comes_from_verified_contents(self):
        for region, compressed in ((lib.USA, False), (lib.PAL, True)):
            raw = disc(region, compressed)
            self.pack("Folder/a game (1).ISO", raw, "note.txt")
            before = self.path.read_bytes()
            key, image = archive.import_archive(self.home, self.path)
            self.assertEqual(key, region)
            target = lib.region_home(self.home, key) / "imports" / (key + (".ciso" if compressed else ".iso"))
            self.assertEqual(image, target)
            self.assertEqual(image.read_bytes(), raw)
            self.assertEqual(self.path.read_bytes(), before)
            self.assertEqual(list(target.parent.iterdir()), [target])

    def test_selection_rejects_bad_names_links_and_multiple_members(self):
        symlink = zipfile.ZipInfo("link.iso")
        symlink.external_attr = (stat.S_IFLNK | 0o777) << 16
        for name in ("../escape.iso", "/root.iso", "c:/disc.iso", "bad\\path.iso",
                     "@files.iso", "-so.iso", "*.iso", "setup.exe", symlink):
            with self.subTest(name=name):
                self.pack(name, disc(lib.USA))
                with self.assertRaises(ValueError):
                    archive.import_archive(self.home, self.path)
        self.pack("usa.iso", disc(lib.USA), "another.ciso")
        with self.assertRaises(ValueError):
            archive.import_archive(self.home, self.path)
        self.assertFalse(any(self.home.iterdir()))

    def test_failure_does_not_replace_old_game(self):
        target = self.home / "imports" / "GS9E6S.iso"
        target.parent.mkdir(parents=True)
        target.write_bytes(b"old")
        damaged = disc(lib.USA)
        damaged[2048] ^= 1
        self.pack("wrong.iso", damaged)
        with self.assertRaisesRegex(ValueError, "main.dol"):
            archive.import_archive(self.home, self.path)
        self.pack("game.iso", disc(lib.USA))
        with patch.object(archive, "LIMIT", 65535), self.assertRaises(ValueError):
            archive.import_archive(self.home, self.path)
        with patch.object(os, "fsync", side_effect=OSError), self.assertRaises(OSError):
            archive.import_archive(self.home, self.path)
        self.assertEqual(target.read_bytes(), b"old")
        self.assertEqual(list(self.home.iterdir()), [target.parent])

    def test_output_limits_and_late_error(self):
        for size in (1, 3):
            with tempfile.TemporaryDirectory() as work, self.assertRaises(ValueError):
                archive._copy(io.BytesIO(b"ab"), Path(work) / "disc", size)
        # A decompressor can report a bad checksum after writing the last byte.
        with self.assertRaises(ValueError):
            with archive._stdout([sys.executable, "-c", "print(42); raise SystemExit(2)"]) as stdout:
                self.assertEqual(stdout.read().strip(), b"42")

    def test_7z_real_tool(self):
        tool = shutil.which("7zz") or shutil.which("7z")
        if not tool:
            self.skipTest("7-Zip required to create a test archive")
        source = self.root / "game (Europe).ciso"
        raw = disc(lib.PAL, True)
        source.write_bytes(raw)
        package = self.root / "game.7z"
        subprocess.run([tool, "a", "-t7z", package, source.name], cwd=self.root, check=True,
                       stdout=subprocess.DEVNULL)
        with patch.object(archive, "_tool", return_value=(tool, False)):
            self.assertEqual(archive.import_archive(self.home, package)[1].read_bytes(), raw)
        tar = shutil.which("bsdtar")
        if tar:
            with patch.object(archive, "_tool", return_value=(tar, True)):
                self.assertEqual(archive.import_archive(self.home, package)[1].read_bytes(), raw)


if __name__ == "__main__":
    unittest.main()
