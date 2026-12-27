<div align="center">

<img src="docs/images/logo.png" width="355" alt="Shrek Extra Large Recomp">

# Shrek Extra Large Recompiled

**Build the GameCube adventure from your own USA disc and play with the original presentation or a wider view.**

[![Status](https://img.shields.io/badge/status-in%20development-417047?style=flat-square)](#supported-platforms)
[![Mods](https://img.shields.io/badge/mods-alpha%201-8d591e?style=flat-square&logo=github)](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/mods-v0.1.0-alpha.1)
[![HD](https://img.shields.io/badge/HD_textures-4%C3%97-007a82?style=flat-square)](#optional-mods)
![Disc](https://img.shields.io/badge/GS9E6S-USA-343943?style=flat-square)
[![AI-assisted](https://img.shields.io/badge/AI--assisted-7950f2?style=flat-square)](#ai-usage--contribution-policy)

[Quick start](#quick-start) · [Platforms](#supported-platforms) · [Launcher](#launcher) · [Mods](#optional-mods) · [Controls and saves](#controls-and-saves) · [Build guide](docs/BUILD.md) · [AI policy](#ai-usage--contribution-policy)

</div>

> **Bring your own game.** You need the USA GameCube edition of *Shrek Extra Large* (GS9E6S). This repository includes the launcher, port and build tools. Your computer compiles the game locally. Keep your image, generated game code and resulting binaries private.

> **AI-assisted development:** This project was developed with extensive assistance from AI coding tools, including OpenAI Codex.
>
> **Experimental project:** This project is an experiment exploring how far AI-assisted reverse engineering, game recompilation, and software development can go.

## Quick start

1. Download the [source ZIP](https://github.com/ch1ppyone/shrek-extra-large-recomp/archive/refs/heads/main.zip) or clone this repository. Extract the entire folder to a writable location.
2. Install the [build requirements for your system](docs/BUILD.md). Open **Start.command** on macOS, **Start.cmd** on Windows or run **sh Start.sh** on Linux.
3. In **Game**, choose **Browse** and select your ISO or CISO. The launcher checks the disc ID and executable, then builds the game automatically on first use. Follow progress under **Log**.
4. Choose a memory card and press **Play**. English is the default for both the launcher and the game. Change them independently.

The [mod prerelease](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/mods-v0.1.0-alpha.1) contains two optional ZIPs. You can play offline once the game has been built.

## Supported platforms

| Target | Current build | Start here |
| --- | --- | --- |
| macOS · Apple Silicon | Native desktop build and launcher tested | [macOS](docs/BUILD.md#macos) |
| Windows · x64 | Cross-compiled from macOS, native Windows testing pending | [Windows](docs/BUILD.md#windows) |
| Linux · x86-64 | Docker build verified, Steam Deck testing pending | [Linux and Steam Deck](docs/BUILD.md#linux-and-steam-deck) |
| Android · ARM64 | Local debug APK, 4:3 and 16:9, device testing pending | [Android](docs/BUILD.md#android) |

## Launcher

| First launch | Graphics | Controls |
| --- | --- | --- |
| [![Game tab](docs/images/launcher.png)](docs/images/launcher.png) | [![Graphics tab](docs/images/graphics.png)](docs/images/graphics.png) | [![Controller settings](docs/images/controls.png)](docs/images/controls.png) |

Start with **4:3** for the original framing. On desktop, **16:9**, **16:10** and **21:9** show more of the 3D world. Menus and movies keep their original proportions. Render scale, FXAA and texture filtering are independent of the HD pack.

**Interpolation** targets 60, 120 or 144 displayed frames per second. It draws intermediate positions for matching geometry between game frames. The original game still controls physics and input timing. During cuts, movies and demanding scenes the renderer can skip intermediate frames. Actual frame rate depends on your display and GPU.

**Fast loading** shortens the simulated DVD transfer delay. Turn it off if a transition behaves unexpectedly.

## Optional mods

| Mod | What changes | Install |
| --- | --- | --- |
| Russian text · 5 MB | Menus, mission books, lettering on movie pages and more. Original voices stay intact. Translation coverage is still being checked. | **Game → Get RU from GitHub**, then choose **Русский** |
| HD 4× · 215 MB | 526 texture replacements for the world, map, interface and effects, including separate opacity masks | **Graphics → Get HD from GitHub**, then enable **HD textures 4×** |

For the private preview, desktop downloads use GitHub CLI. Run `gh auth login` with an account that has read access. Enable **Update GitHub mods when the launcher starts** to install newer verified packs when a launcher update changes the pinned version. Local ZIP imports stay under your control.

On Android, the download dialog accepts a read-only token for this repository. It is not saved. To avoid entering a token, download the two [release files](https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/tag/mods-v0.1.0-alpha.1) yourself and use the ZIP import buttons.

The RU patch rebuilds localized archives from your own disc. It leaves the image untouched and requires no system fonts. Only writing that appears in the original game is translated. Dialogue alone never triggers an extra subtitle.

## Controls and saves

Use the **Controls** tab to bind the keyboard, remap an SDL controller and set the dead zones of both sticks. The right stick controls the camera.

| GameCube | Keyboard | SDL controller |
| --- | --- | --- |
| Move | Arrow keys | Left stick |
| A / B / X / Y | X / Z / C / S | A / X / B / Y |
| L / R / Z | Q / W / D | LT / RT / RB |
| Start | Return | Start |
| D-pad | I / K / J / L | D-pad |

Choose one of three independent memory cards before playing. Desktop makes a backup before launch. Open **Saves** to export a 512 KiB RAW card or restore a backup. Export your cards before moving the game library or uninstalling the app.

## How it works

The build uses [gcn-recomp](https://github.com/ethannicholas/gcn-recomp) to translate PowerPC code from the disc into C. A native compiler links it to a runtime that handles GameCube graphics, disc reads, audio, input and memory cards.

Changing levels involves a **warm start**. The game passes 376 bytes of state across a restart of its entry point. The runtime resets the previous scene and resumes with the requested level. Progress on the memory card persists independently.

## Troubleshooting

- **Disc rejected** — Check the region and revision. A full USA ISO is 1,459,978,240 bytes. Use [the build guide](docs/BUILD.md#disc-formats) for compressed formats.
- **The build stops** — Open **Log**, check the toolchain with the launcher’s `--check` option, then choose **Rebuild**.
- **A mod fails verification** — Use the ZIP from the linked prerelease without repacking it. Check the original disc if the translation cannot be reconstructed.
- **Graphics glitches** — Return to 4:3, disable interpolation and HD textures, and restore GX filtering. Re-enable options one at a time.

## AI Usage & Contribution Policy

This project openly embraces AI-assisted development, including reverse engineering, code generation, debugging, optimization, documentation, and tooling.

Both human-written and AI-assisted contributions are welcome, provided they:

- Are properly tested and reviewed.
- Respect third-party licenses and attribution requirements.
- Do not redistribute proprietary game code or assets without authorization.
- Are maintainable and do not introduce unnecessary complexity.

Contributors are responsible for the quality and correctness of their submissions, regardless of the tools used.

**We judge contributions by their quality, functionality, and reliability — not by whether they were written by hand or with AI assistance.**

## Credits and legal

An independent, non-commercial fan project by [ch1ppyone](https://github.com/ch1ppyone). Shrek Extra Large and its original content belong to their respective rights holders. This project is unaffiliated with the original developers, publisher and licensors.

The [included runtime](tools/gcn-recomp) is based on [Ethan Nicholas’s gcn-recomp](https://github.com/ethannicholas/gcn-recomp/tree/9e93f1bb7cc4a370af53c895e971fdcab55ed3fc) with changes for this game. See the [MIT license](tools/gcn-recomp/LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).
