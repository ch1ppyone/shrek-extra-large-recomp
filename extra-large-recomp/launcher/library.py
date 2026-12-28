"""Local installation, GameCube cards and HD texture packs for the desktop launcher."""
import contextlib
import hashlib
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

PORT = Path(__file__).resolve().parents[1]
ROOT = PORT.parent
RUNTIME = ROOT / "tools/gcn-recomp"
BUNDLED = os.name == "nt" and Path(sys.executable).parent == ROOT / "python"
NO_CONSOLE = getattr(subprocess, "CREATE_NO_WINDOW", 0)
DEV_BUILD = ROOT / "workspace/builds/build" / ("windows-x64" if os.name == "nt" else "gcn-native-current")
RU = ROOT / "mods/ru"
RU_PACK_SHA256 = "f26f2bed031dc054f7c90de66bc18198f0b796b60f2d6aa5ca52ca96a83b1491"
PAL_PACK_SHA256 = "ac34c07f2a7ab185793b189c3ff92a81bf0bb76d0ebc8aab0eb56d19b63b3f79"
RELEASE_RU_PACK_SHA256 = "8026f9bc97eeea21a272a73e832b5aa373447faebf6863b08aac0f4e5bdcc6cf"
RELEASE_PAL_PACK_SHA256 = "7e11eab2012e98ef36f7cf2ccd830a1df8a261e3759ecb4e2c90ebce71d1ce33"
MOVIE_SHA256 = "1c6c9c328acd3450b4c22ba5f39dfded1c0a803ac9d4987a984bdc0ce70291f3"
PRINTED_SHA256 = "d54c5d4ccf2f4b4d82556d1cd30117955628a2da42d1877cf4753b0559b808d7"
SAVE_TEXT_SHA256 = "e4983346b5e7735a9d98930224ead2194eb52342885ba407c291acc2fdcb9830"
CARD_SHA256 = "41e4652551fab25da44c920d9d207abd315de2f5a90124cb85d669dcdfea772b"
BINDING_SHA256 = "748399e2a7d438932f14d4a94eccf6fe8454d2554ec3bacf205be0f401fe5c8e"
RIM_SHA256 = "88f8772bb6bb5d76d63a2b908616ead858fdeb1ec490786f147085bcaeac30a2"
TURNS_SHA256 = "ed940d8c444a97f2966f0d9cf6ae49bce3b9104be5050f3f4fae031a2b14abc7"
PREVIOUS_RU_SHA256 = "c467d80d4dbccc7a551ba3568de16177df1a756516b44e01e81dee558df9f578"
RU_FILES = tuple(name + ".lmp" for name in (
    "english", "menus", "swamp", "common", "cathedral", "cindy", "dragonfest",
    "forest", "ipark", "motherg", "mountain", "sewers"))
RU_ASSETS = sorted(RU_FILES)
RU_MANIFEST = "".join(f"shrek/media/{name}\n" for name in RU_FILES).encode("ascii")
EXE = "shrek.exe" if os.name == "nt" else "shrek"
USA, PAL = "GS9E6S", "GS9P6S"
DISCS = {
    USA: (3966368, "ee002e65d380f4ecfc9e1494487ec44f819ebec1"),
    PAL: (3936640, "11735321a44712d68279ee004effc1ab125bf8e0"),
}
WRONG_DISC = "Нужен диск GameCube USA (GS9E6S) или PAL (GS9P6S)."
PAL_MANIFEST = "".join(
    f"shrek/{'media' if name in ('english.lmp', 'menus.lmp') else 'media_eng'}/{name}\n"
    for name in RU_FILES).encode("ascii")
HD_SHA256 = {
    USA: "5e97335b143e94921ca7ff55ecfb370377a0a854cd4a36370b519bdd75c1a56c",
    PAL: "2f6113aec24a152bffffed5708397a992a7839949fe977c4501f4cb506c9788e",
}
DISC_SIZE = 1459978240
IMPORTED_ISO = USA + ".iso"
KEY = re.compile(r"[0-9a-f]{16}-(?:[0-689]|10|14)-([1-9][0-9]{0,3})x([1-9][0-9]{0,3})-(?:[1-9]|1[01])\.png")


def region_home(home, disc_id):
    """Keep the original USA library, including cards and backups, in place."""
    return home / PAL if disc_id == PAL else home


def matches_build(path, disc_id):
    # boot.cpp and input_log.cpp embed the runtime's NUL-terminated GCN_DISC_ID.
    # Check even a manually copied binary before opening or backing up a card.
    tag = disc_id.encode("ascii") + b"\0"
    with contextlib.suppress(OSError), path.open("rb") as stream:
        tail = b""
        while chunk := stream.read(1 << 20):
            if tag in chunk or tag in tail + chunk[:len(tag)-1]:
                return True
            tail = chunk[1 - len(tag):]
    return False


def verify_image(path):
    """Identify an ISO/CISO by both its header and the matching DOL revision."""
    sys.path.insert(0, str(RUNTIME / "recomp"))
    try:
        from dol import DiscImage
    finally:
        sys.path.pop(0)
    if path.stat().st_size < 0x8000:
        raise ValueError("Образ слишком короткий.")
    image = DiscImage(path)
    with contextlib.closing(image.f):
        block = image.block
        if block:
            image.f.seek(8)
            flags = image.f.read(0x8000 - 8)
            if not 65536 <= block <= 33554432 or block & (block - 1) or max(flags) > 1:
                raise ValueError("Повреждён заголовок CISO или отсутствуют блоки.")
            # NKit v2 may append metadata after the last stored block. It is
            # outside the block map and must never count as missing disc data.
            end = 0x8000 + len(image.map) * block
            extra = path.stat().st_size - end
            if extra:
                image.f.seek(end)
                tail = image.f.read(20)
                if extra != 0x240 or tail[:8] != b"NKIT  v2" or int.from_bytes(tail[12:20], "big") != DISC_SIZE:
                    raise ValueError("Повреждён заголовок CISO или отсутствуют блоки.")
        elif path.stat().st_size != DISC_SIZE:
            raise ValueError("Нужен полный ISO или CISO.")
        hdr = image.read(0, 0x440)
        disc_id = hdr[:6].decode("ascii", "replace")
        if disc_id not in DISCS or hdr[28:32] != bytes.fromhex("c2339f3d"):
            raise ValueError(WRONG_DISC)
        offset = int.from_bytes(hdr[0x420:0x424], "big")
        size, expected = DISCS[disc_id]
        if offset + size > DISC_SIZE:
            raise ValueError("Смещение DOL выходит за пределы диска.")
        dol = image.read(offset, size)
        if hashlib.sha1(dol).hexdigest() != expected:
            raise ValueError("Другая ревизия main.dol или повреждённый образ.")
        return disc_id


def dtk():
    if BUNDLED:
        return ROOT / "python/dtk.exe"
    return shutil.which("dtk") or ROOT / "tools/decomp-toolkit/target/release/dtk"


def packed_disc_id(source):
    if not source.is_file():
        raise ValueError("Выберите свой образ ISO, CISO, RVZ или WIA.")
    # RVZ and WIA share these fields. Reject other discs before allocating an ISO.
    with source.open("rb") as stream:
        header = stream.read(0x5E)
    if (header[:4] not in (b"RVZ\x01", b"WIA\x01") or
            int.from_bytes(header[0x24:0x2C], "big") != DISC_SIZE or
            int.from_bytes(header[0x2C:0x34], "big") != source.stat().st_size):
        raise ValueError("Неверный размер или заголовок RVZ/WIA.")
    disc_id = header[0x58:].decode("ascii", "replace")
    if disc_id not in DISCS:
        raise ValueError(WRONG_DISC)
    return disc_id


def import_disc(home, source, expected=None):
    """Convert a compressed disc privately and publish only a verified ISO."""
    disc_id = packed_disc_id(source)
    if expected is not None and disc_id != expected:
        raise ValueError(WRONG_DISC)
    home = region_home(home, disc_id)
    home.mkdir(parents=True, exist_ok=True)
    target = home / (disc_id + ".iso")
    if target.exists() and source.samefile(target):
        raise ValueError("Исходный образ и файл назначения совпадают.")
    if shutil.disk_usage(home).free < DISC_SIZE:
        raise ValueError("Для импорта нужно 1,46 ГБ свободного места.")
    with tempfile.TemporaryDirectory(dir=home) as staging:
        output = Path(staging) / target.name
        try:
            subprocess.run([dtk(), "disc", "convert", source, output], check=True, creationflags=NO_CONSOLE,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except FileNotFoundError as e:
            raise ValueError("Для импорта RVZ/WIA установите dtk.") from e
        except subprocess.CalledProcessError as e:
            raise ValueError("DTK не смог распаковать образ. Проверьте файл и свободное место.") from e
        if verify_image(output) != disc_id:
            raise ValueError(WRONG_DISC)
        with output.open("r+b") as stream:
            os.fsync(stream.fileno())
        output.replace(target)


def windows_tools(root):
    """Use only the private kit and the Windows system directories for compilation."""
    tools = root / "tools"
    llvm = tools / "llvm/bin"
    cmake = tools / "cmake/bin/cmake.exe"
    paths = {
        "CMAKE_MAKE_PROGRAM": tools / "ninja.exe",
        "CMAKE_C_COMPILER": llvm / "clang.exe",
        "CMAKE_CXX_COMPILER": llvm / "clang++.exe",
        "CMAKE_RC_COMPILER": llvm / "windres.exe",
        "Python3_EXECUTABLE": root / "python/python.exe",
    }
    sdl = tools / "sdl"
    # Without the built marker upstream CMake would try to replace SDL online.
    for path in (cmake, *paths.values(), sdl / "built", sdl / "lib/libSDL2.a"):
        if not path.is_file():
            raise ValueError(f"{path.name} — " + ("переустановите лаунчер." if os.getenv("SHREK_UI") == "ru"
                                                  else "please reinstall the launcher."))
    system = Path(os.environ["SystemRoot"])
    env = {k: v for k, v in os.environ.items() if not k.startswith(("CMAKE_", "PYTHON"))
           and k not in ("CC", "CXX", "CFLAGS", "CXXFLAGS", "LDFLAGS", "INCLUDE", "LIB", "LIBPATH")}
    env["PATH"] = os.pathsep.join(map(str, (llvm, cmake.parent, tools, root / "python", system / "System32", system)))
    flags = [f"-D{k}:FILEPATH={p.as_posix()}" for k, p in paths.items()]
    flags += [f"-DGCN_SDL2_PREFIX:PATH={sdl.as_posix()}", "-DGCN_OPENXR=OFF",
              "-DCMAKE_EXE_LINKER_FLAGS=-static"]
    return cmake, flags, env


def prepare(home, image):
    """Build outside the source tree. Replace the playable copy only after a successful link."""
    disc_id = verify_image(image)
    home = region_home(home, disc_id)
    home.mkdir(parents=True, exist_ok=True)
    cmake, flags, env = windows_tools(ROOT) if BUNDLED else ("cmake", [], None)
    build = home / ("build-win64" if BUNDLED else "build")
    # An upgraded installer may live in a different directory.
    cache = build / "CMakeCache.txt"
    if cache.is_file() and f"CMAKE_HOME_DIRECTORY:INTERNAL={PORT.as_posix()}" not in cache.read_text(errors="replace").splitlines():
        build = home / ("build-" + hashlib.sha256(str(PORT).encode()).hexdigest()[:12])
    options = dict(check=True, env=env, creationflags=NO_CONSOLE)
    if BUNDLED:
        options.update(stdin=subprocess.DEVNULL, stdout=sys.stdout, stderr=sys.stderr)
    subprocess.run([cmake, "-S", PORT, "-B", build, "-G", "Ninja", "-DCMAKE_BUILD_TYPE=Release",
                    f"-DGAME_ISO={image}", *flags], **options)
    subprocess.run([cmake, "--build", build, "--target", "shrek", "-j", "4"], **options)
    if not matches_build(build / EXE, disc_id):
        raise ValueError("Сборка не соответствует региону диска.")
    tmp = home / (EXE + ".new")
    shutil.copy2(build / EXE, tmp)
    tmp.replace(home / EXE)


def _valid(data, start, size, offset):
    words = struct.unpack_from(f">{size // 2}H", data, start)
    sums = (sum(words), len(words) * 65535 - sum(words))
    return struct.unpack_from(">HH", data, offset) == tuple((n & 65535) % 65535 for n in sums)


def _directory(data):
    active = None
    for pos in (8192, 16384):
        if _valid(data, pos, 8188, pos + 8188):
            seq = struct.unpack_from(">H", data, pos + 8186)[0]
            if active is None or 0 < (seq - previous) % 65536 < 32768:
                active, previous = pos, seq
    return active


def card_preview(card):
    """First localized profile in the current directory of a GS9E6S card."""
    try:
        data = read_card(card)
    except (OSError, ValueError):
        return ""
    start = _directory(data)
    slots = bytes.fromhex("41 c0 42 c1 c4 45 27 df c7 c8 c9 4b ca 4d 48 4f d1 50 "
                          "43 54 59 d3 58 d6 d9 da db dc 91 c5 24 a1 bf 2d 2e 21 20")
    names = dict(zip(slots, "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ-.! "))
    for pos in range(start, start + 127 * 64, 64):
        if data[pos:pos+6] != b"GS9E6S":
            continue
        block, count, comment = struct.unpack_from(">HH2xI", data, pos + 54)
        if not (5 <= block < 64 and count == 1 and comment == 0):
            continue
        base = block * 8192
        title = data[base:base+32]
        if title != b"SHREK RAZMER XL\0" + "ШРЕК РАЗМЕР XL".encode("cp1251") + bytes(2):
            continue
        name = data[pos+8:pos+22].split(b"\0", 1)[0]
        if 1 <= len(name) <= 13 and data.startswith(name, base+32) and all(c in names for c in name):
            return title[16:30].decode("cp1251") + " · " + "".join(names[c] for c in name)
    return ""


def read_card(card):
    if card.is_symlink() or card.stat().st_size != 524288:
        raise ValueError("Нужен обычный файл карты GameCube размером 512 КиБ.")
    data = card.read_bytes()
    if (len(data) != 524288 or data[34:36] != b"\0\4" or not _valid(data, 0, 508, 508)
            or not _directory(data)
            or not any(_valid(data, i + 4, 8188, i) for i in (24576, 32768))):
        raise ValueError("Повреждён заголовок, каталог или таблица блоков карты.")
    return data


def write_file(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    f = tempfile.NamedTemporaryFile(dir=path.parent, delete=False)
    tmp = Path(f.name)
    try:
        with f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
        tmp.replace(path)
    finally:
        tmp.unlink(missing_ok=True)


def backup(card):
    if card.is_symlink():
        raise ValueError("Карта памяти не должна быть ссылкой.")
    if not card.exists():
        return
    data = read_card(card)
    copy = card.parent.parent / "backups" / (hashlib.sha256(data).hexdigest() + ".raw")
    if not copy.exists():
        write_file(copy, data)
    if copy.read_bytes() != data:
        raise ValueError("Резервная копия не прошла проверку.")


def restore(source, card):
    data = read_card(source)
    if source.parent == card.parent.parent / "backups" and hashlib.sha256(data).hexdigest() != source.stem:
        raise ValueError("Контрольная сумма резервной копии не совпадает.")
    backup(card)
    write_file(card, data)


def russian_mod(home, disc_id=USA):
    installed = region_home(home, disc_id) / "mods/ru"
    # A terminated installer may have moved the previous pack before publication.
    if not installed.exists() and not installed.parent.is_symlink() and installed.resolve() != RU.resolve():
        for old in installed.parent.glob(".ru-rollback-*/previous"):
            if not old.parent.is_symlink() and not old.is_symlink() and (old / "manifest.txt").is_file():
                with contextlib.suppress(OSError):
                    old.rename(installed)
                    old.parent.rmdir()
                break
    if all((installed / f).is_file() for f in (*RU_ASSETS, "manifest.txt")):
        manifest = PAL_MANIFEST if disc_id == PAL else RU_MANIFEST
        if (installed / "manifest.txt").read_bytes() == manifest:
            return installed
    if disc_id == USA and all((RU / f).is_file() for f in ("manifest.txt", "english.lmp", "menus.lmp")):
        return RU
    return None


def _publish_pack(stage, target):
    if not target.exists():
        stage.rename(target)
        return
    # Keep the backup outside the staging cleanup if even the rollback fails.
    backup = Path(tempfile.mkdtemp(dir=target.parent, prefix=f".{target.name}-rollback-"))
    old = backup / "previous"
    try:
        target.rename(old)
        try:
            stage.rename(target)
        except OSError:
            old.rename(target)
            raise
        shutil.rmtree(old)
    finally:
        if not old.exists():
            backup.rmdir()


def install_ru(home, archive, disc_id=USA):
    target = region_home(home, disc_id) / "mods/ru"
    if (target.parent.is_symlink() or target.is_symlink() or target.resolve() == RU.resolve()
            or archive.resolve().is_relative_to(target.resolve())):
        raise ValueError("Выберите отдельную библиотеку и ZIP вне папки перевода.")
    if target.exists():
        allowed = {*RU_ASSETS, "cinema.bin", "manifest.txt"}
        if (not target.is_dir() or any(p.name not in allowed or p.is_symlink() or not p.is_file()
                                       for p in target.iterdir())):
            raise ValueError("В папке перевода есть посторонние файлы.")
    invalid = "Выберите актуальный Shrek-RU-local.zip без изменений."
    if archive.stat().st_size > 128 << 20:
        raise ValueError(invalid)
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as scratch:
        stage = Path(scratch) / "ru"
        stage.mkdir()
        # Hash sorted names, lengths and data. ZIP timestamps and compression may vary.
        digest = hashlib.sha256()
        try:
            with zipfile.ZipFile(archive) as pack:
                files = sorted(pack.infolist(), key=lambda f: f.orig_filename)
                names = [f.orig_filename for f in files]
                # Older, manually installed US packs can include the movie overlay.
                if names != RU_ASSETS and (disc_id != USA or names != sorted((*RU_ASSETS, "cinema.bin"))):
                    raise ValueError(invalid)
                for item in files:
                    if item.flag_bits & 1 or item.file_size > 16 << 20:
                        raise ValueError(invalid)
                    raw = pack.read(item)
                    digest.update(item.filename.encode("ascii") + b"\0" + struct.pack(">I", len(raw)))
                    digest.update(raw)
                    write_file(stage / item.filename, raw)
        except (zipfile.BadZipFile, zlib.error, NotImplementedError) as err:
            raise ValueError(invalid) from err
        expected = (PAL_PACK_SHA256, RELEASE_PAL_PACK_SHA256) if disc_id == PAL else (
            RU_PACK_SHA256, RELEASE_RU_PACK_SHA256, MOVIE_SHA256, PRINTED_SHA256, SAVE_TEXT_SHA256, CARD_SHA256,
            BINDING_SHA256, RIM_SHA256, TURNS_SHA256, PREVIOUS_RU_SHA256)
        if digest.hexdigest() not in expected:
            raise ValueError(invalid)
        write_file(stage / "manifest.txt", PAL_MANIFEST if disc_id == PAL else RU_MANIFEST)
        _publish_pack(stage, target)
    return digest.hexdigest()


def install_hd(home, archive, disc_id=USA):
    from PyQt6.QtGui import QImage
    if archive.stat().st_size > 1 << 30:
        raise ValueError("Архив больше 1 ГиБ.")
    with archive.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
        if digest == HD_SHA256[USA if disc_id == PAL else PAL]:
            raise ValueError("Выберите HD-пакет для региона этого диска.")
        home = region_home(home, disc_id)
        home.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(stream) as pack, tempfile.TemporaryDirectory(dir=home) as scratch:
            files = pack.infolist()
            if not 1 <= len(files) <= 16384 or sum(f.file_size for f in files) > 1 << 30:
                raise ValueError("Пустой или слишком большой пакет.")
            total = 0
            stage = Path(scratch) / "hd"
            stage.mkdir()
            for item in files:
                match = KEY.fullmatch(item.orig_filename)
                if not match or item.file_size > 256 << 20 or item.flag_bits & 1:
                    raise ValueError("Недопустимый ключ GX, размер или шифрование.")
                w, h = (int(s) * 4 for s in match.groups())
                total += w * h * 4
                if max(w, h) > 4096 or total > 1 << 30:
                    raise ValueError("Пакет превышает лимит 4096×4096 или 1 ГиБ RGBA.")
                raw = pack.read(item)
                if raw[:8] != b"\x89PNG\r\n\x1a\n" or raw[16:24] != struct.pack(">II", w, h):
                    raise ValueError("Ожидается PNG в масштабе 4×.")
                img = QImage.fromData(raw, "PNG").convertToFormat(QImage.Format.Format_RGBA8888)
                if (img.width(), img.height()) != (w, h):
                    raise ValueError("Повреждён PNG.")
                with (stage / (item.filename[:-4] + ".rgba")).open("xb") as out:
                    out.write(img.constBits().asstring(img.sizeInBytes()))
            (stage / "SHA256").write_text(digest + "\n")
            _publish_pack(stage, home / "hd")
    return digest


if __name__ == "__main__":
    import releases, ru_patch
    action, root, path, *extra = sys.argv[1:]
    try:
        # A selected disc may have been replaced since the launcher opened.
        if action in ("get-ru", "get-hd", "update", "ru", "hd"):
            disc = Path(extra[0] if extra else "") if action in ("ru", "hd") else Path(path)
            disc_id = verify_image(disc) if disc.is_file() or action != "ru" else USA
        if action == "build":
            prepare(Path(root), Path(path))
        elif action == "archive":
            import disc_archive
            _, imported = disc_archive.import_archive(Path(root), Path(path))
            print(imported.name)
        elif action == "disc":
            import_disc(Path(root), Path(path), *extra)
        elif action == "hd":
            print("SHA-256", install_hd(Path(root), Path(path), disc_id))
        elif action == "ru":
            if ru_patch.is_patch(Path(path)):
                digest = ru_patch.install_ru_patch(Path(root), Path(extra[0] if extra else ""), Path(path))
            else:
                digest = install_ru(Path(root), Path(path), disc_id)
            releases.receipt(region_home(Path(root), disc_id), "ru").unlink(missing_ok=True)
            print("SHA-256", digest)
        elif action in ("get-ru", "get-hd", "update"):
            home = Path(root)
            kinds = releases.pending(home, disc_id) if action == "update" else [action[4:]]
            for kind in kinds:
                releases.install(home, Path(path), kind)
        else:
            raise SystemExit("Unknown action")
    except (ValueError, OSError, ImportError, zipfile.BadZipFile, subprocess.CalledProcessError) as err:
        from english import TEXT
        message = str(err)
        if os.getenv("SHREK_UI", "en") == "en":
            message = TEXT.get(message, message)
        raise SystemExit(message)
