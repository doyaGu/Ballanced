"""Publish the Ballance release packages of one tag as a draft GitHub release.

Every desktop platform must provide both variants and a setup program. Linux also
ships an AppImage built from the modular variant. The release gets SHA256SUMS.txt and
notes with a table of which file to download; generated change notes follow.
"""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import quote


# Order and labels of the download table. Names match ci platform names.
PLATFORMS = {
    "windows-x64": ("Windows", "64-bit (most PCs)", "zip"),
    "windows-x86": ("Windows", "32-bit", "zip"),
    "windows-arm64": ("Windows", "on Arm", "zip"),
    "macos-arm64": ("macOS", "Apple silicon (M1 and later)", "dmg"),
    "macos-x64": ("macOS", "Intel", "dmg"),
    "linux-x64": ("Linux", "x86-64", "tar.gz"),
    "linux-arm64": ("Linux", "Arm64", "tar.gz"),
}
VARIANTS = ("static", "modular")
SETUP = "setup"
APPIMAGE = "appimage"
ANDROID = ("android-arm64", "apk")
SETUP_EXTENSIONS = {"Windows": "exe", "macOS": "pkg", "Linux": "run"}
ARCHIVE_LABELS = {"zip": "portable", "tar.gz": "portable", "dmg": "disk image"}


def expected_packages():
    yield ANDROID
    for platform in PLATFORMS:
        yield from ((platform, variant) for variant in (*VARIANTS, SETUP))
        if PLATFORMS[platform][0] == "Linux":
            yield platform, APPIMAGE


def extension(platform, variant):
    system, _, archive = PLATFORMS[platform]
    if variant == APPIMAGE:
        return "AppImage"
    return SETUP_EXTENSIONS[system] if variant == SETUP else archive


def package_name(version, platform, variant):
    if (platform, variant) == ANDROID:
        return f"Ballance-{version}-{platform}.apk"
    suffix = "" if variant == APPIMAGE else f"-{variant}"
    return f"Ballance-{version}-{platform}{suffix}.{extension(platform, variant)}"


CHECKSUMS = "SHA256SUMS.txt"


def run(args, **kwargs):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, **kwargs)
    if result.returncode:
        raise RuntimeError(f"{args[0]} failed ({result.returncode}): {result.stdout}{result.stderr}")
    return result


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def package_files(directory, version, include_android=True):
    """Return {(platform, variant): path}, requiring exactly the full matrix."""
    expected = {package_name(version, *key): key for key in expected_packages()}
    if not include_android:
        del expected[package_name(version, *ANDROID)]
    found = {}
    for path in sorted(p for p in directory.rglob("*") if p.is_file()):
        if path.name == CHECKSUMS:
            continue
        key = expected.get(path.name)
        if key is None:
            raise RuntimeError(f"Unexpected file in release directory: {path.name}")
        if key in found:
            raise RuntimeError(f"Duplicate release package: {path.name}")
        found[key] = path
    missing = [f"{platform}-{variant}" for platform, variant in expected.values() if (platform, variant) not in found]
    if missing:
        raise RuntimeError("Missing release packages: " + ", ".join(missing))
    return found


def write_checksums(packages, directory):
    lines = [f"{sha256(path)}  {path.name}\n" for path in sorted(packages.values(), key=lambda p: p.name)]
    checksums = directory / CHECKSUMS
    checksums.write_text("".join(lines), encoding="utf-8")
    return checksums


def release_notes(packages, repo, tag, macos_notarized, macos_setup_notarized=False):
    def link(path):
        return f"[{path.name}](https://github.com/{repo}/releases/download/{quote(tag)}/{quote(path.name)})"

    rows = []
    for platform, (system, label, archive) in PLATFORMS.items():
        modular = (f"{link(packages[(platform, SETUP)])} (setup)<br>"
                   f"{link(packages[(platform, 'modular')])} ({ARCHIVE_LABELS[archive]})")
        if system == "Linux":
            modular += f"<br>{link(packages[(platform, APPIMAGE)])} (AppImage)"
        rows.append(f"| {system} {label} | {modular} | {link(packages[(platform, 'static')])} |")
    if ANDROID in packages:
        rows.append(f"| Android 10+ ARM64 (Vulkan) | {link(packages[ANDROID])} (APK) | — |")
    if macos_notarized and macos_setup_notarized:
        macos = "The macOS disk images and setups are signed and notarized by Apple."
    else:
        macos = ("The macOS disk images are signed and notarized by Apple."
                 if macos_notarized else
                 "The macOS disk images are **not notarized**. After dragging Ballance and Ballance Installer "
                 "to Applications, run `xattr -dr com.apple.quarantine /Applications/Ballance.app "
                 "\"/Applications/Ballance Installer.app\"` once before opening them.")
        macos += (" The macOS setups are **not signed**: after macOS refuses to open one, choose Open Anyway "
                  "in System Settings > Privacy & Security. The apps it installs open without further steps.")
    return "\n".join([
        "## Which file do I download?",
        "",
        "This release does not contain the original game's data: you need your own copy of Ballance. "
        "The setup for your system installs Ballance, then asks for your Ballance folder and copies the data; "
        "on Linux, run it in a terminal: `sh Ballance-…-setup.run`. In the zip and tar.gz packages, run "
        "`Bin/Installer`; from the macOS disk image, open Ballance Installer.",
        "",
        "The Linux AppImage targets Ubuntu 24.04 (glibc 2.39) and newer. Make the file executable and open it, "
        "then choose your original game folder on first launch. You can also run `./Ballance-….AppImage "
        "--install-game-data /path/to/Ballance`. Settings and saved scores stay in the per-user Ballance folder.",
        "",
        "| System | **modular** (recommended) | static (without mods) |",
        "| --- | --- | --- |",
        *rows,
        "",
        "- **modular**: engine modules are separate files, so mods such as BML+ can add to or replace them. "
        "On Windows and Linux, the setup installs it for your user account without administrator rights, "
        "with a menu entry and an uninstaller that leaves your mods in place; on macOS, it installs "
        "Ballance and Ballance Installer into Applications.",
        "- **static**: the engine is built into the player, with the fewest files; mods that add engine "
        "modules do not work with it.",
        "",
        macos,
        "",
        f"`{CHECKSUMS}` lists the SHA-256 checksum of every package.",
        "",
        "## 下载哪个文件？",
        "",
        "本版本不包含原版游戏数据，需要你自己拥有一份原版 Ballance。各系统的安装程序（setup）会先安装 Ballance，"
        "再让你选择原版文件夹并复制数据（Linux 上在终端运行 `sh Ballance-…-setup.run`）；"
        "zip 和 tar.gz 包请运行 `Bin/Installer`；使用 macOS 磁盘映像时请打开其中的 Ballance Installer。"
        "推荐 **modular**（用安装程序安装），它能加载 BML+ 等 Mod；static 把引擎编进了 Player，文件最少，"
        "但不能使用添加引擎模块的 Mod。",
        "Linux AppImage 以 Ubuntu 24.04（glibc 2.39）为基线。赋予文件执行权限后打开，首次启动时选择原版游戏目录。",
        "",
    ])


def remote_tag(repo, tag):
    run(["git", "check-ref-format", "refs/tags/" + tag])
    obj = json.loads(run(["gh", "api", f"repos/{repo}/git/ref/tags/{quote(tag, safe='')}"]).stdout)["object"]
    for _ in range(16):
        if obj["type"] == "commit":
            return obj["sha"]
        if obj["type"] != "tag":
            break
        obj = json.loads(run(["gh", "api", f"repos/{repo}/git/tags/{obj['sha']}"]).stdout)["object"]
    raise RuntimeError("Release tag does not resolve to a commit")


def publish(directory, repo, tag, version, revision, macos_notarized, macos_setup_notarized=False,
            include_android=True):
    packages = package_files(directory, version, include_android)
    checksums = write_checksums(packages, directory)
    files = [*sorted(packages.values(), key=lambda p: p.name), checksums]
    if remote_tag(repo, tag) != revision:
        raise RuntimeError("Release tag moved after the packages were built; refusing to publish")
    with tempfile.TemporaryDirectory() as temporary:
        notes = Path(temporary) / "notes.md"
        notes.write_text(release_notes(packages, repo, tag, macos_notarized, macos_setup_notarized), encoding="utf-8")
        exists = subprocess.run(["gh", "release", "view", tag, "--repo", repo],
                                capture_output=True, text=True).returncode == 0
        if exists:
            run(["gh", "release", "upload", tag, *files, "--repo", repo, "--clobber"])
            run(["gh", "release", "edit", tag, "--repo", repo, "--notes-file", notes])
        else:
            run(["gh", "release", "create", tag, *files, "--repo", repo, "--draft", "--verify-tag",
                 "--title", f"Ballance {version}", "--notes-file", notes, "--generate-notes"])
    assets = {asset["name"]: asset for asset in
              json.loads(run(["gh", "release", "view", tag, "--repo", repo, "--json", "assets"]).stdout)["assets"]}
    for path in files:
        asset = assets.get(path.name, {})
        if asset.get("state") != "uploaded" or asset.get("digest") != "sha256:" + sha256(path):
            raise RuntimeError(f"Uploaded asset verification failed: {path.name}")
    print(f"Published {len(packages)} packages and {CHECKSUMS} to the {tag} draft release")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", required=True, type=Path)
    parser.add_argument("--repo", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--macos-notarized", action="store_true")
    parser.add_argument("--macos-setup-notarized", action="store_true")
    parser.add_argument("--desktop-only", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"[0-9a-f]{40}", args.revision):
        parser.error("--revision must be a full commit id")
    publish(args.directory, args.repo, args.tag, args.version, args.revision, args.macos_notarized,
            args.macos_setup_notarized, not args.desktop_only)


if __name__ == "__main__":
    main()
