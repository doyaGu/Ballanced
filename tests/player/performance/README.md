# Frame timing diagnostics

Build the optional `PlayerRasterizerSmoke` target and use an asset-backed
stage. Run both measurements at the same resolution and focus state, with
VSync disabled. Each output directory must be new.

```powershell
$env:CKRE_SDL_GPU_DRIVER = "vulkan"
$probe = "build/tests/player/Release/PlayerRasterizerSmoke.exe"
python tests/player/player_rasterizer_smoke.py --stage build/stage --player $probe --rasterizer sdlgpu --output build/timing-system --frame-timing system
python tests/player/player_rasterizer_smoke.py --stage build/stage --player $probe --rasterizer sdlgpu --output build/timing-preferred --frame-timing preferred
```

Each scene has a one-second warmup followed by five seconds of consecutive
Update calls. The log shows frame count, frames with keyboard focus, FPS
and nearest-rank P99 in microseconds. These are application intervals,
including game logic and rendering. The display may present fewer frames.

The Windows-only `preferred` mode requests all equally top-ranked logical
processors on the fastest cores during each measurement and its warmup.
It fails explicitly if Windows does not distinguish scheduling classes,
CPU sets are unavailable or existing restrictions prevent selection.
The probe clears its selection before continuing the smoke test.
Omit `--frame-timing` for an ordinary smoke run. The shipping Player
does not link this code.
