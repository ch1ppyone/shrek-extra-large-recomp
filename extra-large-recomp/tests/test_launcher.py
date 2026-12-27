"""Run from extra-large-recomp with python3 -m unittest discover -s tests."""
import hashlib
import os
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

os.environ["QT_QPA_PLATFORM"] = "offscreen"
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "launcher"))
from launcher import QApplication, Launcher
from theme import Cover
from PyQt6.QtGui import QImage, QColor
import library as lib


def blank_card():
    raw = bytearray(524288)
    raw[34:36] = b"\0\4"
    for start, n, checksum in ((0, 508, 508), (8192, 8188, 16380), (24580, 8188, 24576)):
        total = sum(struct.unpack_from(f">{n//2}H", raw, start))
        struct.pack_into(">HH", raw, checksum, total & 65535, (n//2 * 65535 - total) & 65535)
    return raw


def russian_zip(source, extra="cinema.bin", compression=zipfile.ZIP_STORED):
    digest = hashlib.sha256()
    with zipfile.ZipFile(source, "w", compression) as archive:
        for name in (*lib.RU_FILES, extra):
            archive.writestr(name, name)
        for name in sorted(archive.namelist()):
            raw = name.encode("ascii")
            digest.update(raw + b"\0" + struct.pack(">I", len(raw)) + raw)
    return digest.hexdigest()


class LauncherTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = QApplication([])

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_languages(self):
        w = Launcher(self.root)
        self.assertEqual((w.lang.currentText(), w.play.text(), w.game_lang.currentData()), ("English", "▶   Play", "en"))
        self.assertEqual(w.aspect.currentText(), "4:3")
        w.aspect.setCurrentText("16:9")
        w.lang.setCurrentIndex(0)
        self.assertEqual(w.play.text(), "▶   Играть")
        self.assertEqual(w.game_lang.currentData(), "en")
        w.slot.setCurrentIndex(2)
        w.close()
        w = Launcher(self.root)
        self.assertEqual((w.lang.currentText(), w.slot.currentText()), ("Русский", "Карта 3"))
        self.assertEqual(w.aspect.currentText(), "16:9")
        if w.game_lang.count() == 2:
            w.game_lang.setCurrentIndex(1)
            w.lang.setCurrentIndex(1)
            self.assertEqual(w.game_lang.currentData(), "ru")
            self.assertIn("Partial", w.language_note.text())
        w.close()

    def test_artwork_and_tabs(self):
        w = Launcher(self.root)
        self.addCleanup(w.close)
        w.show()
        cover = w.findChild(Cover)
        self.assertFalse(cover.logo.isNull() or cover.scene.isNull() or w.windowIcon().isNull())
        self.assertFalse(w.history.isEnabled())
        self.assertEqual(w.history.placeholderText(), "No backups yet")
        lib.write_file(w.card, blank_card())
        lib.backup(w.card)
        for language in (0, 1):
            w.lang.setCurrentIndex(language)
            self.assertTrue(w.history.isEnabled() and w.history.currentData())
            self.assertEqual(w.card_info.toolTip(), str(w.card))
            for idx in range(w.tabs.count()):
                w.tabs.setCurrentIndex(idx)
                self.app.processEvents()
                self.assertFalse(w.tabs.tabIcon(idx).isNull())
                self.assertTrue(w.tabs.currentWidget().isVisible())
                self.assertTrue(w.play.isVisible() and w.slot.isVisible() and w.lang.isVisible())

    def test_wide_launch(self):
        for wide in (False, True):
            w = Launcher(self.root)
            w.aspect.setCurrentText("16:9" if wide else "4:3")
            with patch.object(w, "refresh_game", return_value=True), patch.object(w.proc, "start") as launch:
                w.start("game")
                self.assertEqual("--widescreen" in launch.call_args.args[1], wide)
            w.action = ""
            w.close()

    def test_optional_msaa_lighting_surround_and_360(self):
        for index, aa in enumerate(["—", "MSAA 2×", "MSAA 4×", "MSAA 8×"]):
            w = Launcher(self.root)
            self.assertEqual(w.pixel.isChecked(), index > 1)
            self.assertEqual(w.surround.isChecked(), index > 1)
            w.options["aa"].setCurrentText(aa)
            if index:
                w.options["refresh"].setCurrentText("360")
                w.pixel.setChecked(True)
                w.surround.setChecked(True)
            w.close()
            w = Launcher(self.root)
            with patch.object(w, "refresh_game", return_value=True), patch.object(w.proc, "start") as launch:
                w.start("game")
                args = launch.call_args.args[1]
                env = w.proc.processEnvironment()
                self.assertEqual(env.value("GCN_AUDIO_CHANNELS"), "6" if index else "")
                self.assertEqual("--refresh=360" in args, bool(index))
                self.assertEqual("--lighting=pixel" in args, bool(index))
                self.assertEqual([a for a in args if a.startswith("--aa=")],
                                 [f"--aa=msaa{2**index}"] if index else [])
            w.action = ""
            w.close()

    def test_presentation_and_controller(self):
        w = Launcher(self.root)
        w.settings.setValue("widescreen", True)
        w = Launcher(self.root)
        self.assertEqual(w.aspect.currentText(), "16:9")
        for key, text in (("aspect","21:9"), ("refresh","144"), ("aa","FXAA"), ("filter","8x")):
            w.options[key].setCurrentText(text)
        w.fast.setChecked(True)
        w.settings.setValue("pad/deadzone", 0)
        w.settings.setValue("pad/c_deadzone", 99999)
        w.settings.setValue("pad/buttons", "x,a,b,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,lefttrigger,righttrigger")
        w.close()
        w = Launcher(self.root)
        with patch.object(w, "refresh_game", return_value=True), patch.object(w.proc, "start") as launch:
            w.start("game")
            args = launch.call_args.args[1]
            for option in ("--aspect=21:9", "--refresh=144", "--aa=fxaa", "--filter=8x", "--fast-load"):
                self.assertIn(option, args)
            self.assertNotIn("--widescreen", args)
            env = w.proc.processEnvironment()
            self.assertEqual(env.value("GCN_PAD_DEADZONE"), "0")
            self.assertEqual(env.value("GCN_PAD_C_DEADZONE"), "1000")
            self.assertTrue(env.value("GCN_PAD_BUTTONS").startswith("x,a,"))
        w.action = ""
        w.close()

    def test_first_build(self):
        w = Launcher(self.root)
        path = self.root / "Game Image.iso"
        with patch("launcher.QFileDialog.getOpenFileName",return_value=(str(path), "")), \
                patch.object(w, "refresh_game", return_value=True), \
                patch.object(lib, "DEV_BUILD", self.root), patch.object(w, "start") as start:
            w.browse()
            start.assert_called_once_with("build")
            start.reset_mock()
            (self.root/lib.EXE).touch()
            w.browse()
            start.assert_not_called()
        w.close()

    def test_russian_card_preview(self):
        raw = blank_card()
        raw[40960:40992] = b"SHREK RAZMER XL\0" + "ШРЕК РАЗМЕР XL".encode("cp1251") + bytes(2)
        raw[40992:41001] = b"'\xdf\xc8K 0/50"
        def directory(offset, counter, block):
            raw[offset:offset+12] = b"GS9E6S\xff\0'\xdf\xc8K"
            struct.pack_into(">HH", raw, offset+54, block, 1)
            struct.pack_into(">H", raw, offset+8186, counter)
            total = sum(struct.unpack_from(">4094H", raw, offset))
            sums = total, 4094 * 65535 - total
            struct.pack_into(">HH", raw, offset+8188, *((s & 65535) % 65535 for s in sums))

        w = Launcher(self.root)
        self.addCleanup(w.close)
        directory(8192, 65535, 65)
        directory(16384, 0, 5)
        lib.write_file(w.card, raw)
        w.refresh_card()
        self.assertEqual(w.card_preview.text(), "ШРЕК РАЗМЕР XL · ЁЖИК")
        self.assertEqual(w.card.read_bytes(), raw)
        raw[16384] ^= 1
        lib.write_file(w.card, raw)
        self.assertEqual(lib.card_preview(w.card), "")  # older, out of bounds
        raw[16384] ^= 1
        raw[40992] = 0xff
        lib.write_file(w.card, raw)
        self.assertEqual(lib.card_preview(w.card), "")  # inconsistent name
        w.slot.setCurrentIndex(1)
        self.assertTrue(w.card_preview.isHidden())

    def test_card_manager_return(self):
        w = Launcher(self.root)
        self.addCleanup(w.close)
        for language, message in ((1, "Card full"), (0, "Карта заполнена")):
            w.lang.setCurrentIndex(language)
            w.action = "game"
            w.finished(42)
            self.assertEqual(w.tabs.currentIndex(), 3)
            self.assertIn(message, w.status.text())
            self.assertFalse(w.action)
        w.action = "build"
        w.finished(42)
        self.assertEqual(w.tabs.currentIndex(), 4)

    def test_russian_zip_and_preferences(self):
        source = self.root / "translation.zip"
        digest = russian_zip(source)
        target = self.root / "mods/ru"
        with patch.object(lib, "RU", self.root / "missing"), patch.object(lib, "RU_PACK_SHA256", digest):
            w = Launcher(self.root)
            self.assertEqual(w.game_lang.count(), 1)
            lib.install_ru(self.root, source)
            w.refresh_ru()
            self.assertEqual((w.ru, w.game_lang.currentData()), (target, "en"))
            self.assertEqual((target / "manifest.txt").read_text().splitlines(),
                             [f"shrek/media/{name}" for name in lib.RU_FILES])
            self.assertEqual((target / "cinema.bin").read_bytes(), b"cinema.bin")
            w.game_lang.setCurrentIndex(1)
            w.close()
            previous = target.parent / ".ru-rollback-test/previous"
            previous.parent.mkdir()
            target.rename(previous)
            w = Launcher(self.root)
            self.assertEqual((w.ru, w.game_lang.currentData()), (target, "ru"))
            w.close()
            old = target.with_suffix(".old")
            old.mkdir()
            (old / "user-file").touch()
            russian_zip(source, compression=zipfile.ZIP_DEFLATED)
            self.assertEqual(lib.install_ru(self.root, source), digest)
            self.assertTrue((old / "user-file").is_file())
            (target / "user-file").touch()
            with self.assertRaises(ValueError):
                lib.install_ru(self.root, source)
            self.assertTrue((target / "user-file").is_file())
        with patch.object(lib, "RU", self.root / "fallback"):
            lib.RU.mkdir()
            for name in ("manifest.txt", "english.lmp", "menus.lmp"):
                (lib.RU / name).touch()
            self.assertEqual(lib.russian_mod(self.root), target)
            (target / "cinema.bin").unlink()
            self.assertEqual(lib.russian_mod(self.root), lib.RU)

    def test_russian_zip_rejected_or_interrupted(self):
        source = self.root / "translation.zip"
        target = self.root / "mods/ru"
        target.mkdir(parents=True)
        current = target / "cinema.bin"
        current.write_bytes(b"previous")
        for extra in ("../escape", "cinema.bin"):
            digest = russian_zip(source, extra)
            with self.assertRaises(ValueError):
                lib.install_ru(self.root, source)
            with patch.object(lib, "RU_PACK_SHA256", digest):
                if extra == "../escape":
                    with self.assertRaises(ValueError):
                        lib.install_ru(self.root, source)
                else:
                    rename = Path.rename
                    def fail_publish(path, dest):
                        if dest == target and path.name == "ru":
                            raise OSError("failed to publish")
                        return rename(path, dest)
                    with patch.object(Path, "rename", fail_publish), self.assertRaises(OSError):
                        lib.install_ru(self.root, source)
            self.assertEqual(current.read_bytes(), b"previous")
            self.assertEqual(list(target.parent.iterdir()), [target])

    def test_disc_errors(self):
        w = Launcher(self.root)
        w.image = self.root / "wrong.iso"
        w.image.write_bytes(b"GS9E6S")
        self.assertFalse(w.refresh_game())
        self.assertFalse(w.play.isEnabled())
        self.assertIn("too short", w.disc.text())
        w.image.write_bytes(b"CISO" + b"\0" * 32764)
        self.assertFalse(w.refresh_game())
        w.close()

    def test_import_preserves_existing_disc(self):
        source, target = self.root / "source.rvz", self.root / lib.IMPORTED_ISO
        header = bytearray(0x5E)
        header[:4] = b"RVZ\x01"
        struct.pack_into(">QQ", header, 0x24, lib.DISC_SIZE, len(header))
        header[0x58:] = b"GS9E6S"
        source.write_bytes(header)
        target.write_bytes(b"old ISO")

        def partial(cmd, **kwargs):
            self.assertEqual(cmd[1:4], ["disc", "convert", source])
            cmd[-1].write_bytes(b"short")

        with patch.object(lib.shutil, "disk_usage") as usage, patch.object(lib.subprocess, "run", partial):
            usage.return_value.free = lib.DISC_SIZE - 1
            with self.assertRaisesRegex(ValueError, "свободного места"):
                lib.import_disc(self.root, source)
            usage.return_value.free = lib.DISC_SIZE
            with self.assertRaisesRegex(ValueError, "короткий"):
                lib.import_disc(self.root, source)
            with patch.object(lib, "verify_image"), patch.object(lib.os, "fsync", side_effect=OSError):
                with self.assertRaises(OSError):
                    lib.import_disc(self.root, source)
        self.assertEqual(source.read_bytes(), header)
        self.assertEqual(target.read_bytes(), b"old ISO")
        self.assertEqual(set(self.root.iterdir()), {source, target})

    def test_card_roundtrip(self):
        src, card = self.root / "src.raw", self.root / "slot1/saves/memcard_a.raw"
        src.write_bytes(blank_card())
        lib.restore(src, card)
        lib.backup(card)
        lib.backup(card)
        history, = (self.root / "slot1/backups").glob("*.raw")
        self.assertEqual(history.stem, hashlib.sha256(src.read_bytes()).hexdigest())
        damaged = bytearray(src.read_bytes())
        damaged[34] = 3
        src.write_bytes(damaged)
        with self.assertRaises(ValueError):
            lib.restore(src, card)
        self.assertEqual(card.read_bytes(), blank_card())
        changed = blank_card()
        changed[-1] = 25
        history.write_bytes(changed)
        with self.assertRaises(ValueError):
            lib.restore(history, card)
        self.assertEqual(card.read_bytes(), blank_card())

    def test_hd(self):
        path = self.root / "hd.zip"
        name = "0123456789abcdef-14-2x1-1"
        im = QImage(8, 4, QImage.Format.Format_RGBA8888)
        im.fill(QColor(204, 102, 51, 85))
        f = self.root / "src.png"
        self.assertTrue(im.save(str(f)))
        with zipfile.ZipFile(path, "w") as archive:
            archive.write(f, name + ".png")
        sha = lib.install_hd(self.root, path)
        self.assertEqual(sha, hashlib.sha256(path.read_bytes()).hexdigest())
        rgba = self.root / "hd" / (name + ".rgba")
        expected = bytes.fromhex("cc663355") * 32
        self.assertEqual(rgba.read_bytes(), expected)
        for key in ("../" + name, name.replace("2x1", "1x1"), name + "-junk"):
            with zipfile.ZipFile(path, "w") as archive:
                archive.write(f, key + ".png")
            with self.assertRaises(ValueError):
                lib.install_hd(self.root, path)
            self.assertEqual(rgba.read_bytes(), expected)


if __name__ == "__main__":
    unittest.main()
