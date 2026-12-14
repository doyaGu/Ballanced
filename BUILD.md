# Ballanced build system

Use the root CMake presets to build Player and NeMo2 together. Manual configure
commands are useful for other generators or architectures.

Install CMake and an SDL3 development package. CMake reports the minimum versions
from `CMakeLists.txt` and `cmake/BallanceOptions.cmake`. If SDL3 lives outside the
standard package search paths, set `CMAKE_PREFIX_PATH`.

## Getting the source

### Fresh clone

```bash
git clone --recurse-submodules https://github.com/doyaGu/Ballanced.git
```

### Updating an existing clone

Clones created before `sdl` became the default branch should switch to it before updating:

```bash
git switch sdl
git pull --ff-only
git submodule update --init --recursive
```

If a submodule URL changed (e.g. after a `.gitmodules` edit):

```bash
git submodule sync --recursive
git submodule update --init --recursive
```

### Checking submodule state

```bash
git submodule status --recursive
```

A line prefixed with `-` means that submodule is not initialized. Run `git submodule update --init --recursive` to fix it.

## Recommended commands

Configure:

```bash
# Windows x86
cmake --preset windows-x86-runtime

# Windows x64
cmake --preset windows-x64-runtime

# Linux x64
cmake --preset linux-x64-runtime

# macOS ARM64
cmake --preset macos-arm64-runtime
```

Build and stage:

```bash
cmake --build --preset windows-x86-runtime-stage-release
```

Run layout checks:

```bash
ctest --preset windows-x86-runtime-stage-release
```

Output path: `build/<configure-preset>/stage/`. For `windows-x86-runtime`:

```
build/windows-x86-runtime/stage/Bin/Player.exe
```

Build the release package for the configured platform and linkage:

```bash
cmake --build --preset windows-x86-runtime-package
```

The `dist` target stages the runtime, then writes the release packages of its
platform and variant into `dist/`. `<variant>` is `modular` for the `runtime`
presets and `static` for the `static` presets.

- `Ballance-<version>-<platform>-<variant>.zip` on Windows and `.tar.gz` on Linux
  unpack into one folder of the same name that holds the runtime, `README.txt`
  (installation steps for players), `LICENSE.txt` and `VERSION.txt` (the
  Ballance, Player and engine revisions). `Bin/Installer` copies the
  player's original game data next to `Bin`.
- `Ballance-<version>-<platform>-<variant>.dmg` on macOS holds only
  `Ballance.app`, which carries the runtime, `LICENSE.txt` and `VERSION.txt`,
  and `Ballance Installer.app`, which copies the player's original game data to
  `~/Library/Application Support/Ballance/Game`.
- The modular variant also yields `Ballance-<version>-<platform>-setup`, which
  installs the modular package and copies the game data with Ballance Installer.
  The Windows and Linux setups install `installed-files.txt`, the list of their
  files, and remove only those when they update or uninstall, so mods stay:
  - `.exe` on Windows, a per-user NSIS setup with a Start menu shortcut and an
    uninstaller. Without NSIS (`makensis`) it is skipped, unless
    `-DBALLANCE_REQUIRE_SETUP=ON` is configured, as releases do.
  - `.pkg` on macOS, a macOS Installer package that puts both apps into
    `/Applications` (`cmake/CreateMacOSSetup.cmake`).
  - `.run` on Linux, a self-extracting shell script that installs for the
    current user into `~/.local/share/Ballance`, with an application menu entry
    and an `uninstall.sh`.

Game assets from `BALLANCE_ASSETS_ROOT` are left out of every package, and the
zip, tar.gz and dmg packages are verified before and after archiving. Set
`BALLANCE_DIST_DIR` to write elsewhere and `BALLANCE_PACKAGE_PLATFORM` to
override the platform label.

CI builds the same target. Pushing a `v<version>` tag that matches the project
version runs `.github/workflows/release.yml`, which builds all twenty-three packages
and publishes them with `SHA256SUMS.txt` and a download table as a draft release.

## Graphics modules

The default stage includes `CKSdlGpuRasterizer` and `CKGLRasterizer`. A modular
build installs both under `RenderEngines`. A static build registers them in
Player. Select the same combination when rebuilding the engine and Player.
With one rasterizer the generated configuration selects it directly. NULL
remains available for diagnostics through `--rasterizer null`.

Enable `CKRE_BUILD_WEBGPU_RASTERIZER` to add WebGPU after OpenGL in automatic
selection. Choose `wgpu-native` or `dawn` with `CKRE_WEBGPU_PROVIDER` and point
`CKRE_WEBGPU_ROOT` at the corresponding SDK. See the
[native build notes](Source/NeMo2/Source/RenderEngine/src/CKRasterizer/CKWebGPURasterizer/README.md)
for runtime dependencies and the [Web Player guide](web/README.md) for
Emscripten, browser tests and the private preload option.

OpenGL builds use Python 3.9+ to generate embedded GLSL from the engine
shader sources. No external shader compiler is required. To check a stage
with game assets, run Player from its Bin directory with `--rasterizer opengl`,
then `--rasterizer sdlgpu`. Use `--rasterizer auto` with
`CKRE_SDL_GPU_DRIVER=unavailable` to verify a single retry before loading.
For an automated check, enable `BUILD_TESTING` and build the optional
`PlayerRasterizerSmoke` target. Use a stage built from the same checkout.
The executable stays outside release packages. Run one case at a time and
leave the Player window focused. Each run needs a new output directory.

```sh
cmake --build <build> --target PlayerRasterizerSmoke
python3 tests/player/player_rasterizer_smoke.py \
    --stage <stage> --player <build>/tests/player/PlayerRasterizerSmoke \
    --output <captures>/opengl --rasterizer opengl
```

The test uses private copies of the configuration and save database. It
opens Level 01 through the menu, exits the tutorial, checks the wood ball,
resizes the window, sends movement input and checks the resulting position.
It keeps three captures and the logs for review. Add `--fullscreen` to check
both fullscreen transitions and capture the results. Use `--twilight-zone`
with an installation that includes Level 13 to test its rotating menu and
stone ball. This case briefly moves the pointer within the focused game
window and restores its position after picking the entrance.

To check automatic recovery
in a dual-backend build use `--fallback` in place of `--rasterizer opengl`.
`--video-driver N` checks the legacy index for OpenGL. For multi-config
generators include the configuration folder in the executable path.

Use `--rasterizer webgpu` to exercise WebGPU directly, or `--rasterizer auto
--expected-auto webgpu` for a WebGPU-only build. In a modular three-driver
build, `--webgpu-fallback` uses a temporary plugin directory without SDL_GPU
or OpenGL and verifies both retries. For a background Level 01 test,
`--background-keys` permits synthetic key events addressed to the sole SDL
window by ID. Level 13 still requires keyboard and mouse focus.

For Linux releases, keep vendor drivers and the OpenGL and Vulkan loaders
outside the AppImage so that it uses the host graphics stack.

## Linux release ABI

The x64 and ARM64 release jobs run on Ubuntu 26.04 runners. They build both
variants and SDL3 inside an Ubuntu 24.04 container, which sets the glibc baseline
to 2.39. The Linux release SDL3 caches are specific to that container and
architecture. CI extracts the finished tarball, checks the glibc requirements of
every ELF file, and starts both Player and Installer to verify they load.

The Release workflow builds `Ballance-<version>-linux-<arch>.AppImage` from the
modular tarball for each architecture. A fresh Ubuntu 24.04 container downloads
the tarball and creates the image. It checks the AppDir and launcher against
the same ABI baseline, then exercises Player and Installer through
`--appimage-extract-and-run`. For an AppImage-only CI run, choose `linux-appimage`
when manually dispatching Release.

To package a native tarball locally on Linux, install `squashfs-tools`,
`desktop-file-utils`, `binutils`, `curl`, `file` and Python 3. Use a tarball built with
the release ABI baseline:

```bash
bash .github/scripts/package_appimage.sh dist/Ballance-<version>-linux-x64-modular.tar.gz
```

Run the same startup check on Ubuntu 24.04 with
`bash .github/scripts/smoke_appimage.sh dist/Ballance-<version>-linux-x64.AppImage`.

## macOS release signing

When the secrets below are configured, the tag release signs both apps and every
bundled Mach-O library with Developer ID, enables Hardened Runtime for both apps,
submits each disk image to Apple and staples the accepted notarization ticket.
Ballance.app is signed with `cmake/package/Ballance.entitlements`, which lets it
load the mod libraries, such as BML+, that other developers sign.
With the optional installer certificate below, the release also signs each macOS
setup package with Developer ID Installer, notarizes it and checks it with
Gatekeeper; without it the setups are unsigned, and the release notes say how to
open them.
Each image must pass Gatekeeper assessment and a startup test with download
quarantine attributes before the release is published. Without the secrets the
macOS images are ad hoc signed, and the release notes tell users how to clear
the quarantine attribute. Partially configured secrets fail the release.

Create a **Developer ID Application** certificate using an Apple Developer Program
account with permission to create Developer ID certificates. Install the downloaded
certificate on the Mac that generated its certificate signing request. In Keychain
Access, export the identity from **My Certificates**, including its private key,
as a password-protected `.p12` file. The same identity signs the apps of every
macOS disk image and setup. No provisioning profile is needed. To sign the setup
packages as well, create a **Developer ID Installer** certificate the same way
and export it as a second `.p12`.

Configure these repository Actions Secrets at
<https://github.com/doyaGu/Ballanced/settings/secrets/actions>:

| Secret | Value |
| --- | --- |
| `MACOS_CERTIFICATE_P12_BASE64` | Base64 of the exported `.p12`, including the private key |
| `MACOS_CERTIFICATE_PASSWORD` | Password selected when exporting that `.p12` |
| `APPLE_ID` | Apple Account email used for notarization |
| `APPLE_TEAM_ID` | Ten-character Developer Program Team ID matching the certificate |
| `APPLE_APP_SPECIFIC_PASSWORD` | App-specific password generated for that Apple Account |
| `MACOS_INSTALLER_CERTIFICATE_P12_BASE64` | Optional: Base64 of the Developer ID Installer `.p12` |
| `MACOS_INSTALLER_CERTIFICATE_PASSWORD` | Optional: password of that `.p12`; set both or neither |

Upload the P12 through standard input so it is not printed or stored in shell
history:

```bash
base64 -i /path/to/DeveloperID.p12 | gh secret set MACOS_CERTIFICATE_P12_BASE64 --repo doyaGu/Ballanced
base64 -i /path/to/DeveloperIDInstaller.p12 | gh secret set MACOS_INSTALLER_CERTIFICATE_P12_BASE64 --repo doyaGu/Ballanced
```

Set the other values in the repository Secrets UI, or use `gh secret set
SECRET_NAME --repo doyaGu/Ballanced` and enter the value at its prompt. Keep the
P12, private key, and app-specific password out of commits, issue comments, and
chat messages. CI generates its temporary keychain password and removes that
keychain after each job.

Certificate and service documentation:
[Developer ID certificates](https://developer.apple.com/help/account/certificates/create-developer-id-certificates/),
[exporting signing identities](https://developer.apple.com/documentation/xcode/sharing-your-teams-signing-certificates),
[notarization workflow](https://developer.apple.com/documentation/security/customizing-the-notarization-workflow),
[app-specific passwords](https://support.apple.com/102654).

## Discover build and test presets

```bash
cmake --list-presets
cmake --build --list-presets
ctest --list-presets
```

Use a `-stage-release` build preset to install the runtime. See
[asset staging](#custom-configuration) to include original game data.

## Build modes

### Runtime (default)

Shared modules plus the Player executable.

```bash
cmake --preset windows-x86-runtime
cmake --build --preset windows-x86-runtime-stage-release
```

### Static build

All Virtools modules linked into the Player executable. No separate module shared libraries.

```bash
cmake --preset windows-x86-static
cmake --build --preset windows-x86-static-stage-release
```

### Tests

```bash
cmake --preset windows-x86-tests
cmake --build --preset windows-x86-tests-release
ctest --preset windows-x86-tests-release
```

Each workflow can also be dispatched independently with its own `target` selector:

```bash
gh workflow run build.yml --ref sdl -f target=sdl-linux-x64-runtime
gh workflow run test.yml --ref sdl -f modules=player -f target=sdl-linux-x64-runtime
```

Use a consistent build directory for incremental builds.

Use a fresh build directory when source paths, the generator, or the toolchain change.

GPU validation captures and replay diagnostics run in the NeMo2 repository.
Dispatch its `test.yml` with `gpu-debug=true`, then pass that run ID to its
**GPU replay diagnostics** workflow. Player JIT acceptance scripts and the level
route remain in Ballanced under `tests/player/`.

## RenderEngine standalone

For standalone presets and commands, see the
[RenderEngine README](Source/NeMo2/Source/RenderEngine/README.md).

## Custom configuration

Stage assets from an existing Ballance installation:

```powershell
cmake --preset windows-x86-runtime -DBALLANCE_ASSETS_ROOT=C:/path/to/Ballance
cmake --build --preset windows-x86-runtime-stage-release
```

Or opt into the ignored repository-local `assets/` directory:

```powershell
cmake --preset windows-x86-runtime -DBALLANCE_AUTO_DETECT_ASSETS=ON
```

Use a custom stage directory:

```powershell
cmake --preset windows-x86-runtime -DCMAKE_INSTALL_PREFIX=C:/BallanceStage
cmake --build --preset windows-x86-runtime-stage-release
```

Build a single target:

```powershell
cmake --build --preset windows-x86-runtime-release --target Player
cmake --build --preset windows-x86-runtime-release --target CK2
```

## Manual fallback

**Windows:**

```powershell
cmake -S . -B build/manual-win32 -G "Visual Studio 17 2022" -A Win32
cmake --build build/manual-win32 --config Release --target stage
ctest --test-dir build/manual-win32 -C Release --output-on-failure
```

**Linux / macOS:**

```bash
cmake -S . -B build/manual -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build build/manual --target stage
ctest --test-dir build/manual --output-on-failure
```

## Troubleshooting

### `stage` fails after CMake file changes

Re-run configure first:

```bash
cmake --preset windows-x86-runtime
cmake --build --preset windows-x86-runtime-stage-release
```

### Stage layout verification fails

CTest output shows the missing file or directory:

```bash
ctest --preset windows-x86-runtime-stage-release
```

### Missing runtime DLLs

The default build target does not run the install step. Use the stage preset:

```bash
cmake --build --preset windows-x86-runtime-stage-release
```

### SDL3 not found

```bash
cmake --preset windows-x86-runtime -DCMAKE_PREFIX_PATH=C:/SDL3
```

## Notes

`BALLANCE_DIR` identifies a live Ballance installation for manual deployment.
