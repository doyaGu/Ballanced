# Ballanced Web Player

The Web Player runs the static NeMo2 engine, SDL3 and Emdawnwebgpu in a
single WASM32 module. Use a WebGPU-capable browser on localhost or HTTPS.
The browser runs the normal Player update loop one frame at a time.
Asyncify yields during device creation and synchronous readback.

## Build and run

Activate the Emscripten SDK in the current shell so `EMSDK`, `emcmake` and
`emcc` are available. Install Ninja and CMake. The tested toolchain uses
Emscripten 5.0.6 and SDL 3.4.22. Build SDL for WebAssembly once, using
absolute paths for the source and install prefix.

```sh
emcmake cmake -S /path/to/SDL -B build/sdl-web -G Ninja -DCMAKE_BUILD_TYPE=Release -DSDL_STATIC=ON -DSDL_SHARED=OFF -DSDL_TESTS=OFF -DCMAKE_INSTALL_PREFIX=/path/to/sdl-web
cmake --build build/sdl-web --target install
cmake --preset web-player -DSDL3_DIR=/path/to/sdl-web/lib/cmake/SDL3
cmake --build build/web-player --target Player
python -m http.server 8080 --bind 127.0.0.1 --directory build/web-player/web
```

Visit [the local Player](http://127.0.0.1:8080/). Choose your installed game
directory and click Start to enable input and audio. Click the canvas to
restore keyboard focus. The Fullscreen button expands the canvas. The
server must serve `.wasm` as `application/wasm`. Keep the generated files
together, including the font data in `Player.data`.

## Game files and saves

The default directory picker reads files locally. Select a directory
containing `base.cmo`, `Database.tdb`, `3D Entities`, `Sounds`, `Text` and
`Textures`, or its parent. The page finds the composition root and copies
these items into the case-insensitive virtual directory `/game`.
Choose the folder again after reloading. The original installation remains
unchanged.

For private testing, add `-DBALLANCE_WEB_PRELOAD_ASSETS=ON` and
`-DBALLANCE_ASSETS_ROOT=/absolute/path/to/game` to the preset command in a
separate build directory. This path must directly contain all six items.
The generated data package includes the original game files. Keep this
build local, outside version control, CI artifacts and public hosting.

Both modes mount IDBFS at `/user`. The first launch seeds the database
from the installation. The session links `/game/Database.tdb` to the saved
copy. Player.ini, settings and database changes persist per browser profile
and origin. Reuse the same hostname and port. Clearing site data removes
the saves.

## Chromium acceptance

Enable `-DCKRE_BUILD_TESTS=ON -DBALLANCE_WEB_TESTS=ON` at configure time.
This adds a frame observer to the local Player for the automated checks.
Build both executables. The script starts a loopback server and uses an
installed Chrome browser. Set `CHROME_CHANNEL` for another Chromium channel
supported by Playwright.

```powershell
cmake --build build/web-player --target Player webgpu_ffp_pixel_tests
npm install --prefix build/web-test-tools playwright-core
$env:NODE_PATH = "$PWD/build/web-test-tools/node_modules"
node tests/player/webgpu_smoke.cjs build/web-player pixels
node tests/player/webgpu_smoke.cjs build/web-player 01 /path/to/game
node tests/player/webgpu_smoke.cjs build/web-player 13 /path/to/game
```

The pixel suites run without game data. The Player checks enter the menu,
drive the keyboard or mouse picker, check ball movement and audio, switch
fullscreen, and reload to compare the database and check configuration
persistence. Screenshots stay in the build directory. Host texture interop
is exercised by the native pixel executable.
