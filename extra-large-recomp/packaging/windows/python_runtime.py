"""Stage the launcher and recompiler's private Windows x64 Python. No pip on the player's PC."""
import hashlib
import io
from pathlib import Path
import sys
import urllib.request
import zipfile


PYPI = "https://files.pythonhosted.org/packages/"
# Release hashes from python.org/downloads/release/python-31317/ and PyPI file metadata.
PACKAGES = (
    ("https://www.python.org/ftp/python/3.13.17/python-3.13.17-embed-amd64.zip", 11441267,
     "9e35319bffedab8b36ad44d8f377cb4f1733bcec257a0b6d04d94f01486ddb38"),
    (PYPI + "3e/c9/5c214080b8194cc060581d2664f8839ff30626b90e70fb2e802537d27d75/"
     "pyqt6-6.12.2-cp310-abi3-win_amd64.whl", 7216577,
     "430cfc8caa269fe323bf5e30027702c1994c2d8a0984ae91e2d6f87946d54b7c"),
    (PYPI + "28/c6/26fd9524059e71a2ae89c5c8bd7e8f2358e49641b0273471e3f9ad13f902/"
     "pyqt6_qt6-6.12.1-py3-none-win_amd64.whl", 77883468,
     "1ab5f90b863cbc074f8f097a9ddf8bfff7efa6a3048e4bb59bb94fc904a5ac91"),
    (PYPI + "8d/8a/ef661d3455a45d1fd6525cf5737153485c3206fd88c0ffd3ec16dde5fa2e/"
     "pyqt6_sip-13.13.2-cp313-cp313-win_amd64.whl", 53902,
     "bc0bac5fb68aeccea9bb5c61e638e4669567cd34ebbb5167fac8614b12fa3c7c"),
)
# CPython already supplies vcruntime140 and vcruntime140_1 beside both interpreters.
MODULES = ("Core", "Gui", "Widgets", "Svg")
QT = {
    "PyQt6/__init__.py",
    "PyQt6/sip.cp313-win_amd64.pyd",
    *(f"PyQt6/Qt{m}.pyd" for m in MODULES),
    *(f"PyQt6/Qt6/bin/Qt6{m}.dll" for m in MODULES),
    *(f"PyQt6/Qt6/bin/msvcp140{suffix}.dll" for suffix in ("", "_1", "_2")),
    "PyQt6/Qt6/plugins/platforms/qwindows.dll",
    "PyQt6/Qt6/plugins/platforms/qoffscreen.dll",
    "PyQt6/Qt6/plugins/styles/qmodernwindowsstyle.dll",
}
# Embedded Python ignores the script directory. Keep imports independent of the working directory.
PATHS = "python313.zip\n.\n../extra-large-recomp/launcher\n../tools/gcn-recomp/recomp\n"


def package(cache, url, size, expected):
    path = cache / url.rsplit("/", 1)[-1]
    cached = path.is_file()
    with (path.open("rb") if cached else urllib.request.urlopen(url, timeout=120)) as source:
        data = source.read(size + 1)
    if len(data) != size or hashlib.sha256(data).hexdigest() != expected:
        raise ValueError(f"Size or SHA-256 mismatch: {path.name}")
    if not cached:
        path.write_bytes(data)
    return zipfile.ZipFile(io.BytesIO(data))


def build(cache, out):
    cache.mkdir(parents=True, exist_ok=True)
    out.mkdir(parents=True, exist_ok=True)
    if any(out.iterdir()):
        raise ValueError(f"Use an empty Python staging directory: {out}")
    for url, size, digest in PACKAGES:
        with package(cache, url, size, digest) as archive:
            for name in archive.namelist():
                if url.endswith(".zip") or name in QT or name.endswith(("/LICENSE", "/METADATA")):
                    archive.extract(name, out)
    required = QT | {"python.exe", "pythonw.exe", "python313.zip", "LICENSE.txt",
                     "python313.dll", "python3.dll", "vcruntime140.dll", "vcruntime140_1.dll"}
    missing = [name for name in required if not (out / name).is_file()]
    if missing or len(list(out.glob("*.dist-info/**/LICENSE"))) != 3:
        raise ValueError(f"Incomplete Python runtime or licenses: {missing}")
    (out / "python313._pth").write_bytes(PATHS.encode("ascii"))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: python_runtime.py CACHE EMPTY_OUTPUT")
    build(*map(Path, sys.argv[1:]))
