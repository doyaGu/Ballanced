# Ballanced

Source-level reimplementation of the **Ballance** game runtime. Combines BallancePlayer with the NeMo2 Virtools engine in a Ballance-compatible directory layout.

Original game assets are not included - you need a copy of the original game to run it.

This document describes the cross-platform SDL3 runtime on the default `sdl` branch.

## For players

Download the latest release:

**https://github.com/doyaGu/Ballanced/releases**

Each platform has a setup and two packages, `Ballance-<version>-<platform>-modular`
and `-static`. Linux also has an AppImage. The setup installs the **modular** variant:
its engine modules are separate files, so mods such as BML+ can add their own.
The modular package is the same runtime to unpack yourself. The **static**
package builds the engine into the player, with the fewest files, but mods that
add engine modules do not work with it. The release page has a table of which
file to download.

### Graphics support

The Windows, Linux and macOS packages include SDL_GPU and desktop OpenGL.
New configurations use `--rasterizer auto`. If graphics initialization fails
before the game loads, Player tries OpenGL once in a new window. You can
select `--rasterizer opengl` to use a desktop OpenGL 3.3 Core driver directly
(4.1 Core on macOS). This can work on older GPUs without Vulkan or Direct3D 12.
The Linux AppImage uses the graphics driver installed on your system.

An existing `sdlgpu` selection stays explicit. To enable automatic selection
permanently, set `Rasterizer = auto` in the Graphics section of Player.ini.
Command-line selections and automatic retries apply to the current run only.

For widescreen on Windows, Linux or macOS, start Player with
`--widescreen --width 1920 --height 1080` using a supported display mode.
To keep the layout, set `Widescreen = 1` under `[Graphics]` in `Player.ini`.
The default is off. Leave `ApplyHotfix` enabled. The older `UnlockWidescreen`
setting still only unlocks resolutions. On [Android](android/README.md), the
launcher remembers the Widescreen checkbox. Clear it for a centered 4:3 view.

Source builds can enable the [WebGPU rasterizer](Source/NeMo2/Source/RenderEngine/src/CKRasterizer/CKWebGPURasterizer/README.md)
with Dawn or wgpu-native. Select it with `--rasterizer webgpu`. In automatic
mode it follows SDL_GPU and OpenGL when compiled. See the [Web Player guide](web/README.md)
to run the game in a browser with a local installation and persistent saves.

### Installation

You need a legal copy of the original Ballance game. Each setup installs
Ballance, asks for the original game folder and copies its game data; the
original stays untouched. Run a setup again to update Ballance. Updating and
uninstalling remove only the files that the setup installed, so the mods you
added stay.

- **Windows**: run `Ballance-<version>-windows-<arch>-setup.exe`. It installs
  Ballance for your user account without administrator rights. Ballance then
  appears in the Start menu, and in Settings > Apps, where it can be
  uninstalled.
- **macOS**: open `Ballance-<version>-macos-<arch>-setup.pkg`. It puts Ballance
  and Ballance Installer into Applications and copies the game data to
  `~/Library/Application Support/Ballance/Game`. Mods such as BML+ install
  their engine modules into that folder's `Managers` and `BuildingBlocks`,
  which Ballance loads after its own, so the app stays unchanged. A mod
  therefore cannot replace a module that the app already has: the app's
  version stays in use. To remove Ballance, move both apps to the Trash; the
  game data, scores and settings stay in
  `~/Library/Application Support/Ballance`.
- **Linux**: download `Ballance-<version>-linux-<arch>.AppImage` for Ubuntu
  24.04 or newer. Make it executable and open it, then choose the original
  game folder on first launch. The AppImage stores settings and logs in
  `$XDG_DATA_HOME/Ballance` (usually `~/.local/share/Ballance`) and the game
  data and scores in its `Game` subfolder. To import from a terminal, run
  `./Ballance-<version>-linux-<arch>.AppImage --install-game-data /path/to/original/Ballance`.
  If FUSE is unavailable, pass `--appimage-extract-and-run` before any other
  arguments.
- **Linux setup**: run `sh Ballance-<version>-linux-<arch>-setup.run` in a terminal.
  It installs Ballance for your user account into `~/.local/share/Ballance`
  without root and adds it to the application menu; pass `--game-data <folder>`
  to skip the dialog, or see `--help`. Run it again to update;
  `~/.local/share/Ballance/uninstall.sh` removes Ballance and keeps the game
  data, scores and settings unless you agree to remove them too.

#### Without the setup

With a zip on Windows or a `.tar.gz` package on Linux:

1. Unpack the package anywhere outside the original game folder.
2. Run `Bin\Installer.exe` on Windows or `Bin/Installer` on
   Linux and choose the original game folder. It copies `3D Entities/`,
   `Sounds/`, `Text/`, `Textures/`, `base.cmo` and `Database.tdb` into the
   package, next to `Bin/`.
3. Run `Bin\Player.exe` on Windows or `Bin/Player` on Linux.

The package's `README.txt` has the same steps, in English and Chinese. Windows
does not require compatibility mode or registry edits. Do not unpack a package
into the original game folder: it would replace the original `Bin/Player.exe`.

With a macOS disk image:

1. Open the `.dmg` and drag Ballance and Ballance Installer to Applications.
2. Open Ballance Installer and choose the original game folder. It copies the
   game data to `~/Library/Application Support/Ballance/Game`.
3. Open Ballance. `Player.ini` and `Player.log` are in
   `~/Library/Application Support/Ballance`.

### Flat layout (alternative)

Put `Player` (`Player.exe` on Windows), `base.cmo`, `Database.tdb`, the asset folders, and all runtime modules in the same directory. When `base.cmo` is next to the executable, the player treats that directory as its root.

## For developers

### Requirements

See the [build guide](BUILD.md) for CMake, SDL3, and toolchain setup. The macOS
stage requires an SDL3 shared-library package such as Homebrew's. See
[macOS release signing](BUILD.md#macos-release-signing) for Developer ID and
notarization setup.

### Quick start (Windows x86)

The repository has nested Git submodules. Clone with `--recurse-submodules`; after pulling, run `git submodule update --init --recursive`. See [BUILD.md](BUILD.md) for details.

```powershell
git clone --recurse-submodules https://github.com/doyaGu/Ballanced.git
cd Ballanced
cmake --preset windows-x86-runtime
cmake --build --preset windows-x86-runtime-stage-release
ctest --preset windows-x86-runtime-stage-release
```

Output goes to:

```
build/windows-x86-runtime/stage/Bin/Player.exe
```

See [BUILD.md](BUILD.md) for the full preset matrix, static builds, RenderEngine standalone builds, and troubleshooting.

For original game assets in the staged build, use the
[asset staging options](BUILD.md#custom-configuration).

## Repository structure

Ballanced manages two Git submodules:

| Submodule | Repository | Description |
|-----------|-----------|-------------|
| `Source/Player` | [BallancePlayer](https://github.com/doyaGu/BallancePlayer) | Game player executable |
| `Source/NeMo2` | [NeMo2](https://github.com/doyaGu/NeMo2) | Virtools engine and its nested module repositories |

NeMo2 owns VxMath, CK2, RenderEngine, Managers, Plugins, and BuildingBlocks under
`Source/NeMo2/Source/`. Their independent repository histories and pinned versions
are retained. See [NeMo2's build guide](Source/NeMo2/BUILD.md) for engine-only work.
Ballance acceptance tools and the level route are under `tests/player/`.

## Contributing

Open an issue or pull request. Decompilation, bug fixes, and compatibility work are all useful.

## Acknowledgments

- The original **Ballance** developers for the game.
- The open-source projects this builds on.
- Everyone who has contributed code, tests, or bug reports.
