"""Install the GitHub Releases assets pinned to this version of the launcher."""
from concurrent.futures import ThreadPoolExecutor
import hashlib
from pathlib import Path
from http.client import HTTPException
import tempfile
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

import library
import ru_patch

REPO = "ch1ppyone/shrek-extra-large-recomp"
TAG = "v1.0.0"
PACKS = {
    "ru": ("Shrek-RU-patch.zip", 4945848, ru_patch.PATCH_SHA256),
    "ru-pal": ("Shrek-RU-PAL-patch.zip", 4965353, ru_patch.PAL_PATCH_SHA256),
    "hd": ("Shrek-HD-4x-v2.zip", 282799295, "5e97335b143e94921ca7ff55ecfb370377a0a854cd4a36370b519bdd75c1a56c"),
}
NETWORK = "Не удалось загрузить мод с GitHub. Проверьте соединение и повторите попытку."
BAD = "Размер или SHA-256 пакета не совпадает. Установка отменена."
STEP = 4 << 20


class _ReleaseRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        target = urlsplit(newurl)
        if target.scheme != "https" or target.netloc not in (
                "github.com", "release-assets.githubusercontent.com",
                "objects.githubusercontent.com", "github-releases.githubusercontent.com"):
            raise ValueError(NETWORK)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _fetch(url, size, offset=None):
    req = Request(url, headers={"Accept-Encoding": "identity"})
    length = size
    if offset is not None:
        length = min(STEP, size - offset)
        span = f"{offset}-{offset + length - 1}"
        req.add_header("Range", "bytes=" + span)
    try:
        with build_opener(_ReleaseRedirect).open(req, timeout=60) as response:
            if offset is None:
                if response.status != 200:
                    raise ValueError(BAD)
            elif response.status != 206 or response.headers.get("Content-Range") != f"bytes {span}/{size}":
                raise ValueError(BAD)
            if response.headers.get("Content-Length") not in (None, str(length)):
                raise ValueError(BAD)
            data = response.read(length + 1)
    except TimeoutError:
        raise ValueError("Истекло время загрузки мода.") from None
    except (OSError, HTTPException):
        raise ValueError(NETWORK) from None
    if len(data) != length:
        raise ValueError(BAD)
    return data


def _large_asset(url, size, output):
    # Bound memory to one batch and keep byte order even if requests finish out of order.
    offsets = range(0, size, STEP)
    with ThreadPoolExecutor(max_workers=4) as pool:
        for i in range(0, len(offsets), 4):
            for chunk in pool.map(lambda start: _fetch(url, size, start), offsets[i:i + 4]):
                output.write(chunk)
                print(f"{Path(output.name).name}   {output.tell()*100//size}%", flush=True)


def download(kind, directory):
    name, size, expected = PACKS[kind]
    url = f"https://github.com/{REPO}/releases/download/{TAG}/{name}"
    archive = directory / name
    output = archive.open("xb")
    try:
        with output:
            if size > 32 << 20:
                _large_asset(url, size, output)
            else:
                output.write(_fetch(url, size))
        with archive.open("rb") as stream:
            if archive.stat().st_size != size or hashlib.file_digest(stream, "sha256").hexdigest() != expected:
                raise ValueError(BAD)
    except BaseException:
        archive.unlink(missing_ok=True)
        raise
    return archive


def receipt(home, kind):
    return home / ("mods/ru.github" if kind == "ru" else "hd/github")


def pending(home, disc_id=library.USA):
    home = library.region_home(home, disc_id)
    for kind in (("ru",) if disc_id == library.PAL else ("ru", "hd")):
        expected = PACKS["ru-pal" if disc_id == library.PAL else kind][2]
        marker = receipt(home, kind)
        if marker.is_file() and marker.read_bytes() != expected.encode():
            if kind == "ru" and not (home / "mods/ru/manifest.txt").is_file():
                continue
            if kind == "hd" and not (home / "hd/SHA256").is_file():
                continue
            yield kind


def install(home: Path, image: Path, kind: str):
    disc_id = library.verify_image(image)
    if disc_id == library.PAL and kind != "ru":
        raise ValueError(library.HD_USA)
    asset = "ru-pal" if disc_id == library.PAL else kind
    with tempfile.TemporaryDirectory(dir=home) as scratch:
        archive = download(asset, Path(scratch))
        if kind == "ru":
            ru_patch.install_ru_patch(home, image, archive)
        else:
            library.install_hd(home, archive)
        digest = PACKS[asset][2]
        library.write_file(receipt(library.region_home(home, disc_id), kind), digest.encode())
        print(archive.name, "SHA-256", digest, flush=True)
