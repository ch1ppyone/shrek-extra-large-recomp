<div align="center">

<img src="extra-large-recomp/launcher/art/logo.png" width="355" alt="Shrek Extra Large Recomp">

# Shrek Extra Large Recompiled

**Play the GameCube adventure on Windows, macOS, Linux and Android using your own USA or European disc.**

[![Release 1.0.0](https://img.shields.io/badge/release-v1.0.0-1267cf?style=flat-square&logo=github)](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0)
[![Mods](https://img.shields.io/badge/mods-optional-8d591e?style=flat-square)](#optional-mods)
[![GameCube USA and Europe](https://img.shields.io/badge/GameCube-USA%20%2B%20Europe-343943?style=flat-square)](docs/BUILD.md#disc-formats)
[![AI-assisted](https://img.shields.io/badge/AI--assisted-7950f2?style=flat-square)](#ai-usage--contribution-policy)

[![Platforms](https://img.shields.io/badge/Windows_%C2%B7_macOS_%C2%B7_Linux_%C2%B7_Android-252529?style=flat-square)](#supported-platforms)
[![4× HD textures for USA and Europe](https://img.shields.io/badge/HD_textures-4%C3%97_USA_%2B_PAL-007a82?style=flat-square)](#texture-comparison)
[![Russian text for both regions](https://img.shields.io/badge/Russian_text-USA%20%2B%20Europe-417047?style=flat-square)](#optional-mods)

[Downloads](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0) · [Quick start](#quick-start) · [Platforms](#supported-platforms) · [Launcher](#launcher) · [Android](#android) · [Mods](#optional-mods) · [HD comparison](#texture-comparison) · [Controls and saves](#controls-and-saves) · [Build guide](docs/BUILD.md) · [AI policy](#ai-usage--contribution-policy)

</div>

> **Bring your own game.** Use your own GameCube copy of *Shrek Extra Large*, either USA (`GS9E6S`) or Europe (`GS9P6S`). This repository includes the launcher, port and build tools. On desktop, your computer compiles the game locally. Android imports data from your disc. Keep your disc image and locally generated game files private.

> **AI-assisted development:** This project was developed with extensive assistance from AI coding tools, including OpenAI Codex.
>
> **Experimental project:** This project is an experiment exploring how far AI-assisted reverse engineering, game recompilation, and software development can go.

## Quick start

### Windows 10 and 11 x64

1. Download **Shrek-Extra-Large-Launcher-x64.exe** from the [Windows release](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0). Run it and leave **Open the launcher** checked.
2. Drop your USA or European game image into the window. An ISO, CISO, RVZ, WIA or an unencrypted ZIP or 7z with one ISO or CISO works. Keep a directly selected ISO or CISO available for play.
3. Wait for the first local build, then press **Play**. English is the default. The other disc works in the same launcher and gets its own saves.

The installer includes the build tools and runs under your Windows account. You can install, build and play offline. The installer is unsigned. Compare the file's SHA-256 with the value on the release page before running it.

### Android 9+ · ARM64

1. Install **Shrek-Extra-Large-Android-arm64.apk** from the [same release](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0). The signed APK includes native code for both regions and requires your own disc image.
2. Tap **Choose ISO or CISO**, select your disc, choose a memory card slot and press **Play**. You can import the other region later.
3. For an unobstructed view, open **Settings → Display** and choose **4:3 · side controls**. The game stays centred between two touch panels. On narrower screens it scales down to leave room for both hands.

### From source on desktop

1. Download the [source ZIP](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/download/v1.0.0/Shrek-Extra-Large-Source.zip) or clone this repository. Extract the entire folder to a writable location.
2. Install the [build requirements for your system](docs/BUILD.md). Run `sh Start.sh` in the extracted folder on macOS or Linux. On Windows, open **Start.cmd**.
3. Drop your ISO or CISO onto the launcher, or select **Browse**. A ZIP or 7z containing one disc also works on [supported systems](docs/BUILD.md#disc-formats). The launcher identifies the disc, checks its executable and builds the game on first use.
4. Press **Play**. The first memory card is ready to use. English is the default for both the launcher and the game. Change them independently.

The [same release](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0) offers optional language and graphics packs. The launcher selects the matching language patch. You can play offline once the game has been built.

### RecompLauncher

The [project manifest](.recomp.json) lists both supported discs. The [RecompLauncher profile](recomplauncher.json) is for the extracted desktop sources with the [build requirements](docs/BUILD.md#desktop-source-requirements) installed. Select one ISO or CISO. The profile passes its path to `Start.cmd` on Windows or `Start.sh` on macOS and Linux. The Shrek launcher verifies the region and prepares the game. Press **Play** when ready.

The Windows installer and Android APK work independently of RecompLauncher.

## Supported platforms

| Target | Current build | Start here |
| --- | --- | --- |
| macOS · Apple Silicon | Native desktop build and launcher tested | [macOS](docs/BUILD.md#macos) |
| Windows · x64 | Per-user installer and offline build tested in Wine. Native Windows testing pending | [Windows](docs/BUILD.md#windows) |
| Linux · x86-64 | Docker build verified, Steam Deck testing pending | [Linux and Steam Deck](docs/BUILD.md#linux-and-steam-deck) |
| Android · ARM64 | Dual-region APK. HD downloads and side controls tested on the Android 16 emulator. Physical device testing pending | [Android](docs/BUILD.md#android) |

## Launcher

| Game and disc switching | Graphics | Controls |
| --- | --- | --- |
| [![Game tab](docs/images/launcher.png)](docs/images/launcher.png) | [![Graphics tab](docs/images/graphics.png)](docs/images/graphics.png) | [![Controller settings](docs/images/controls.png)](docs/images/controls.png) |

On desktop, use the language selector under the artwork to switch the launcher between English and Russian. **Game language** controls the game separately. The European disc includes English, German, French, Spanish and Italian. English is the default.

Open either disc in the same launcher. Once you have opened both, use **Switch to USA** or **Switch to Europe** to return to the other disc. Each region has its own language setting, HD pack, memory cards and backups. Existing USA saves stay in place. On Android, the [combined APK](docs/BUILD.md#android) accepts ISO and CISO directly.

Start with **4:3** for the original framing. On desktop, **16:9**, **16:10** and **21:9** show more of the 3D world. Menus and movies keep their original proportions. Render scale, anti-aliasing and texture filtering work independently of the HD pack.

**Anti-aliasing** offers FXAA or MSAA at 2×, 4× and 8×. MSAA smooths polygon edges. The log shows the sample count supported at your chosen resolution. Start at 2× if performance drops.

**Per-pixel lighting** calculates light across the surfaces of lit models. Leave it off for the original vertex lighting. The first appearance of a new material can take longer while the driver compiles its shader.

**5.1 from stereo** in the Game tab sends the original mix to six channels. The centre carries shared audio, the surrounds carry stereo differences and the subwoofer receives low frequencies. The game defaults to stereo and falls back to it if six channels are unavailable.

**Interpolation** offers desktop targets from 60 to 360 FPS. It draws intermediate positions for matching geometry between game frames. The original game still controls physics and input timing. During cuts, movies and demanding scenes the renderer can skip intermediate frames. Actual frame rate depends on your display and GPU.

**Fast loading** shortens the simulated DVD transfer delay. Turn it off if a transition behaves unexpectedly.

### Android

| Android launcher | 4:3 with side controls |
| --- | --- |
| [![Android launcher with the USA disc ready and three memory card slots](docs/images/android-launcher.png)](docs/images/android-launcher.png) | [![The swamp on Android with touch controls outside the game view](docs/images/android-game.png)](docs/images/android-game.png) |

Both screenshots were captured on the Android 16 emulator at 1600 × 720. The gameplay shot uses the USA disc with the Russian and HD packs enabled. In **Settings → Display**, choose **4:3 · side controls** to keep both thumbs outside the game. Here the centre view is 960 × 720.

Choose a slot on the home screen and tap **Manage** to import, export or restore its memory card. **Settings → Input** changes the button prompts. Tap **Done** to return to the launcher.

## Optional mods

Open your disc first. The launcher checks its game ID and executable, then selects the matching HD pack and translation. Both are optional. Switch discs at any time to use that region’s installed mods.

**Android** · Open **Settings → Mods** and tap **Download from GitHub** or **Import ZIP**. Once you install the matching language patch, **Settings → Game** offers Russian for the interface and game separately. Allow 1.2 GB of free space to install HD for USA or 1.3 GB for Europe.

**Desktop** · Choose **Get RU from GitHub** once per disc. For an offline install, use **Shrek-RU-patch.zip** for USA or **Shrek-RU-PAL-patch.zip** for Europe.

On the European build, choose **Русский** in the launcher to add a sixth entry to the game's language screen. Confirm it for Russian text with English voices. Choosing one of the five original languages reloads the original menu font and the selected disc files.

| Mod | What changes | Desktop install |
| --- | --- | --- |
| Russian text · 5 MB | Menus, the mission book, signs and system messages. The opening and ending books keep their original movie pages and voices. Translation coverage is still being checked. | **Game → Get RU from GitHub**, then choose **Русский** |
| [USA HD 4× v2 · 283 MB](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/download/v1.0.0/Shrek-HD-4x-v2.zip) | 543 textures for clothing, faces, terrain, the map, interface and effects | **Graphics → Get HD from GitHub** |
| [Europe HD 4× v2 · 321 MB](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/download/v1.0.0/Shrek-HD-4x-PAL-v2.zip) | 561 textures, including swamp signs for all five disc languages and the optional Russian patch | **Graphics → Get HD from GitHub** |

The desktop launcher and Android app download mods directly from GitHub without signing in. Both check each file’s size and SHA-256 before installation. On desktop, enable **Update GitHub mods when the launcher starts** to install updated packs when a new launcher version changes the expected files.

**Already using v1.0.0?** For European HD support, install the current [launcher or Android APK (build 6)](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/v1.0.0). Existing USA HD v2 installations stay in place. To install offline, choose the ZIP for your region from the table and select **Import ZIP**. The original **Shrek-HD-4x.zip** remains available for older USA launchers.

The RU patch rebuilds localized archives from your own disc. It leaves the image untouched and requires no system fonts. Only writing that appears in the original game is translated. Dialogue alone never triggers an extra subtitle.

### Texture comparison

| Original | HD 4× v2 |
| --- | --- |
| [![The swamp with original textures](docs/images/textures-original.png)](docs/images/textures-original.png) | [![The swamp with HD textures](docs/images/textures-hd.png)](docs/images/textures-hd.png) |
| [![Grass and flowers under the swamp sign with original textures](docs/images/textures-original-detail.png)](docs/images/textures-original.png) | [![The same grass and flowers with HD textures](docs/images/textures-hd-detail.png)](docs/images/textures-hd.png) |
| [![Original shirt and vest](docs/images/textures-original-cloth.png)](docs/images/textures-original.png) | [![HD v2 shirt weave and vest grain](docs/images/textures-hd-cloth.png)](docs/images/textures-hd.png) |

Both screenshots show the same frame at 2560 × 1920 with the USA disc, 4:3 framing and per-pixel lighting. The crops show the grass below the sign and the weave of Shrek’s shirt at native resolution. Click a crop for the full scene or [open a second gameplay screenshot on the trail](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/download/v1.0.0/Shrek-HD-4x-v2-gameplay.png).

[![European build with HD textures and French text](docs/images/textures-pal.png)](docs/images/textures-pal.png)

The European build shown above uses the French disc language. The PAL pack includes four signs per language. Changing languages selects the corresponding artwork without another download. Russian signs appear only when playing with the separate Russian patch.

Real-ESRGAN processed the world, character and interface textures, including the 20 PAL sign variants. Selected materials and the mission book icon use additional detail created with OpenAI ImageGen. The game loads the finished textures locally.

## Controls and saves

Use the **Controls** tab to bind the keyboard, remap an SDL controller and set the dead zones of both sticks. The right stick controls the camera.

**Button prompts → Auto** follows the last active device. Choose Keyboard, Xbox, PlayStation, Nintendo Switch or GameCube to keep one style. Menus and tutorials show button names. The mission book shows icons on its pages, including your desktop remaps. With the default keyboard layout, use **X** to select, **Z** to go back and **Enter** to close the book.

On Android, using a physical controller or keyboard hides the touch controls. In side controls mode, tap either side panel to bring them back. Tapping the game image leaves the input device unchanged.

| GameCube | Keyboard | SDL controller |
| --- | --- | --- |
| Move | Arrow keys | Left stick |
| A / B / X / Y | X / Z / C / S | A / X / B / Y |
| L / R / Z | Q / W / D | LT / RT / RB |
| Start | Return | Start |
| D-pad | I / K / J / L | D-pad |

Choose one of three independent memory cards before playing. Desktop makes a backup before launch. Open **Saves** to export a 512 KiB RAW card or restore a backup. Export your cards before moving the game library or uninstalling the app.

## How it works

The build uses [gcn-recomp](https://github.com/ethannicholas/gcn-recomp) to translate PowerPC code from the disc into C. A native compiler builds that C code ahead of time. At runtime, indirect branches look up compiled functions by address. There is no PowerPC interpreter fallback. The game links to a runtime that handles GameCube graphics, disc reads, audio, input and memory cards.

Changing levels involves a **warm start**. The game passes 376 bytes of state across a restart of its entry point. The runtime resets the previous scene and resumes with the requested level. Progress on the memory card persists independently. A normal exit, an error and a request to manage the memory card each return a distinct status to the launcher.

## Troubleshooting

- **Disc rejected** — Check the region and revision. A full GameCube ISO is 1,459,978,240 bytes. Use [the build guide](docs/BUILD.md#disc-formats) for compressed formats.
- **The build stops** — Open **Log**, check the toolchain with the launcher’s `--check` option, then choose **Rebuild**.
- **A mod fails verification** — Use the ZIP from the linked release without repacking it. Check the original disc if the translation cannot be reconstructed.
- **Graphics glitches** — Return to 4:3 and GX filtering. Turn off interpolation, anti-aliasing, per-pixel lighting and HD textures. Re-enable options one at a time.

## AI Usage & Contribution Policy

This project uses AI tools for reverse engineering, code generation, debugging, optimization, documentation and tooling. Contributors review changes and test the results against the original game.

Both human-written and AI-assisted contributions are welcome, provided they:

- Are properly tested and reviewed.
- Respect third-party licenses and attribution requirements.
- Do not redistribute proprietary game code or assets without authorization.
- Are maintainable and do not introduce unnecessary complexity.

Contributors are responsible for the quality and correctness of their submissions, regardless of the tools used.

**The same quality, functionality and reliability standards apply to every contribution.**

## Credits and legal

An independent, non-commercial fan project by [ch1ppyone](https://github.com/ch1ppyone). Shrek Extra Large and its original content belong to their respective rights holders. This project is unaffiliated with the original developers, publisher and licensors.

The [included runtime](tools/gcn-recomp) is based on [Ethan Nicholas’s gcn-recomp](https://github.com/ethannicholas/gcn-recomp/tree/9e93f1bb7cc4a370af53c895e971fdcab55ed3fc) with changes for this game. See the [MIT license](tools/gcn-recomp/LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).
