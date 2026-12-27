# Build from your disc

Start in the root of the extracted repository. Keep **extra-large-recomp** and **tools** together. The modified runtime, symbol map and build scripts are included. Your own disc supplies the executable and game data.

## Disc formats

The build selects a symbol map from the disc ID and checks the SHA-1 of the extracted `main.dol` before compiling.

| Disc | ID | DOL bytes | SHA-1 |
| --- | --- | ---: | --- |
| USA | GS9E6S | 3,966,368 | `ee002e65d380f4ecfc9e1494487ec44f819ebec1` |
| Europe | GS9P6S | 3,936,640 | `11735321a44712d68279ee004effc1ab125bf8e0` |

Extract a ZIP or 7z archive first. Use ISO or CISO for the command line and Android. The desktop launcher also converts RVZ and WIA when [dtk](https://github.com/encounter/decomp-toolkit) is on PATH. Allow 1.46 GB of additional space for conversion.

## Desktop requirements

Install Python 3.11 or newer, CMake 3.20 or newer, Ninja, and a C++20 compiler. The start script creates a local virtual environment and installs PyQt6 if needed. The first dependency installation requires internet access. Once installed, pass `--check` to the start script to test the toolchain and launcher without opening your game.

### macOS

Install Xcode Command Line Tools and the following Homebrew packages.

```sh
brew install python cmake ninja pkg-config sdl2
./Start.command
```

### Windows

Install Visual Studio 2022 Build Tools with **Desktop development with C++** and a Windows SDK. Make Python, CMake and Ninja available on PATH. Open **Start.cmd**. CMake fetches and builds SDL2 on the first run.

To cross-compile from macOS with MinGW-w64, run the following command. The output is under **workspace/builds/build/windows-x64**.

```sh
sh extra-large-recomp/scripts/build-windows.sh "/path/to/game.iso"
```

### Linux and Steam Deck

For a local build on Debian 12 or Ubuntu 24.04, run these commands.

```sh
sudo apt install build-essential python3 python3-venv cmake ninja-build pkg-config libsdl2-dev libgl-dev
sh Start.sh
```

For a separate Linux x86-64 build, install Docker with linux/amd64 support and run the following command from a desktop computer.

```sh
sh extra-large-recomp/scripts/build-deck.sh "/path/to/game.iso" "/path/to/Deck build"
```

The first step builds a Debian toolchain. The compilation step mounts the source tree and disc read-only with container networking disabled. To reuse an existing compatible toolchain, set `SHREK_DECK_IMAGE` to your local image name.

For Europe, use the **GS9P6S** subdirectory of the output. Copy the matching **Play.sh** and **shrek** to a private folder on the handheld. Place your own **game.iso** or **game.ciso** beside them. Run **sh Play.sh** in Desktop Mode or add the executable script to Steam as a non-Steam game. The script starts in fullscreen at 16:10. It stores saves under **$XDG_DATA_HOME/ShrekExtraLarge**, defaulting to **~/.local/share/ShrekExtraLarge**. European saves go under **GS9P6S** inside that folder. The handheld needs a compatible glibc, SDL2 and OpenGL. The build directory contains private generated code. Keep it on your build computer.

### Manual desktop build

```sh
python3 extra-large-recomp/launcher/library.py build "$HOME/ShrekExtraLarge" "/path/to/game.iso"
SHREK_HOME="$HOME/ShrekExtraLarge" sh Start.sh
```

USA builds and saves stay in the selected folder. European builds and saves go in its **GS9P6S** subdirectory. With a European executable, set `GCN_LANGUAGE` to `en`, `de`, `fr`, `es` or `it` when starting the game directly. The default is English.

The launcher normally manages its own app data directory. Set `SHREK_HOME` to use a specific folder. Use a separate directory for each player library.

### Desktop options

The Graphics tab controls anti-aliasing, lighting and interpolation. For a manual launch, use the same options directly on the game executable.

```sh
GCN_AUDIO_CHANNELS=6 ./shrek "/path/to/game.iso" --aa=msaa4 --lighting=pixel --refresh=360
```

Choose one of `off`, `fxaa`, `msaa2`, `msaa4` or `msaa8` for `--aa`. Lighting accepts `vertex` (default) or `pixel`. Omit `--refresh` for original timing or choose an integer from 60 through 360. This sets an interpolation target and leaves the display mode alone. The six-channel SDL option derives 5.1 from stereo. Omit the environment variable for stereo.

## Android

Use an ARM64 Android 9+ device with OpenGL ES 3.0 or later. To build on macOS or Linux, install JDK 17, Android SDK Platform 36, Build Tools 36.0.0, NDK 28.2.13676358, CMake, Ninja, Python, zip and unzip. Set **ANDROID_HOME** and **JAVA_HOME** to their installation directories.

```sh
sh extra-large-recomp/scripts/build-android.sh "/path/to/game.iso"
```

Look in **workspace/builds/build/android-arm64** for the USA **shrek-debug.apk** or in its **GS9P6S** subdirectory for the European APK. The European app has its own package name, icon label, app data and signing key. You can install both. Select the same region of disc used to build the APK. Keep the local debug key if you want to install updates without uninstalling. Export saves first. The APK includes code built from your disc and is for personal use.

## Checks

After building from a disc, run the branch test in that region's CMake build directory. It links the generated code with silent audio and graphics stubs, uses synthetic memory and does not open your saves.

```sh
cmake --build . --target shrek_branch_check
./shrek_branch_check
```

From the repository root, run these checks with PyQt6 available in your chosen Python environment.

```sh
python3 -B -m unittest discover -s extra-large-recomp/tests -v
sh extra-large-recomp/scripts/check-controller.sh
sh extra-large-recomp/scripts/check-graphics.sh
sh extra-large-recomp/scripts/check-msaa.sh
sh extra-large-recomp/scripts/check-pixel-lighting.sh
sh extra-large-recomp/scripts/check-audio-51.sh
sh extra-large-recomp/scripts/check-hd-texture.sh
sh extra-large-recomp/scripts/check-memcard.sh
sh extra-large-recomp/scripts/check-threads.sh
```

For the optional translation integrity test, set **SHREK_TEST_DISC** to a full USA ISO and **SHREK_TEST_PATCH** to the downloaded **Shrek-RU-patch.zip** before running the Python tests. The test creates a temporary CISO and verifies both formats. With a JDK installed it also checks the Java installer.
