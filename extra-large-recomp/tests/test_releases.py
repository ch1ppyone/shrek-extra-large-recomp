import hashlib
import io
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

    @staticmethod
    def response(data, status=200, **headers):
        stream = io.BytesIO(data)
        stream.status = status
        stream.headers = headers
        return stream

    def test_pinned_download(self):
        asset = ("mod.zip", 4, hashlib.sha256(b"good").hexdigest())
        target = self.root / asset[0]
        with patch.dict(releases.PACKS, ru=asset), patch("releases.build_opener") as opener:
            receive = opener.return_value.open
            for bad in (b"bad", b"nope", b"extra"):
                receive.return_value = self.response(bad)
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    releases.download("ru", self.root)
                self.assertFalse(target.exists())
            receive.return_value = self.response(b"good", **{"Content-Length": "4"})
            self.assertEqual(releases.download("ru", self.root).read_bytes(), b"good")
            req = receive.call_args.args[0]
            self.assertEqual(req.full_url, f"https://github.com/{releases.REPO}/releases/download/{releases.TAG}/mod.zip")
            self.assertFalse(req.has_header("Authorization"))
            self.assertFalse(req.has_header("Range"))
            with self.assertRaises(FileExistsError):
                releases.download("ru", self.root)
            self.assertEqual(target.read_bytes(), b"good")

    def test_ranges_are_reassembled_and_checked(self):
        data = bytes(range(39))
        def receive(req, timeout):
            first, last = map(int, req.get_header("Range").removeprefix("bytes=").split("-"))
            self.assertLessEqual(last, len(data) - 1)
            part = data[first:last + 1]
            return self.response(part, 206, **{"Content-Range": f"bytes {first}-{last}/{len(data)}",
                                               "Content-Length": str(len(part))})
        output = self.root / "parts.zip"
        with patch("releases.STEP", 4), patch("releases.build_opener") as opener:
            opener.return_value.open.side_effect = receive
            with output.open("xb") as stream:
                releases._large_asset("https://github.com/test", len(data), stream)
            self.assertEqual(opener.return_value.open.call_count, 10)
            self.assertEqual(output.read_bytes(), data)
            self.assertEqual(list(self.root.iterdir()), [output])

    def test_rejects_bad_range_or_length(self):
        with patch("releases.build_opener") as opener:
            for status, span, length in ((200, "3-6/7", 4), (206, "1-4/7", 4),
                                         (206, "3-6/8", 4), (206, "3-6/7", 5)):
                opener.return_value.open.return_value = self.response(
                    b"data", status, **{"Content-Range": "bytes " + span, "Content-Length": str(length)})
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    releases._fetch("https://github.com/test", 7, 3)

    def test_only_https_github_redirects(self):
        redirect = releases._ReleaseRedirect().redirect_request
        req = releases.Request("https://github.com/test", headers={"Range": "bytes=0-3"})
        url = "https://release-assets.githubusercontent.com/asset"
        self.assertEqual(redirect(req, None, 302, "", {}, url).get_header("Range"), "bytes=0-3")
        for bad in ("http://github.com/test", "https://github.com.example/test", "https://github.com@localhost/test"):
            with self.assertRaisesRegex(ValueError, "GitHub"):
                redirect(req, None, 302, "", {}, bad)

    def test_network_failure_leaves_no_archive(self):
        with patch("releases.build_opener") as opener:
            opener.return_value.open.side_effect = OSError("offline")
            with self.assertRaisesRegex(ValueError, "GitHub"):
                releases.download("ru", self.root)
            self.assertEqual(list(self.root.iterdir()), [])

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
            download.assert_called_once()

    def test_hd_download_and_updates_are_regional(self):
        for disc, asset in ((releases.library.USA, "hd"), (releases.library.PAL, "hd-pal")):
            home = releases.library.region_home(self.root, disc)
            releases.library.write_file(home / "hd/SHA256", b"old")
            marker = releases.receipt(home, "hd")
            marker.write_bytes(b"old")
            self.assertEqual(list(releases.pending(self.root, disc)), ["hd"])
            archive = Path(releases.PACKS[asset][0])
            with patch.object(releases.library, "verify_image", return_value=disc), \
                    patch("releases.download", return_value=archive) as download, \
                    patch.object(releases.library, "install_hd") as install:
                releases.install(self.root, Path("game"), "hd")
                self.assertEqual(download.call_args.args[0], asset)
                install.assert_called_once_with(self.root, archive, disc)
            self.assertEqual(marker.read_text(), releases.PACKS[asset][2])
            self.assertEqual(list(releases.pending(self.root, disc)), [])
        self.assertEqual(list(releases.pending(self.root)), [])
