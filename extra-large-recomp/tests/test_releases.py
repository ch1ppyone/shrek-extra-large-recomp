import hashlib
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "launcher"))
import releases


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)

    def test_pinned_download(self):
        name = "mod.zip"
        path = self.root / name
        asset = (name, 4, hashlib.sha256(b"good").hexdigest())
        with patch.dict(releases.PACKS, hd=asset), patch("shutil.which", return_value="gh"), \
                patch("subprocess.run") as run:
            for bad in (b"bad", b"nope"):
                path.write_bytes(bad)
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    releases.download("hd", self.root)
            path.write_bytes(b"good")
            self.assertEqual(releases.download("hd", self.root), path)
            self.assertIn(releases.TAG, run.call_args.args[0])
            self.assertIn("github.com/" + releases.REPO, run.call_args.args[0])

    def test_ranges_are_reassembled_and_checked(self):
        def receive(cmd, stdout, **kwargs):
            byte_range = next(a for a in cmd if a.startswith("Range: bytes="))
            start, end = map(int, byte_range.split("=")[1].split("-"))
            self.assertTrue(cmd[-1].endswith("/assets/17"))
            stdout.write(bytes([start >> 22]) * (end-start+1))
        output = self.root / "parts.zip"
        with patch("subprocess.check_output", return_value="17"), patch("subprocess.run", side_effect=receive):
            releases._large_asset("gh", output.name, (4<<20)+3, output)
        self.assertEqual(output.read_bytes(), bytes(4<<20) + bytes([1,1,1]))
        self.assertEqual(list(self.root.iterdir()), [output])
        with patch("subprocess.check_output", return_value="17"), patch("subprocess.run"):
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                releases._large_asset("gh", "short.zip", 64, self.root / "short.zip")

    def test_update_only_managed_packs(self):
        for kind, file in (("ru", "mods/ru/manifest.txt"), ("hd", "hd/SHA256")):
            marker = releases.receipt(self.root, kind)
            target = self.root / file
            target.parent.mkdir(parents=True)
            target.touch()
            self.assertEqual(list(releases.pending(self.root)), [])
            marker.write_bytes(b"previous")
            self.assertEqual(list(releases.pending(self.root)), [kind])
            marker.write_text(releases.PACKS[kind][2])
            self.assertEqual(list(releases.pending(self.root)), [])
            target.unlink()
            marker.write_bytes(b"previous")
            self.assertEqual(list(releases.pending(self.root)), [])

    def test_pal_update_only_uses_its_own_patch(self):
        pal = releases.library.PAL
        root = self.root / pal
        releases.library.write_file(root / "mods/ru/manifest.txt", releases.library.PAL_MANIFEST)
        marker = releases.receipt(root, "ru")
        marker.write_bytes(b"old")
        self.assertEqual(list(releases.pending(self.root, pal)), ["ru"])
        self.assertEqual(list(releases.pending(self.root)), [])
        with patch.object(releases.library, "verify_image", return_value=pal), \
                patch("releases.download", return_value=Path("patch")) as download, \
                patch("ru_patch.install_ru_patch"):
            releases.install(self.root, Path("game"), "ru")
            self.assertEqual(download.call_args.args[0], "ru-pal")
            self.assertEqual(list(releases.pending(self.root, pal)), [])
            self.assertEqual(marker.read_text(), releases.ru_patch.PAL_PATCH_SHA256)
            with self.assertRaises(ValueError):
                releases.install(self.root, Path("game"), "hd")
            download.assert_called_once()

    def test_private_repository_without_login_helper(self):
        with patch("shutil.which", return_value=None):
            with self.assertRaisesRegex(ValueError, "gh auth login"):
                releases.download("ru", self.root)
