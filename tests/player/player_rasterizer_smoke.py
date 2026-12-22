"""Run one local, asset-backed Player rasterizer acceptance case."""

import argparse
import configparser
import os
import re
from pathlib import Path
import shutil
import subprocess
import tempfile

from player_session import prepare_session


def selector(path):
    config = configparser.ConfigParser(interpolation=None, strict=False)
    config.read(path, encoding="utf-8-sig")
    return tuple(config.get("Graphics", key, fallback="") for key in ("Rasterizer", "Driver"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage", required=True, type=Path)
    parser.add_argument("--player", required=True, type=Path, help="PlayerRasterizerSmoke executable")
    parser.add_argument("--output", required=True, type=Path, help="new directory for logs and screenshots")
    parser.add_argument("--fullscreen", action="store_true", help="also enter and leave fullscreen")
    parser.add_argument("--widescreen", action="store_true", help="check widescreen menus across window sizes")
    parser.add_argument("--window-size", nargs=2, type=int, metavar=("WIDTH", "HEIGHT"),
                        help="require the requested window size even when it is not a display mode")
    parser.add_argument("--opening", action="store_true", help="play and check the opening animation")
    parser.add_argument("--frame-timing", choices=("system", "preferred"),
                        help="measure uncapped update intervals with default or Windows preferred CPU sets")
    levels = parser.add_mutually_exclusive_group()
    levels.add_argument("--level", type=int, choices=range(1, 14), default=1)
    levels.add_argument("--twilight-zone", action="store_const", const=13, dest="level",
                        help="use Level 13 and its mouse picker")
    parser.add_argument("--background-keys", action="store_true",
                        help="address synthetic keyboard events by window ID when focus is unavailable")
    parser.add_argument("--expected-auto", choices=("sdlgpu", "opengl", "webgpu"), default="sdlgpu",
                        help="first compiled backend expected for an automatic selection")
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument("--rasterizer", choices=("opengl", "sdlgpu", "webgpu", "auto"))
    selection.add_argument("--video-driver", type=int, help="legacy numeric OpenGL index")
    selection.add_argument("--fallback", action="store_true", help="make SDL_GPU unavailable in auto mode")
    selection.add_argument("--webgpu-fallback", action="store_true",
                           help="test automatic retries with only the WebGPU plugin available")
    args = parser.parse_args()
    stage = args.stage.resolve(strict=True)
    player = args.player.resolve(strict=True)
    output = args.output.resolve()
    level = f"{args.level:02d}"
    if not (stage / "Text").is_dir() or not (stage / f"3D Entities/Level/Level_{level}.NMO").is_file():
        parser.error(f"an asset-backed stage including Level {level} and Text is required")
    output.mkdir(parents=True, exist_ok=False)
    frames = ["menu.bmp", f"level{level}.bmp", "moving.bmp"]
    if args.fullscreen:
        frames.extend(["fullscreen.bmp", "restored.bmp"])
    with tempfile.TemporaryDirectory(dir=output) as directory:
        session = Path(directory)
        composition = prepare_session(stage, session)
        config = session / "Player.ini"
        before = selector(config)
        backend = "auto" if args.fallback or args.webgpu_fallback else args.rasterizer or "opengl"
        engines = stage / "RenderEngines"
        if args.webgpu_fallback:
            # Exercise the real loader without modifying the installed plugins.
            engines = session / "RenderEngines"
            engines.mkdir(exist_ok=True)
            for plugin in (stage / "RenderEngines").iterdir():
                if plugin.is_file() and not any(name in plugin.name for name in
                                                ("CKSdlGpuRasterizer", "CKGLRasterizer")):
                    shutil.copyfile(plugin, engines / plugin.name)
        option = (f"--video-driver={args.video_driver}" if args.video_driver is not None
                  else f"--rasterizer={backend}")
        command = [str(player), f"--root-path={stage}", f"--cmo={composition}",
                   f"--config={config}", f"--log={output / 'Player.log'}", f"--data-path={session}",
                   f"--render-engine-path={engines}", f"--manager-path={stage / 'Managers'}",
                   f"--building-block-path={stage / 'BuildingBlocks'}", f"--plugin-path={stage / 'Plugins'}",
                   option, "--verbose"]
        if args.widescreen:
            command.append("--widescreen")
        if args.window_size:
            width, height = args.window_size
            command.extend(["--width", str(width), "--height", str(height)])
        if args.frame_timing or (args.background_keys and args.level != 13):
            command.append("--always-handle-input")
        env = dict(os.environ, BALLANCE_USER_CONFIG_HOME=str(session / "settings"),
                   BALLANCE_SMOKE_SESSION=str(session), BALLANCE_SMOKE_LEVEL=level)
        if args.frame_timing:
            command.append("--unlock-framerate")
            env["BALLANCE_SMOKE_FRAME_TIMING"] = args.frame_timing
        else:
            env.pop("BALLANCE_SMOKE_FRAME_TIMING", None)
        for key, enabled in (("BALLANCE_SMOKE_FULLSCREEN", args.fullscreen),
                             ("BALLANCE_SMOKE_OPENING", args.opening),
                             ("BALLANCE_SMOKE_BACKGROUND_KEYS", args.background_keys)):
            if enabled:
                env[key] = "1"
            else:
                env.pop(key, None)
        if args.fallback:
            env["CKRE_SDL_GPU_DRIVER"] = "unavailable"
        if os.name == "nt":
            env["PATH"] = str(stage / "Bin") + os.pathsep + env["PATH"]
        with (output / "run.log").open("wb") as log:
            result = subprocess.run(command, env=env, cwd=session, stdout=log, stderr=subprocess.STDOUT, timeout=120)
        for name in frames:
            if (session / name).exists():
                shutil.copyfile(session / name, output / name)
        if result.returncode:
            raise SystemExit(f"Player failed with {result.returncode}. See {output / 'run.log'}")
        if selector(config) != before:
            raise SystemExit("runtime driver selection changed Player.ini")

    log = (output / "Player.log").read_text(encoding="utf-8", errors="replace")
    drivers = re.findall(r"Render Driver Name: (\S+)", log)
    # Fullscreen transitions resume play but never select another device.
    if args.webgpu_fallback:
        valid = (drivers == ["webgpu"] and
                 re.findall(r"Retrying with (\w+)", log) == ["OpenGL", "WebGPU"])
    elif args.fallback:
        valid = drivers in (["sdlgpu", "opengl"], ["opengl"]) and log.count("Retrying with OpenGL") == 1
    else:
        expected = args.expected_auto if backend == "auto" else backend
        valid = drivers == [expected] and "Retrying with " not in log
    if not valid or "Game is playing." not in log:
        raise SystemExit(f"Unexpected rasterizer or retry count. See {output / 'Player.log'}")
    if args.frame_timing or args.window_size:
        lines = (output / "run.log").read_text(encoding="utf-8", errors="replace").splitlines()
        if args.window_size and f"Game window {width}x{height}" not in lines:
            raise SystemExit(f"Player did not retain {width}x{height}. See {output / 'run.log'}")
    if args.frame_timing:
        for scene in ("menu", f"level{level}"):
            prefix = f"Frame timing {scene} mode={args.frame_timing} "
            samples = [line for line in lines if line.startswith(prefix)]
            if len(samples) != 1:
                raise SystemExit(f"Missing or duplicate {scene} timing. See {output / 'run.log'}")
            print(samples[0])
    for name in frames:
        frame = (output / name).read_bytes()
        if frame[:2] != b"BM" or len(set(frame[54:])) < 16:
            raise SystemExit(f"Missing or blank capture {name}")
    print(f"{option} selected {drivers[-1]}. Level {level}, resize and movement passed. Captures in {output}")


if __name__ == "__main__":
    main()
