"""Sign, notarize and verify the macOS release packages on a CI runner.

The disk image holds the folder the dist target leaves in <build>/package:
exactly Ballance.app and Ballance Installer.app. The modular release also has a
setup package built from that folder; with a Developer ID Installer
certificate, it is signed and notarized too.
"""

import argparse
import base64
import json
import os
from pathlib import Path
import plistlib
import re
import secrets
import shlex
import shutil
import subprocess
import sys
import tempfile
import time


REQUIRED_SECRETS = (
    "MACOS_CERTIFICATE_P12_BASE64", "MACOS_CERTIFICATE_PASSWORD",
    "APPLE_ID", "APPLE_TEAM_ID", "APPLE_APP_SPECIFIC_PASSWORD",
)
# Optional: without them the setup package is left unsigned.
INSTALLER_SECRETS = ("MACOS_INSTALLER_CERTIFICATE_P12_BASE64", "MACOS_INSTALLER_CERTIFICATE_PASSWORD")
SOURCE_DIR = Path(__file__).resolve().parents[2]
APPS = {"Ballance.app": "Player", "Ballance Installer.app": "Installer"}
# The game loads mod libraries signed by other developers.
ENTITLEMENTS = {"Ballance.app": SOURCE_DIR / "cmake/package/Ballance.entitlements"}
LIBRARY_VALIDATION = "com.apple.security.cs.disable-library-validation"
MACHO_MAGIC = {
    b"\xfe\xed\xfa\xce", b"\xce\xfa\xed\xfe", b"\xfe\xed\xfa\xcf", b"\xcf\xfa\xed\xfe",
    b"\xca\xfe\xba\xbe", b"\xbe\xba\xfe\xca", b"\xca\xfe\xba\xbf", b"\xbf\xba\xfe\xca",
}


def run(args, *, sensitive=False, check=True, **kwargs):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, **kwargs)
    if check and result.returncode:
        detail = "Check the signing certificate or notarization credentials." if sensitive else result.stdout + result.stderr
        raise RuntimeError(f"{args[0]} failed ({result.returncode}): {detail}")
    return result


def check_secrets(environment):
    missing = [name for name in REQUIRED_SECRETS if not environment.get(name)]
    if missing:
        raise RuntimeError("Missing repository secrets: " + ", ".join(missing))
    installer = [name for name in INSTALLER_SECRETS if not environment.get(name)]
    if len(installer) == 1:
        raise RuntimeError("Missing repository secrets: " + installer[0])
    if not re.fullmatch(r"[A-Z0-9]{10}", environment["APPLE_TEAM_ID"]):
        raise RuntimeError("APPLE_TEAM_ID must contain 10 uppercase letters/digits")


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


def load_state(work):
    return json.loads((work / "state.json").read_text())


def setup(work):
    check_secrets(os.environ)
    work.mkdir(mode=0o700, parents=True, exist_ok=False)
    keychain = work / "release.keychain-db"
    previous = shlex.split(run(["security", "list-keychains", "-d", "user"]).stdout)
    state = {"keychain": str(keychain), "previous_keychains": previous,
             "profile": "BallancedNotary", "team": os.environ["APPLE_TEAM_ID"]}
    write_json(work / "state.json", state)
    password = secrets.token_urlsafe(32)
    if os.environ.get("GITHUB_ACTIONS"):
        print("::add-mask::" + password, flush=True)
    run(["security", "create-keychain", "-p", password, keychain], sensitive=True)
    run(["security", "set-keychain-settings", "-lut", "21600", keychain])
    run(["security", "unlock-keychain", "-p", password, keychain], sensitive=True)
    import_certificate(work, keychain, "MACOS_CERTIFICATE", ["/usr/bin/codesign"])
    installer = all(os.environ.get(name) for name in INSTALLER_SECRETS)
    if installer:
        import_certificate(work, keychain, "MACOS_INSTALLER_CERTIFICATE", ["/usr/bin/productbuild", "/usr/bin/productsign"])
    run(["security", "set-key-partition-list", "-S", "apple-tool:,apple:,codesign:",
         "-s", "-k", password, keychain], sensitive=True)
    run(["security", "list-keychains", "-d", "user", "-s", keychain, *previous])
    identities = run(["security", "find-identity", "-v", "-p", "codesigning", keychain]).stdout
    matches = re.findall(r'([A-Fa-f0-9]{40}) "Developer ID Application: [^"\n]+ \(' + re.escape(state["team"]) + r'\)"', identities)
    if len(matches) != 1:
        raise RuntimeError("P12 must contain exactly one valid Developer ID Application identity for APPLE_TEAM_ID, including its private key")
    state["identity"] = matches[0]
    if installer:
        # productbuild takes the identity by name.
        identities = run(["security", "find-identity", "-v", keychain]).stdout
        names = set(re.findall(r'"(Developer ID Installer: [^"\n]+ \(' + re.escape(state["team"]) + r'\))"', identities))
        if len(names) != 1:
            raise RuntimeError("Installer P12 must contain exactly one valid Developer ID Installer identity for APPLE_TEAM_ID, including its private key")
        state["installer_identity"] = names.pop()
    write_json(work / "state.json", state)
    run(["xcrun", "notarytool", "store-credentials", state["profile"], "--keychain", keychain,
         "--apple-id", os.environ["APPLE_ID"], "--team-id", state["team"],
         "--password", os.environ["APPLE_APP_SPECIFIC_PASSWORD"]], sensitive=True)
    print("Imported Developer ID identities and validated notarization credentials")


def import_certificate(work, keychain, secret, tools):
    """Import the P12 of secret_P12_BASE64, unlocked with secret_PASSWORD."""
    certificate = work / "identity.p12"
    try:
        certificate.write_bytes(base64.b64decode("".join(os.environ[secret + "_P12_BASE64"].split()), validate=True))
        run(["security", "import", certificate, "-k", keychain, "-P", os.environ[secret + "_PASSWORD"],
             *(argument for tool in tools for argument in ("-T", tool))], sensitive=True)
    finally:
        certificate.unlink(missing_ok=True)


def apps(folder):
    """Return the two app bundles of the disk image folder."""
    entries = sorted(entry.name for entry in folder.iterdir())
    if entries != sorted(APPS):
        raise RuntimeError(f"Expected only {' and '.join(sorted(APPS))} in {folder}, found: {', '.join(entries)}")
    return [folder / name for name in sorted(APPS)]


def macho_files(app):
    """Return the Mach-O files of an app bundle, its main executable last."""
    app = app.resolve()
    executable = app / "Contents/MacOS" / APPS[app.name]
    result = []
    for path in sorted(app.rglob("*")):
        if path.is_symlink():
            if not path.resolve().is_relative_to(app):
                raise RuntimeError(f"Symlink leaves the app bundle: {path}")
            continue
        if path.is_file() and path != executable:
            with path.open("rb") as stream:
                if stream.read(4) in MACHO_MAGIC:
                    result.append(path)
    with executable.open("rb") as stream:
        if stream.read(4) not in MACHO_MAGIC:
            raise RuntimeError(f"{app.name} must contain a Mach-O {executable.relative_to(app)}")
    return [*result, executable]


def verify_signatures(folder, team):
    for app in apps(folder):
        for binary in [*macho_files(app), app]:
            run(["codesign", "--verify", "--strict", "--all-architectures", binary])
            details = run(["codesign", "--display", "--verbose=4", binary]).stderr
            if f"TeamIdentifier={team}" not in details or "Authority=Developer ID Application:" not in details:
                raise RuntimeError(f"Missing expected Developer ID signature: {binary}")
            if "Timestamp=" not in details:
                raise RuntimeError(f"Missing secure timestamp: {binary}")
            flags = re.search(r"flags=0x([0-9a-fA-F]+)", details)
            if binary == app and (not flags or not int(flags[1], 16) & 0x10000):
                raise RuntimeError(f"{app.name} must enable Hardened Runtime")
        if app.name in ENTITLEMENTS:
            entitlements = run(["codesign", "--display", "--entitlements", "-", "--xml", app]).stdout
            try:
                granted = plistlib.loads(entitlements.encode()).get(LIBRARY_VALIDATION) is True
            except (plistlib.InvalidFileException, ValueError, AttributeError):
                granted = False
            if not granted:
                raise RuntimeError(f"{app.name} must allow mod libraries ({LIBRARY_VALIDATION})")
        run(["codesign", "--verify", "--deep", "--strict", app])


def sign_folder(folder, work):
    state = load_state(work)
    count = 0
    for app in apps(folder):
        # Sign nested code before the bundle, after all install_name_tool edits;
        # signing the bundle signs its main executable.
        *libraries, _ = macho_files(app)
        args = ["codesign", "--force", "--timestamp", "--sign", state["identity"], "--keychain", state["keychain"]]
        for library in libraries:
            run([*args, library])
        entitlements = ["--entitlements", ENTITLEMENTS[app.name]] if app.name in ENTITLEMENTS else []
        run([*args, "--options", "runtime", *entitlements, app])
        count += len(libraries) + 1
    verify_signatures(folder, state["team"])
    print(f"Verified Developer ID signatures on {count} Mach-O files in {len(APPS)} apps")


def notarize(folder, image, work):
    state = load_state(work)
    verify_signatures(folder, state["team"])
    image.parent.mkdir(parents=True, exist_ok=True)
    run(["hdiutil", "create", "-ov", "-volname", "Ballance", "-srcfolder", folder,
         "-fs", "HFS+", "-format", "UDZO", image])
    run(["codesign", "--force", "--timestamp", "--sign", state["identity"],
         "--keychain", state["keychain"], image])
    submission = submit(image, state, work)
    run(["hdiutil", "verify", image])
    print(f"Notarized {image.name} (submission {submission})")


def submit(path, state, work):
    """Notarize and staple path; return the submission id."""
    auth = ["--keychain-profile", state["profile"], "--keychain", state["keychain"]]
    submission = run(["xcrun", "notarytool", "submit", path, *auth,
                      "--wait", "--timeout", "90m", "--output-format", "json"], check=False)
    try:
        result = json.loads(submission.stdout)
    except ValueError:
        raise RuntimeError("Notarization did not return JSON: " + submission.stderr) from None
    diagnostics = work / f"notary-{path.suffix[1:]}"
    write_json(Path(f"{diagnostics}-result.json"), result)
    if result.get("id"):
        log = run(["xcrun", "notarytool", "log", result["id"], *auth], check=False)
        if log.returncode == 0:
            Path(f"{diagnostics}-log.json").write_text(log.stdout)
    if submission.returncode or result.get("status") != "Accepted":
        raise RuntimeError(f"Apple did not accept notarization of {path.name}; inspect {diagnostics.name}-result.json and {diagnostics.name}-log.json")
    run(["xcrun", "stapler", "staple", path])
    run(["xcrun", "stapler", "validate", path])
    return result["id"]


def setup_package(folder, package, work):
    """Rebuild the setup package from the signed apps; sign and notarize it with an installer identity."""
    state = load_state(work)
    verify_signatures(folder, state["team"])
    identity = state.get("installer_identity")
    signing = [f"-DSIGN_IDENTITY={identity}", f"-DKEYCHAIN={state['keychain']}"] if identity else []
    run(["cmake", f"-DAPPS_DIR={folder}", f"-DOUTPUT={package}", *signing,
         "-P", SOURCE_DIR / "cmake/CreateMacOSSetup.cmake"])
    if not identity:
        print(f"::warning::{package.name} is not signed: the MACOS_INSTALLER_CERTIFICATE secrets are not configured")
        return
    signature = run(["pkgutil", "--check-signature", package]).stdout
    if "Developer ID Installer:" not in signature or f"({state['team']})" not in signature:
        raise RuntimeError(f"Missing expected Developer ID Installer signature: {package.name}")
    submission = submit(package, state, work)
    with tempfile.TemporaryDirectory(prefix="download-test-", dir=work) as temporary:
        run(["spctl", "--assess", "--type", "install", "--verbose=4", download(package, Path(temporary))])
    print(f"Notarized {package.name} (submission {submission}); it passed Gatekeeper assessment")


def quarantine(path):
    run(["xattr", "-w", "com.apple.quarantine", f"0083;{int(time.time()):x};BallancedCI;", path])


def download(path, directory):
    """Copy path into directory with the quarantine attribute that a browser download gets."""
    downloaded = directory / path.name
    shutil.copy2(path, downloaded)
    quarantine(downloaded)
    return downloaded


def verify_image(image, work):
    state = load_state(work)
    run(["xcrun", "stapler", "validate", image])
    # Keep quarantine in place during the distribution test.
    with tempfile.TemporaryDirectory(prefix="download-test-", dir=work) as temporary:
        temporary = Path(temporary)
        downloaded = download(image, temporary)
        run(["spctl", "--assess", "--type", "open", "--context", "context:primary-signature", "--verbose=4", downloaded])
        mounted = temporary / "mounted"
        mounted.mkdir()
        run(["hdiutil", "attach", "-readonly", "-nobrowse", "-mountpoint", mounted, downloaded])
        try:
            verify_signatures(mounted, state["team"])
            # Users drag the apps to Applications; start them from such a copy.
            applications = temporary / "Applications"
            for app in apps(mounted):
                run(["ditto", app, applications / app.name])
            for path in [applications, *applications.rglob("*")]:
                if not path.is_symlink():
                    quarantine(path)
            game = applications / "Ballance.app/Contents/MacOS/Player"
            startup = run([game, "--config", temporary / "Player.ini",
                           "--rasterizer", "release-verification-invalid"], check=False, timeout=30)
            if startup.returncode != 2 or "Invalid rasterizer selection" not in startup.stderr:
                raise RuntimeError("Quarantined Ballance.app failed startup: " + startup.stdout + startup.stderr)
            installer = applications / "Ballance Installer.app/Contents/MacOS/Installer"
            startup = run([installer, "--check"], check=False, timeout=30)
            if startup.returncode != 0 or not startup.stdout.startswith("Ballance Installer"):
                raise RuntimeError("Quarantined Ballance Installer.app failed startup: " + startup.stdout + startup.stderr)
        finally:
            run(["hdiutil", "detach", mounted])
    print("Stapled DMG passed Gatekeeper assessment and quarantined startup of both apps")


def cleanup(work):
    state_file = work / "state.json"
    if not state_file.exists():
        return
    state = load_state(work)
    run(["security", "list-keychains", "-d", "user", "-s", *state["previous_keychains"]])
    keychain = work / "release.keychain-db"
    if keychain.exists():
        run(["security", "delete-keychain", keychain])
    (work / "identity.p12").unlink(missing_ok=True)


def main():
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("setup", "sign", "notarize", "verify", "setup-package", "cleanup"))
    parser.add_argument("--work-dir", type=Path, required=True)
    parser.add_argument("--folder", type=Path, help="the disk image folder holding the two apps")
    parser.add_argument("--image", type=Path)
    parser.add_argument("--package", type=Path, help="the setup package to rebuild from --folder")
    args = parser.parse_args()
    work = args.work_dir.resolve()
    if args.operation == "setup":
        setup(work)
    elif args.operation == "cleanup":
        cleanup(work)
    elif args.operation == "sign":
        sign_folder(args.folder.resolve(), work)
    elif args.operation == "notarize":
        notarize(args.folder.resolve(), args.image.resolve(), work)
    elif args.operation == "setup-package":
        setup_package(args.folder.resolve(), args.package.resolve(), work)
    else:
        verify_image(args.image.resolve(), work)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, ValueError) as error:
        print(f"::error::{error}", file=sys.stderr)
        sys.exit(1)
