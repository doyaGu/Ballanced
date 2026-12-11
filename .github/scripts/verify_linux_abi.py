"""Check the glibc version requirements of a Linux release payload."""

import argparse
import os
from pathlib import Path
import re
import subprocess


VERSION = re.compile(r"[0-9]+\.[0-9]+(?:\.[0-9]+)?")
GLIBC_RUNTIME = re.compile(r"(?:libc(?:-[0-9.]+)?|ld-linux[^/]*)\.so(?:\.[0-9]+)*")


def version_number(value):
    major, minor, *patch = map(int, value.split("."))
    return major, minor, patch[0] if patch else 0


def glibc_requirements(elf):
    result = subprocess.run(["readelf", "--wide", "--version-info", elf], check=True,
                            capture_output=True, text=True, env={**os.environ, "LC_ALL": "C"})
    # Version definitions describe what a library provides. Only version needs
    # describe what the target system must provide.
    needs = result.stdout.partition("Version needs section")[2]
    return set(re.findall(r"\bName: (GLIBC_\S+)", needs))


def verify(paths, maximum):
    ceiling = version_number(maximum)
    failures = []
    count = 0
    for root in paths:
        if not root.exists():
            raise RuntimeError(f"Path not found: {root}")
        candidates = sorted(root.rglob("*")) if root.is_dir() else [root]
        for path in candidates:
            if not path.is_file():
                continue
            with path.open("rb") as stream:
                if stream.read(4) != b"\x7fELF":
                    continue
            count += 1
            if GLIBC_RUNTIME.fullmatch(path.name):
                failures.append(f"{path}: bundled glibc runtime")
            for requirement in sorted(glibc_requirements(path)):
                version = requirement.removeprefix("GLIBC_")
                # This marker was introduced with DT_RELR support in glibc 2.36.
                if version == "ABI_DT_RELR":
                    version = "2.36"
                if not VERSION.fullmatch(version) or version_number(version) > ceiling:
                    failures.append(f"{path}: requires {requirement} (target glibc {maximum})")
    if not count:
        raise RuntimeError("No ELF files found in the Linux payload")
    if failures:
        raise RuntimeError("\n".join(failures))
    print(f"Checked {count} ELF files against glibc {maximum}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--max-glibc", required=True)
    parser.add_argument("paths", nargs="+", type=Path)
    args = parser.parse_args()
    if not VERSION.fullmatch(args.max_glibc):
        parser.error("--max-glibc must be a numeric version such as 2.39")
    try:
        verify(args.paths, args.max_glibc)
    except subprocess.CalledProcessError as error:
        parser.exit(1, f"readelf failed for {error.cmd[-1]}: {error.stderr}")
    except (OSError, RuntimeError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
