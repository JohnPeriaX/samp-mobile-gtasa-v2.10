# SA-MP Mobile

**English | [ไทย](README.th.md) | [简体中文](README.zh-CN.md)**

SA-MP Mobile is an Android client for playing on SA-MP and open.mp servers with **GTA: San Andreas Android v2.10**. The Android app handles the launcher and device integration; the native C++ library, `libSAMPMOBILE.so`, handles the game-side work. Builds are available for `arm64-v8a` and `armeabi-v7a`.

**Source credit:** This working project uses the SA-MP Mobile codebase published at [siwode1/samp-mobile](https://github.com/siwode1/samp-mobile/). Earlier project history and retained file notices also credit [Alyn SA-MP Mobile](https://github.com/Fiki-io/Alyn-Samp-Mobile). See [NOTICE](NOTICE) for the attribution and legal details.

## What is in this repository?

The project brings together an Android launcher and the native client. The launcher manages installation, settings, server lists, game files and mods. The native side covers the SA-MP connection and protocol, game integration, rendering, touch controls, voice and related in-game features.

The code is intended to follow PC SA-MP / open.mp behaviour wherever network compatibility matters. Mobile-specific changes are kept around Android lifecycle and permissions, touch input, display handling and device integration. When changing packet formats, sync data, combat logic or vehicle behaviour, check the matching PC/open.mp reference before changing the implementation.

The repository is maintained as source code. It does **not** include Rockstar game binaries, the full game data or commercial fonts. Those files must come from a copy of the game that you are entitled to use.

## Build it

For routine builds, start with **`build_tool.bat`** in the repository root. It opens a bilingual menu and guides you through the available tasks:

1. **Bundled APK** — includes the selected game-data package in the APK.
2. **Plain APK** — builds the app without embedding game data.
3. **Game-data ZIP** — creates a ZIP for import from the phone.
4. **Extract GTA:SA runtime** — prepares the local game libraries needed by the build.

### Before the first build

Put the required files in the root-level `dist/` folder:

- The **GTA:SA Android v2.10 APK**, with a filename beginning with `gtasa`. If you have separate 32-bit and 64-bit packages, you can place both there.
- The game-data `.obb` files (`main` and `patch`), or a full APK that contains the game data. These are needed when building a game-data package.
- Optionally, an open-source Chinese font file (`.ttf`, `.ttc` or `.otf`) with `font` in its filename.

The build menu can help locate the Android SDK and write `local.properties`. It can also ask for the PC GTA:SA / SA-MP 0.3.7 folder if it cannot find it automatically.

Choose **option 4** once to extract the game runtime. After that, choose the build you need. Finished files are placed in:

- `build/apk/` — APK output.
- `build/gamedata/` — game-data ZIP output.

### Build requirements

| Tool | Version used by this project | Notes |
|---|---:|---|
| JDK | 17–21 | JDK 21 is recommended. Gradle 8.13 does not support JDK 25+. |
| Android SDK | API 35 | Platform 35 and Build-Tools 35 are required. |
| Android NDK | 25.1.8937393 | Pinned in `app/build.gradle`. |
| CMake | 3.22.1 | Install through Android Studio SDK Manager. |
| Gradle | 8.13 | The Gradle Wrapper is included. |
| Python | 3.10+ | Used by the scripts in `tools/`. The game-data builder also needs `numpy`. |

The React Web Launcher is now enabled by default. Install Node.js and npm, then install the locked web dependencies once from the repository root:

```powershell
cd web_launcher
npm ci
cd ..
```

Gradle builds the static Web bundle and packages it into the APK automatically. The launcher runs offline in Android System WebView; it does not require a Node.js server on the phone. A temporary developer recovery build can use `-PsampWebLauncher=false` while migration is incomplete.

For a direct debug build, set `JAVA_HOME` to a supported JDK and run:

```powershell
.\gradlew.bat assembleDebug
```

The build scripts are the recommended route for everyday use because they handle the project-specific preparation steps.

## APK and game-data options

| Build | What you install | Approximate size | When to use it |
|---|---|---:|---|
| Bundled | One APK; extract the data on first launch | Lite: 530 MB; Full: 1.6 GB | Easiest install for a test device or player. |
| Split | Plain APK plus a game-data ZIP imported in the launcher | APK: 60 MB; ZIP: 1.0–2.1 GB | Useful when the app and game data need separate updates. |

Lite omits streamed audio. Full includes it. Both editions use the same package name and signing identity in the standard build setup, so one can be installed over the other. Allow enough free storage for both the downloaded APK and the extracted files; the full edition needs around 4 GB free during installation and extraction.

The test-signing key at `dist/friends.jks` is generated for local builds. Keep it if you want later builds to install as updates over earlier test builds.

## Import game data on the phone

For a split build, copy `gamedata-lite.zip` or `gamedata-full.zip` to the phone. Open the launcher and go to **Settings → File Verification → Local Import**, then choose the ZIP. The launcher extracts the files into the app's private storage and keeps the existing settings and server list.

There is no need to copy files manually into `Android/data/`. The missing-game-data prompt shown when joining a server also provides an import shortcut.

## Tests and checks

You can run the repository checks without a phone:

```powershell
python tests/check.py
python tests/check.py --full
python tests/check.py --release
```

The first command runs the quick checks. `--full` also runs the native C++ and JVM tests. `--release` adds the release checks, including Android Lint and checks that the local game files and APK are present. See [tests/README.md](tests/README.md) for what each stage covers.

For details about build scripts and internal tools, see [tools/README.md](tools/README.md).

## Important compatibility notes

- Use **GTA:SA Android v2.10**. The memory layout in newer v2.11+ releases is not compatible with this client.
- Keep the Android packaging and memory-tagging settings documented in the project unchanged unless you have tested the impact on AML / MonetLoader and the game process.
- If the extracted `libGTASA.so` predates the fix dated 2026-11-23, re-run the extraction step and rebuild before testing on an x86 emulator.
- Do not commit extracted game files, signing keys, local SDK paths or private signing credentials.

## Credits, licenses and game assets

The project code is released under **GNU GPL v3.0**. Keep the existing author notices in source files and include the license when sharing modified source. Third-party components have their own licenses; see [Third-party notices](third_party/licenses/THIRD_PARTY_NOTICES.md).

The source lineage credited by this working tree is:

- [siwode1/samp-mobile](https://github.com/siwode1/samp-mobile/) — SA-MP Mobile codebase used as the source for this work.
- [Alyn SA-MP Mobile](https://github.com/Fiki-io/Alyn-Samp-Mobile) — earlier upstream project credited in the source history.

GTA: San Andreas and its game data are owned by their respective rights holders. This project is not affiliated with Rockstar Games, Take-Two Interactive or the SA-MP team. Do not publish APKs or ZIPs that contain proprietary game files. Read [NOTICE](NOTICE) before redistributing anything.
