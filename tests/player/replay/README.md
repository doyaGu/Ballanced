# TAS replay baseline

`baseline.json` records the engine revisions, build profiles, fixtures and expected results for the Win32 SSE2 and Pixel 9 ARM64 SOFT runs. It covers levels 1–13 and 1,136,553 frames across 35 recordings.

| Original outcome | Recordings | Expected result |
| --- | ---: | --- |
| Level finished | 31 | Match every frame and event, including the finish frame. |
| Input ended before level finish | 4 | Match every available frame and the expected unfinished outcome. |

Four cases use a read-only original dispatch journal. They cover four recordings with behavior ordering affected by the original mod-loader environment. The manifest names those cases and pins the journal bytes. The other 31 run with the engine's normal dispatch.

## Test selection

- Run the four entries in `smoke` on both target builds for routine physics or behavior-scheduler changes. They cover level 1, level 5 box contacts, the level 8 HS collision regression, and a level 9 journal-assisted run.
- Run all entries in `cases` on both builds for release acceptance. Use a Release build with the recorded IVP and VxMath settings. The Win32 profile uses `/arch:SSE2` for IVP. Stock 32-bit MSVC builds may use `/arch:IA32` for that target, so verify the generated IVP compile commands.
- Keep the fixture identity fixed during performance work. Use the first mismatching frame to investigate a failed comparison. Update the baseline only after verifying an intentional behavior change against the reference.

## Local fixtures

Keep the legal game installation, TAS inputs, original traces, journals and replay validator local. The pinned Player commit identifies the base for the local validator overlay. The binary hashes identify the actual validation builds used for this baseline. They do not impose bit-identical binaries on later builds.

The local fixture archive is `build/replay-baseline/f987173-fixtures.zip`. It contains `inputs/<id>.tas`, `retail/<id>-retail-a/`, `baselines/<id>.txt` and `golden/<id>/trace.csv`. Journal-assisted cases also have `dispatch/<id>.txt`. Game assets and executable binaries are supplied separately.

Select cases from the manifest after extracting the archive to a local directory.

```powershell
$manifest = Get-Content tests/player/replay/baseline.json -Raw | ConvertFrom-Json
$smoke = $manifest.cases | Where-Object { $_.id -in $manifest.smoke }
$all = $manifest.cases
```

Use the local Player tools in `Source/Player/tools/replay` to run each case in a fresh output directory. Pass the case input and level on both platforms. Use `--reference` for a completed original run and `--baseline` for an unfinished reference. Supply `--dispatch` only for cases marked `dispatch`. Use `--steps 16` with the Android runner. Start each run with the same local game assets and a fresh replay save directory. When running against an unfinished reference, check the reported outcome and compare the trace and events even if the runner exits nonzero.

## Acceptance checks

Verify the TAS, reference files and journal against the manifest before running. SHA-256 values refer to the raw file bytes unless described below.

1. Compare against the pinned original trace with the existing local tools. The comparison checks the recorded input, time step, position, linear velocity and angular velocity. A finished case also requires the same finish frame and events.
2. Check the exact frame count, completion status and event list in each engine result. `events_sha256` is the SHA-256 of the compact UTF-8 JSON array of `[name, frame]` pairs from `result.json`, in order and without a final newline.
3. Compare both engine CSVs with the golden CSV. `trace_lf_sha256` includes the header and all columns, including the orientation matrix, with line endings normalized to LF. Only line endings are normalized.

The archive and run outputs belong under the ignored build directory. The repository tracks the manifest and these instructions.
