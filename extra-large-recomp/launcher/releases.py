"""Install the GitHub Releases assets pinned to this version of the launcher."""
from concurrent.futures import ThreadPoolExecutor
import hashlib
from pathlib import Path
import shutil
import subprocess
import tempfile

import library
import ru_patch

REPO = "ch1ppyone/shrek-extra-large-recomp"
TAG = "mods-v0.1.0-alpha.1"
PACKS = {
    "ru": ("Shrek-RU-patch.zip", 4945848, ru_patch.PATCH_SHA256),
    "ru-pal": ("Shrek-RU-PAL-patch.zip", 4965353, ru_patch.PAL_PATCH_SHA256),
    "hd": ("Shrek-HD-4x.zip", 215228438, "64b506c0215ec2e5e7c20735b3f0a01416c03bca11ef8af126d24c38b103f9e0"),
}
AUTH = "Для приватного релиза установите GitHub CLI и выполните gh auth login с доступом к репозиторию."
BAD = "Размер или SHA-256 пакета не совпадает. Установка отменена."


def _large_asset(gh, name, size, archive):
    # A single large transfer can exceed a proxy timeout. Read fixed-size ranges
    # into separate files, then validate the assembled asset before extraction.
    api = [gh, "api", "--hostname", "github.com"]
    query = f'.assets[] | select(.name == "{name}" and .size == {size}) | .id'
    asset = subprocess.check_output([*api, f"repos/{REPO}/releases/tags/{TAG}", "--jq", query],
                                    timeout=30, stdin=subprocess.DEVNULL, text=True).strip()
    if not asset.isdecimal():
        raise ValueError(BAD)
    step = 4 << 20

    def part(offset):
        path = archive.with_suffix(f".{offset}")
        end = min(offset+step, size)
        with path.open("xb") as file:
            subprocess.run([*api, "-H", "Accept: application/octet-stream", "-H",
                            f"Range: bytes={offset}-{end-1}", f"repos/{REPO}/releases/assets/{asset}"],
                           stdout=file, stdin=subprocess.DEVNULL, check=True, timeout=300)
        if path.stat().st_size != end-offset:
            raise ValueError(BAD)
        return path

    with ThreadPoolExecutor(max_workers=8) as pool, archive.open("xb") as output:
        for path in pool.map(part, range(0, size, step)):
            with path.open("rb") as source:
                shutil.copyfileobj(source, output)
            path.unlink()
            print(f"{name}   {output.tell()*100//size}%", flush=True)


def download(kind, directory):
    name, size, expected = PACKS[kind]
    gh = shutil.which("gh")
    if not gh:
        raise ValueError(AUTH)
    # gh handles GitHub authentication and redirects. No token in settings, argv or logs.
    try:
        if size > 32 << 20:
            _large_asset(gh, name, size, directory / name)
        else:
            subprocess.run([gh, "release", "download", TAG, "--repo", "github.com/" + REPO, "--pattern", name,
                            "--dir", str(directory)], check=True, timeout=900, stdin=subprocess.DEVNULL)
    except subprocess.CalledProcessError:
        raise ValueError(AUTH) from None
    except subprocess.TimeoutExpired:
        raise ValueError("Истекло время загрузки мода.") from None
    archive = directory / name
    with archive.open("rb") as stream:
        if archive.stat().st_size != size or hashlib.file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(BAD)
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
