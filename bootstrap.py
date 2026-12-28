"""Start the desktop launcher with an optional disc image, or check the setup offline."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile


PORT = Path(__file__).resolve().parent / "extra-large-recomp"
LAUNCHER = PORT / "launcher"


def missing_tools():
    tools = ["cmake", "ninja"]
    if os.name == "nt":
        tools.extend(["cl", "link", "rc"])
    else:
        tools.extend([os.environ.get("CC", "cc"), os.environ.get("CXX", "c++"), "pkg-config"])
    missing = [tool for tool in tools if not shutil.which(tool)]
    if "cmake" not in missing:
        version = subprocess.check_output(["cmake", "--version"], text=True)
        match = re.search(r"cmake version (\d+)\.(\d+)", version)
        if not match or tuple(map(int, match.groups())) < (3, 20):
            missing.append("CMake >= 3.20")
    if os.name != "nt" and "pkg-config" not in missing:
        if subprocess.run(["pkg-config", "--exists", "sdl2"]).returncode:
            missing.append("SDL2 development files")
    return missing


def main():
    if sys.version_info < (3, 11):
        sys.exit("Install Python 3.11 or newer and try again.")
    check = sys.argv[1:] == ["--check"]
    if not check and len(sys.argv) > 1:
        image = Path(sys.argv[1]).absolute()
        if len(sys.argv) != 2 or image.suffix.lower() not in (".iso", ".ciso") or not image.is_file():
            sys.exit("Usage: bootstrap.py [--check | path/to/game.iso | path/to/game.ciso]")
        sys.argv[1] = str(image)
    if not (LAUNCHER / "launcher.py").is_file():
        sys.exit("Extract the entire launcher archive before running it.")
    issues = missing_tools()
    if issues:
        print("Missing build tools: " + ", ".join(issues) + ". See README.md.", file=sys.stderr)
        if check:
            return 1
    try:
        from PyQt6.QtCore import PYQT_VERSION
        from PyQt6.QtWidgets import QApplication
        ready = 0x060500 <= PYQT_VERSION < 0x070000
    except ImportError:
        ready = False
    if not ready:
        if check:
            sys.exit("PyQt6 >= 6.5 is missing. Run without --check for first-time setup.")
        env = PORT / ".venv"
        python = env / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
        if not python.is_file():
            subprocess.run([sys.executable, "-m", "venv", env], check=True)
        subprocess.run([python, "-m", "pip", "install", "-r", LAUNCHER / "requirements.txt"], check=True)
        return subprocess.call([python, "-B", LAUNCHER / "launcher.py", *sys.argv[1:]])

    sys.path.insert(0, str(LAUNCHER))
    import launcher
    if not check:
        return launcher.main()
    os.environ["QT_QPA_PLATFORM"] = "offscreen"
    app = QApplication([])
    with tempfile.TemporaryDirectory(prefix="Launcher check ") as tmp:
        window = launcher.Launcher(Path(tmp))
        if window.lang.currentText() != "English" or window.game_lang.currentData() != "en":
            sys.exit("Unexpected default language")
        window.close()
        app.processEvents()
    print("PASS  desktop launcher, default English, Qt and build tools")
    return 0


if __name__ == "__main__":
    sys.exit(main())
