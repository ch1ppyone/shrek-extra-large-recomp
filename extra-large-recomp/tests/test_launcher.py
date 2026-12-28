"""Run from extra-large-recomp with python3 -m unittest discover -s tests."""
import hashlib
import json
import os
from pathlib import Path
import runpy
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


def packed_header(disc_id, kind):
    header = bytearray(0x5E)
    header[:4] = kind + b"\x01"
    struct.pack_into(">QQ", header, 0x24, lib.DISC_SIZE, len(header))
    header[0x58:] = disc_id.encode()
    return header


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

    def test_book_prompts(self):
        w = Launcher(self.root)
        self.assertEqual(w.book_prompts.currentText(), "Auto")
        self.assertEqual(w.book_prompts.accessibleName(), "Button prompts")
        bindings = {"A": "Space", "B": "Backspace", "start": "Tab", "X": "1", "Y": "2", "Z": "3", "L": "4", "R": "5"}
        for i, code in enumerate(("auto", "keyboard", "xbox", "playstation", "switch", "original")):
            w.book_prompts.setCurrentIndex(i)
            w.lang.setCurrentIndex(i % 2)
            if code == "keyboard":
                for target, key in bindings.items():
                    w.keys[target].setCurrentText(key)
            w.close()
            w = Launcher(self.root)
            self.assertEqual(w.book_prompts.currentData(), code)
            with patch.object(w, "refresh_game", return_value=True), patch.object(w.proc, "start") as launch:
                w.start("game")
                self.assertEqual(w.proc.processEnvironment().value("GCN_BOOK_PROMPTS"), code)
                if code == "keyboard":
                    self.assertIn("--custom-keyboard", launch.call_args.args[1])
                    controls = (w.card.parent.parent / "launcher-keys.txt").read_text().splitlines()
                    for target, key in bindings.items():
                        self.assertIn(f"{target} = key {key}", controls)
                    w.reset_keys()
            w.action = ""
        self.assertEqual(w.book_prompts.currentText(), "GameCube (original)")
        w.lang.setCurrentIndex(0)
        self.assertEqual(w.book_prompts.currentText(), "GameCube (оригинал)")
        self.assertEqual(w.book_prompts.accessibleName(), "Подсказки кнопок")
        self.assertEqual(w.book_prompts.itemText(1), "Клавиатура")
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

    def test_recomplauncher_disc_argument(self):
        port = Path(__file__).resolve().parents[1]
        root = port.parent if (port.parent / "bootstrap.py").is_file() else port / "packaging"
        profile = json.loads((root / "recomplauncher.json").read_text(encoding="utf-8"))
        start = profile["start"]
        self.assertEqual(start["opens"], "launcher")
        for program in start["program"]:
            self.assertTrue((root / program).is_file())
        setup = runpy.run_path(str(root / "bootstrap.py"))["main"]
        with (patch.dict(setup.__globals__, LAUNCHER=port / "launcher", missing_tools=lambda: []),
              patch.object(sys, "path", sys.path.copy()), patch("launcher.main", return_value=0) as launch):
            for ext in ("ISO", "ciso"):
                disc = self.root / ("Game Image." + ext)
                disc.touch()
                args = [arg.replace("{input:game}", str(disc)) for arg in start["args"]]
                with patch.object(sys, "argv", ["bootstrap.py", *args]):
                    self.assertEqual(setup(), 0)
                    self.assertEqual(sys.argv[1:], [str(disc)])
            self.assertEqual(launch.call_count, 2)
            for args in (["--unknown"], ["missing.iso"], ["--check", str(disc)]):
                with patch.object(sys, "argv", ["bootstrap.py", *args]), self.assertRaises(SystemExit):
                    setup()

    def test_first_build(self):
        w = Launcher(self.root)
        path = self.root / "Game Image.iso"
        path.touch()
        with patch("launcher.QFileDialog.getOpenFileName",return_value=(str(path), "")), \
                patch.object(lib, "verify_image", return_value=lib.USA), \
                patch.object(lib, "DEV_BUILD", self.root), patch.object(w, "start") as start:
            w.browse()
            start.assert_called_once_with("build")
            start.reset_mock()
            (self.root/lib.EXE).write_bytes(b"GS9E6S\0")
            w.browse()
            start.assert_not_called()
        w.close()

    def test_disc_revisions_and_nkit(self):
        size = 65536
        image = self.root / "disc"
        block = bytearray(size)
        block[28:32] = bytes.fromhex("c2339f3d")
        struct.pack_into(">I", block, 0x420, 2048)
        header = bytearray(0x8000)
        struct.pack_into("<4sIB", header, 0, b"CISO", size, 1)
        tail = bytearray(0x240)
        struct.pack_into(">8s4xQ", tail, 0, b"NKIT  v2", size)
        discs = {key: (6, hashlib.sha1(key.encode()).hexdigest()) for key in (lib.USA, lib.PAL)}
        with patch.object(lib, "DISCS", discs), patch.object(lib, "DISC_SIZE", size):
            for key in discs:
                block[:6] = block[2048:2054] = key.encode()
                for data in (block, header + block, header + block + tail):
                    image.write_bytes(data)
                    self.assertEqual(lib.verify_image(image), key)
            for suffix in (tail[:-1], bytes(0x240), tail + b"x"):
                image.write_bytes(header + block + suffix)
                with self.assertRaisesRegex(ValueError, "CISO"):
                    lib.verify_image(image)
            block[:6] = lib.USA.encode()
            image.write_bytes(block)
            with self.assertRaisesRegex(ValueError, "main.dol"):
                lib.verify_image(image)

    def test_switch_regions(self):
        usa, pal = self.root / "USA.iso", self.root / "Europe.ciso"
        usa.touch()
        pal.touch()
        pal_home = self.root / lib.PAL
        us_exe, pal_exe = self.root / lib.EXE, pal_home / lib.EXE
        dev = self.root / "dev"
        lib.write_file(dev / lib.EXE, b"GS9E6S\0")
        us_exe.write_bytes(b"GS9E6S\0")
        lib.write_file(self.root / "hd/SHA256", b"hd")
        with patch.object(lib, "verify_image", side_effect=lambda p: lib.PAL if p == pal else lib.USA), \
                patch.object(lib, "russian_mod", side_effect=lambda home, disc: home / "mods/ru" if disc == lib.USA else None), \
                patch.object(lib, "DEV_BUILD", dev), \
                patch.dict(os.environ, GCN_MOD="ru", GCN_HD_DIR="hd", GCN_LANGUAGE="fr"), \
                patch("launcher.QProcess.start") as launch:
            w = Launcher(self.root)
            w.image = usa
            self.assertTrue(w.refresh_game())
            w.slot.setCurrentIndex(1)
            self.assertEqual(w.card, self.root / "slot2/saves/memcard_a.raw")
            lib.write_file(w.card, blank_card())
            lib.backup(w.card)
            w.refresh_card()
            self.assertEqual(w.history.count(), 1)
            w.game_lang.setCurrentIndex(1)
            w.hd.setChecked(True)
            w.auto.setChecked(True)
            w.image = pal
            self.assertTrue(w.refresh_game())
            self.assertFalse(w.play.isEnabled())
            self.assertEqual(w.binary, dev / lib.PAL / lib.EXE)
            self.assertEqual(w.card, pal_home / "slot1/saves/memcard_a.raw")
            self.assertEqual(w.history.count(), 0)
            self.assertIn("GS9P6S", w.disc.text())
            for button in (w.hd, w.remove):
                self.assertFalse(button.isEnabled())
            for button in (w.get_ru, w.load_ru, w.auto, w.load_hd, w.get_hd):
                self.assertTrue(button.isEnabled())
            self.assertIn(w.get_ru.text(), w.language_note.text())
            self.assertEqual(w.game_lang.findData("ru"), -1)
            self.assertEqual(w.game_lang.currentData(), "en")
            self.assertEqual([w.game_lang.itemData(i) for i in range(w.game_lang.count())], ["en","de","fr","es","it"])
            w.game_lang.setCurrentIndex(2)
            lib.write_file(pal_exe, us_exe.read_bytes())
            w.start("game")
            launch.assert_not_called()
            self.assertFalse(w.card.parent.parent.exists())
            pal_exe.write_bytes(b"GS9P6S\0")
            w.slot.setCurrentIndex(2)
            w.settings.setValue("image", str(pal))
            w.close()
            with patch("releases.pending") as pending:
                w = Launcher(self.root)
                pending.assert_not_called()
            w.start("game")
            self.assertEqual(launch.call_args.args[0], str(pal_exe))
            self.assertEqual(w.proc.processEnvironment().value("GCN_LANGUAGE"), "fr")
            self.assertEqual(w.proc.workingDirectory(), str(pal_home / "slot3"))
            for key in ("GCN_MOD", "GCN_HD_DIR"):
                self.assertFalse(w.proc.processEnvironment().contains(key))
            w.action = ""
            lib.write_file(pal_home / "hd/SHA256", b"pal")
            w.refresh_hd(True)
            w.start("game")
            self.assertEqual(w.proc.processEnvironment().value("GCN_HD_DIR"), str(pal_home / "hd"))
            w.action = ""
            w.hd.setChecked(False)
            w.close()
            w = Launcher(self.root)
            self.assertFalse(w.hd.isChecked())
            w.image = usa
            w.start("game")
            self.assertEqual(launch.call_args.args[0], str(us_exe))
            self.assertEqual(w.proc.workingDirectory(), str(self.root / "slot2"))
            self.assertEqual(w.card.read_bytes(), blank_card())
            self.assertEqual(w.history.count(), 1)
            self.assertTrue(w.auto.isChecked())
            self.assertEqual(w.proc.processEnvironment().value("GCN_MOD"), str(self.root / "mods/ru"))
            self.assertEqual(w.proc.processEnvironment().value("GCN_HD_DIR"), str(self.root / "hd"))
            self.assertFalse(w.proc.processEnvironment().contains("GCN_LANGUAGE"))
            w.action = ""
            w.close()

    def test_pal_sixth_language(self):
        image = self.root / "pal.ciso"
        image.touch()
        pal = self.root / lib.PAL
        lib.write_file(pal / lib.EXE, b"GS9P6S\0")
        ru = pal / "mods/ru"
        with patch.object(lib, "verify_image", return_value=lib.PAL), patch("launcher.QProcess.start"):
            w = Launcher(self.root)
            w.image = image
            w.refresh_game()
            self.assertEqual(w.game_lang.count(), 5)
            for name in lib.RU_FILES:
                lib.write_file(ru / name, b"placeholder")
            lib.write_file(ru / "manifest.txt", lib.RU_MANIFEST)
            w.refresh_ru()
            self.assertEqual(w.game_lang.count(), 5)
            lib.write_file(ru / "manifest.txt", lib.PAL_MANIFEST)
            w.refresh_ru()
            self.assertEqual(w.game_lang.count(), 6)
            self.assertEqual(w.game_lang.itemText(5), "Русский")
            self.assertEqual(w.game_lang.currentData(), "en")
            w.settings.setValue("image", str(image))
            w.game_lang.setCurrentIndex(5)
            w.close()
            w = Launcher(self.root)
            self.assertEqual(w.game_lang.currentData(), "ru")
            w.start("game")
            self.assertEqual(w.proc.processEnvironment().value("GCN_MOD"), str(ru))
            self.assertEqual(w.proc.processEnvironment().value("GCN_LANGUAGE"), "en")
            w.action = ""
            (ru / "menus.lmp").unlink()
            w.start("game")
            self.assertEqual((w.game_lang.count(), w.game_lang.currentData()), (5, "en"))
            self.assertFalse(w.proc.processEnvironment().contains("GCN_MOD"))
            w.action = ""
            w.close()

    def test_separate_builds(self):
        image = self.root / "disc with spaces.ciso"
        for disc_id, home in ((lib.USA, self.root), (lib.PAL, self.root / lib.PAL)):
            build = home / "build"
            lib.write_file(build / lib.EXE, disc_id.encode() + b"\0")
            with patch.object(lib, "verify_image", return_value=disc_id), patch.object(lib.subprocess, "run") as run:
                lib.prepare(self.root, image)
                args = run.call_args_list[0].args[0]
                self.assertEqual(args[args.index("-B")+1], build)
                self.assertIn(f"-DGAME_ISO={image}", args)
                self.assertFalse(any("SHREK_SYMBOLS" in str(a) for a in args))
                (build / lib.EXE).write_bytes(b"wrong region")
                with self.assertRaises(ValueError):
                    lib.prepare(self.root, image)
        self.assertEqual((self.root / lib.EXE).read_bytes(), b"GS9E6S\0")
        self.assertEqual((self.root / lib.PAL / lib.EXE).read_bytes(), b"GS9P6S\0")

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
        with patch.object(lib, "RU", self.root / "missing"), patch.object(lib, "MOVIE_SHA256", digest):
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
            self.assertEqual(lib.russian_mod(self.root), target)
            (target / "menus.lmp").unlink()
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
            with patch.object(lib, "MOVIE_SHA256", digest):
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
        header = packed_header(lib.USA, b"RVZ")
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
            with patch.object(lib, "verify_image", return_value=lib.USA), patch.object(lib.os, "fsync", side_effect=OSError):
                with self.assertRaises(OSError):
                    lib.import_disc(self.root, source)
        self.assertEqual(source.read_bytes(), header)
        self.assertEqual(target.read_bytes(), b"old ISO")
        self.assertEqual(set(self.root.iterdir()), {source, target})

    def test_import_regions(self):
        def convert(cmd, **kwargs):
            cmd[-1].write_bytes(b"converted")

        with patch.object(lib.shutil, "disk_usage") as usage, patch.object(lib.subprocess, "run", convert):
            usage.return_value.free = lib.DISC_SIZE
            for kind in (b"RVZ", b"WIA"):
                for key, target in ((lib.USA, "GS9E6S.iso"), (lib.PAL, "GS9P6S/GS9P6S.iso")):
                    source = self.root / ("disc." + kind.decode().lower())
                    source.write_bytes(packed_header(key, kind))
                    self.assertEqual(lib.packed_disc_id(source), key)
                    dest = self.root / target
                    lib.write_file(dest, b"previous")
                    other = lib.PAL if key == lib.USA else lib.USA
                    with patch.object(lib, "verify_image", return_value=other), self.assertRaises(ValueError):
                        lib.import_disc(self.root, source)
                    self.assertEqual(dest.read_bytes(), b"previous")
                    with patch.object(lib, "verify_image", return_value=key):
                        lib.import_disc(self.root, source)
                    self.assertEqual(dest.read_bytes(), b"converted")

    def test_archive_import_and_reopen(self):
        self.root = self.root.resolve()
        usa = self.root / "America.iso"
        usa.touch()
        pal = self.root / lib.PAL / "imports/GS9P6S.ciso"
        lib.write_file(self.root / lib.EXE, b"GS9E6S\0")
        lib.write_file(self.root / lib.PAL / lib.EXE, b"GS9P6S\0")
        with patch.object(lib, "verify_image", side_effect=lambda p: lib.PAL if p == pal else lib.USA), \
                patch("launcher.QProcess.start") as launch:
            w = Launcher(self.root)
            self.assertTrue(w.acceptDrops())
            w.open_disc(usa)
            original = w.card
            for result, code in ((b"invalid archive", 1), (b"../outside.iso", 0), (b"GS9P6S.ciso\n", 0)):
                w.open_disc(self.root / "game.7Z")
                self.assertEqual(w.action, "archive")
                self.assertEqual(launch.call_args.args[1][-3], "archive")
                if result.startswith(b"GS9"):
                    lib.write_file(pal, b"test")
                with patch.object(w.proc, "readAllStandardOutput", return_value=result):
                    w.finished(code)
                if not pal.exists():
                    self.assertEqual((w.image, w.card), (usa, original))
            self.assertEqual(w.disc_id, lib.PAL)
            self.assertTrue(w.play.isEnabled())
            self.assertNotEqual(w.card, original)
            w.close()
            w = Launcher(self.root)
            self.assertEqual(w.image, pal)
            self.assertFalse(w.switch_disc.isHidden())
            w.switch_disc.click()
            self.assertEqual((w.image, w.card), (usa, original))
            w.switch_disc.click()
            self.assertEqual(w.image, pal)
            w.close()

    def test_import_selects_only_matching_build(self):
        source = self.root / "Europe.rvz"
        source.write_bytes(packed_header(lib.PAL, b"RVZ"))
        dev = self.root / "dev"
        lib.write_file(dev / lib.EXE, b"GS9E6S\0")
        dest = self.root / lib.PAL / "GS9P6S.iso"
        with patch.object(lib, "DEV_BUILD", dev), patch("launcher.QProcess.start") as launch, \
                patch.object(lib, "verify_image", side_effect=lambda p: lib.PAL if p == dest else lib.USA):
            w = Launcher(self.root)
            w.start("disc", str(source))
            self.assertEqual(launch.call_args.args[1][-2:], [str(source), lib.PAL])
            lib.write_file(dest, b"converted")
            with patch.object(w, "output"):
                w.finished(0)
            self.assertEqual(w.settings.value("image"), str(dest))
            self.assertEqual(w.action, "build")
            self.assertEqual(launch.call_args.args[1][-3:], ["build", str(self.root), str(dest)])
            lib.write_file(dev / lib.PAL / lib.EXE, b"GS9P6S\0")
            with patch.object(w, "output"):
                w.finished(0)
            self.assertTrue(w.play.isEnabled())
            self.assertEqual(w.binary, dev / lib.PAL / lib.EXE)
            w.close()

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
        with patch.dict(lib.HD_SHA256, {lib.USA: sha}):
            with self.assertRaisesRegex(ValueError, "регион"):
                lib.install_hd(self.root, path, lib.PAL)
            self.assertFalse((self.root / lib.PAL / "hd").exists())
        self.assertEqual(lib.install_hd(self.root, path, lib.PAL), sha)
        self.assertEqual((self.root / lib.PAL / "hd" / rgba.name).read_bytes(), expected)
        for key in ("../" + name, name.replace("2x1", "1x1"), name + "-junk"):
            with zipfile.ZipFile(path, "w") as archive:
                archive.write(f, key + ".png")
            with self.assertRaises(ValueError):
                lib.install_hd(self.root, path)
            self.assertEqual(rgba.read_bytes(), expected)


if __name__ == "__main__":
    unittest.main()
