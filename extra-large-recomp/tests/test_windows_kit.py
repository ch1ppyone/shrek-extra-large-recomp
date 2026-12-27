"""Exercise the private Windows toolchain and installer without a disc or network."""
import hashlib
import os
from pathlib import Path
import runpy
import sys
import tempfile
import unittest
from unittest.mock import patch

PORT = Path(__file__).resolve().parents[1]
KIT = PORT / "packaging/windows"
sys.path.insert(0, str(PORT / "launcher"))
import disc_archive
import library as lib

with patch.object(sys, "path", [str(KIT), *sys.path]):
    installer = runpy.run_path(str(KIT / "build.py"))


class WindowsKit(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory(prefix="Игра ")
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)

    def test_build_ignores_host_toolchain_and_requires_offline_sdl(self):
        for name in ("tools/cmake/bin/cmake.exe", "tools/ninja.exe", "tools/llvm/bin/clang.exe",
                     "tools/llvm/bin/clang++.exe", "tools/llvm/bin/windres.exe", "python/python.exe",
                     "tools/sdl/lib/libSDL2.a"):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.touch()
        with self.assertRaisesRegex(ValueError, "built"):
            lib.windows_tools(self.root)
        (self.root / "tools/sdl/built").touch()
        host = dict(CC="gcc", PYTHONPATH="foreign", CMAKE_TOOLCHAIN_FILE="foreign.cmake")
        with patch.dict(os.environ, SystemRoot="Windows", PATH="foreign", **host):
            cmake, flags, env = lib.windows_tools(self.root)
        self.assertEqual(cmake, self.root / "tools/cmake/bin/cmake.exe")
        self.assertFalse(host.keys() & env.keys())
        search = env["PATH"].split(os.pathsep)
        self.assertNotIn("foreign", search)
        self.assertEqual(Path(search[0]), self.root / "tools/llvm/bin")
        self.assertIn(f"-DGCN_SDL2_PREFIX:PATH={self.root.as_posix()}/tools/sdl", flags)
        self.assertIn(f"-DPython3_EXECUTABLE:FILEPATH={self.root.as_posix()}/python/python.exe", flags)

    def test_bundled_disc_tools_do_not_search_path(self):
        with patch.multiple(lib, ROOT=self.root, BUNDLED=True), patch("shutil.which", side_effect=AssertionError):
            self.assertEqual(lib.dtk(), self.root / "python/dtk.exe")
            self.assertEqual(disc_archive._tool(), (str(self.root / "tools/7za.exe"), False))

    def test_uninstaller_removes_only_staged_files_before_empty_folders(self):
        (self.root / "tools").mkdir()
        (self.root / "tools/ninja.exe").touch()
        commands = installer["uninstall_list"]
        self.assertEqual(list(commands(self.root)), [
            'Delete "$INSTDIR\\tools\\ninja.exe"\n', 'RMDir "$INSTDIR\\tools"\n'])
        (self.root / "$TEMP").touch()
        with self.assertRaises(ValueError):
            list(commands(self.root))

    def test_tampered_cached_download_is_rejected(self):
        url = "https://example.invalid/tools.zip"
        digest = hashlib.sha256(b"good").hexdigest()
        (self.root / "tools.zip").write_bytes(b"evil")
        with (patch("subprocess.run", side_effect=AssertionError),
              patch("urllib.request.urlopen", side_effect=AssertionError)):
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                installer["toolchain"].fetch(self.root, url, digest)
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                installer["python_runtime"].package(self.root, url, 4, digest)


if __name__ == "__main__":
    unittest.main()
