"""Use SHREK_TEST_DISC / SHREK_TEST_PAL for local discs, SHREK_TEST_RELEASE_DIR for upgrades."""
import hashlib
import os
from pathlib import Path
import runpy
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile
import zlib

PORT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PORT / "launcher"))
import library
import ru_patch as patch

builder = runpy.run_path(str(PORT / "scripts/make-ru-patch.py"))
PATCH = Path(os.environ.get("SHREK_TEST_PATCH", PORT.parent / "workspace/builds/build/Shrek-RU-patch.zip"))


def lmp(offset, text):
    raw = bytearray(b"\xa5" * 8192)
    blob = zlib.compress(text, 9)
    struct.pack_into(">II", raw, 0, 1, 0xaac90001)
    raw[128:130] = b"x\0"
    struct.pack_into(">5I", raw, 236, offset, len(text), len(blob), 1, zlib.crc32(text) ^ 0xffffffff)
    raw[offset:offset + len(blob)] = blob
    return raw


class DeltaTests(unittest.TestCase):
    def test_resize_and_relocate(self):
        source = lmp(0x1000, b"example")
        disc = type("Disc", (), {"read": lambda _, off, size: source[off:off+size]})()
        for offset, text in [(0x1000, b"short"), (0x100, os.urandom(6000))]:
            target = lmp(offset, text)
            delta = builder["make_delta"](disc, 0, len(source), target)
            self.assertEqual(patch.rebuild(disc, delta), target)
            with self.assertRaisesRegex(ValueError, "zlib"):
                patch.rebuild(disc, delta[:-1] + bytes([delta[-1] ^ 1]))
        source[-1] ^= 1
        with self.assertRaisesRegex(ValueError, "регион"):
            patch.rebuild(disc, delta)

    def test_invalid_archive_before_disc(self):
        with tempfile.TemporaryDirectory() as tmp:
            home = Path(tmp)
            path = home / PATCH.name
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr("../bad", b"no")
            self.assertFalse(patch.is_patch(path))
            with self.assertRaisesRegex(ValueError, "Shrek-RU-patch"):
                patch.install_ru_patch(home, home / "missing.iso", path)
            self.assertEqual(list(home.iterdir()), [path])


def make_ciso(iso, ciso):
    block = 2 << 20
    blank = bytes(block)
    header = bytearray(0x8000)
    struct.pack_into("<4sI", header, 0, b"CISO", block)
    with iso.open("rb") as source, ciso.open("wb") as target:
        target.write(header)
        for i, data in enumerate(iter(lambda: source.read(block), b"")):
            data = data.ljust(block, b"\0")
            if data != blank:
                header[8 + i] = 1
                target.write(data)
        target.seek(0)
        target.write(header)


class LocalDiscTests(unittest.TestCase):
    def install_release_if_available(self, home, image, pal=False):
        folder = os.getenv("SHREK_TEST_RELEASE_DIR")
        if not folder:
            return
        archive = Path(folder) / ("Shrek-RU-PAL-patch.zip" if pal else "Shrek-RU-patch.zip")
        self.assertEqual(hashlib.sha256(archive.read_bytes()).hexdigest(),
                         patch.PAL_PATCH_SHA256 if pal else patch.PATCH_SHA256)
        self.assertEqual(patch.install_ru_patch(home, image, archive),
                         library.RELEASE_PAL_PACK_SHA256 if pal else library.RELEASE_RU_PACK_SHA256)
        if shutil.which("javac") and shutil.which("java"):
            subprocess.run([*self.java(home), *(["--pal"] if pal else []), image, archive, home], check=True)

    @unittest.skipUnless(os.getenv("SHREK_TEST_PAL"), "Requires a local GS9P6S image")
    def test_pal_region(self):
        image = Path(os.environ["SHREK_TEST_PAL"]).resolve()
        pal = Path(os.getenv("SHREK_TEST_PAL_PATCH", PATCH.with_name("Shrek-RU-PAL-patch.zip")))
        with zipfile.ZipFile(pal) as archive:
            self.assertEqual(sorted(archive.namelist()), [name + ".delta" for name in library.RU_ASSETS])
            self.assertEqual(sum(patch.HEADER.unpack_from(archive.read(n))[-1] for n in archive.namelist()), 14)
        with tempfile.TemporaryDirectory() as tmp:
            home = Path(tmp)
            self.install_release_if_available(home, image, pal=True)
            self.assertEqual(patch.install_ru_patch(home, image, pal), library.PAL_PACK_SHA256)
            target = home / library.PAL / "mods/ru"
            self.assertFalse((home / "mods").exists())
            self.assertEqual(library.russian_mod(home, library.PAL), target)
            if PATCH.exists():
                with self.assertRaisesRegex(ValueError, "регион"):
                    patch.install_ru_patch(home, image, PATCH)
            if os.getenv("SHREK_TEST_DISC"):
                with self.assertRaisesRegex(ValueError, "регион"):
                    patch.install_ru_patch(home, Path(os.environ["SHREK_TEST_DISC"]), pal)
            self.assert_overlay(target, True)
            if shutil.which("javac") and shutil.which("java"):
                subprocess.run([*self.java(home), "--pal", image, pal, home], check=True)
                self.assert_overlay(home / "ru", True)

    def java(self, home):
        src = PORT / "android/src/dev/ch1ppy/extra"
        subprocess.run(["javac", "--release", "8", "-encoding", "UTF-8", "-d", home,
                        *(src / (n + ".java") for n in ("DiscImage", "RussianPack", "RussianPatch")),
                        PORT / "tests/android/CheckRussianPatch.java"], check=True)
        return ["java", "-ea", "-Xmx48m", "-cp", home, "dev.ch1ppy.extra.CheckRussianPatch"]

    @unittest.skipUnless(os.getenv("SHREK_TEST_DISC"), "Requires a local GS9E6S ISO")
    def test_iso_ciso_and_corruption(self):
        image = Path(os.environ["SHREK_TEST_DISC"]).resolve()
        self.assertTrue(patch.is_patch(PATCH))
        with zipfile.ZipFile(PATCH) as archive:
            self.assertEqual(sorted(archive.namelist()),
                             [name + ".delta" for name in library.RU_ASSETS])
            headers = [patch.HEADER.unpack_from(archive.read(name + ".delta")) for name in library.RU_FILES]
            self.assertEqual(sum(row[-1] for row in headers), 15)
        with tempfile.TemporaryDirectory() as tmp:
            home = Path(tmp)
            self.install_release_if_available(home, image)
            ciso = home / "disc.ciso"
            make_ciso(image, ciso)
            library.write_file(home / "mods/ru/cinema.bin", b"legacy movie overlay")
            for disc in (image, ciso):
                self.assertEqual(patch.install_ru_patch(home, disc, PATCH), library.RU_PACK_SHA256)
                self.assert_overlay(home / "mods/ru")
            if shutil.which("javac") and shutil.which("java"):
                java = self.java(home)
                subprocess.run([*java, ciso, PATCH, home], check=True)
                self.assert_overlay(home / "ru")
            # Only the temporary CISO changes. Its game ID, DOL and FST stay intact.
            with patch.disc_image(ciso) as (disc, _):
                index, within = divmod(headers[0][0], disc.block)
                pos = 0x8000 + disc.map[index] * disc.block + within
            with ciso.open("r+b") as output:
                output.seek(pos)
                output.write(b"\xff")
            with self.assertRaisesRegex(ValueError, "регион"):
                patch.install_ru_patch(home, ciso, PATCH)
            self.assert_overlay(home / "mods/ru")
            if shutil.which("javac") and shutil.which("java"):
                subprocess.run([*java, image, PATCH, home, ciso], check=True)
                self.assert_overlay(home / "ru")

    def assert_overlay(self, folder, pal=False):
        self.assertEqual({p.name for p in folder.iterdir()}, {*library.RU_FILES, "manifest.txt"})
        digest = hashlib.sha256()
        for name in library.RU_ASSETS:
            data = (folder / name).read_bytes()
            digest.update(name.encode("ascii") + b"\0" + struct.pack(">I",len(data)) + data)
        self.assertEqual(digest.hexdigest(), library.PAL_PACK_SHA256 if pal else library.RU_PACK_SHA256)
        self.assertEqual((folder / "manifest.txt").read_bytes(), library.PAL_MANIFEST if pal else library.RU_MANIFEST)


if __name__ == "__main__":
    unittest.main()
