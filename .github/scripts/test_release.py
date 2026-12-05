import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import macos_release as signing
import publish_release as publishing


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name).resolve()
        self.folder = self.root / "package" / "Ballance-1.2.3-macos-arm64-static"
        self.app = self.folder / "Ballance.app"
        self.player = self.app / "Contents/MacOS/Player"
        self.player.parent.mkdir(parents=True)
        self.player.write_bytes(b"\xcf\xfa\xed\xfe" + b"fixture")
        installer = self.folder / "Ballance Installer.app/Contents/MacOS/BallanceInstaller"
        installer.parent.mkdir(parents=True)
        installer.write_bytes(b"\xcf\xfa\xed\xfe" + b"fixture")
        self.revision = "a" * 40

    def packages(self, version="1.2.3"):
        dist = self.root / "dist"
        dist.mkdir(exist_ok=True)
        for platform, variant in publishing.expected_packages():
            path = dist / f"Ballance-{version}-{platform}-{variant}.{publishing.extension(platform, variant)}"
            path.write_bytes(f"{platform}-{variant}".encode())
        return dist

    def test_missing_secrets_report_names_without_values(self):
        with self.assertRaises(RuntimeError) as error:
            signing.check_secrets({"MACOS_CERTIFICATE_PASSWORD": "private-value"})
        self.assertIn("MACOS_CERTIFICATE_P12_BASE64", str(error.exception))
        self.assertNotIn("private-value", str(error.exception))

    def test_sensitive_command_failure_does_not_expose_arguments_or_output(self):
        failure = subprocess.CompletedProcess([], 1, "private-output", "private-password")
        with patch.object(signing.subprocess, "run", return_value=failure):
            with self.assertRaises(RuntimeError) as error:
                signing.run(["security", "import", "private-argument"], sensitive=True)
        self.assertNotIn("private-", str(error.exception))

    def test_libraries_are_signed_before_the_executable_and_symlink_aliases_are_skipped(self):
        bin_dir = self.app / "Contents/Resources/Bin"
        bin_dir.mkdir(parents=True)
        library = bin_dir / "libSDL3.0.dylib"
        library.write_bytes(b"\xca\xfe\xba\xbe" + b"fixture")
        (bin_dir / "alias.dylib").symlink_to(library.name)
        (bin_dir / "config.ini").write_text("data")
        self.assertEqual(signing.macho_files(self.app), [library, self.player])

    def test_external_symlink_is_rejected(self):
        (self.app / "Contents/external.dylib").symlink_to(self.root / "outside")
        with self.assertRaisesRegex(RuntimeError, "leaves the app bundle"):
            signing.macho_files(self.app)

    def test_adhoc_or_wrong_team_signature_is_rejected(self):
        with patch.object(signing, "run", return_value=subprocess.CompletedProcess([], 0, "", "Signature=adhoc\nTeamIdentifier=not set")):
            with self.assertRaisesRegex(RuntimeError, "Developer ID"):
                signing.verify_signatures(self.folder, "ABCDEFGHIJ")

    def test_runtime_in_path_does_not_count_as_hardened_runtime_flag(self):
        details = f"Executable={self.player}\nTeamIdentifier=ABCDEFGHIJ\nAuthority=Developer ID Application: Test\nTimestamp=now\nflags=0x0(none)\n"
        with patch.object(signing, "run", return_value=subprocess.CompletedProcess([], 0, "", details)):
            with self.assertRaisesRegex(RuntimeError, "Hardened Runtime"):
                signing.verify_signatures(self.folder, "ABCDEFGHIJ")

    def test_every_platform_needs_both_variants(self):
        dist = self.packages()
        self.assertEqual(len(publishing.package_files(dist, "1.2.3")), 19)
        (dist / "Ballance-1.2.3-linux-arm64-modular.tar.gz").unlink()
        with self.assertRaisesRegex(RuntimeError, "linux-arm64-modular"):
            publishing.package_files(dist, "1.2.3")

    def test_windows_and_linux_need_a_setup_and_macos_has_none(self):
        for package, extension in (("windows-arm64-setup", "exe"), ("linux-x64-setup", "run")):
            with self.subTest(package=package):
                dist = self.packages()
                (dist / f"Ballance-1.2.3-{package}.{extension}").unlink()
                with self.assertRaisesRegex(RuntimeError, package):
                    publishing.package_files(dist, "1.2.3")
        for name in ("Ballance-1.2.3-macos-arm64-setup.dmg", "Ballance-1.2.3-linux-x64-setup.exe",
                     "Ballance-1.2.3-windows-x64-setup.run"):
            with self.subTest(name=name):
                dist = self.packages()
                (dist / name).write_text("x")
                with self.assertRaisesRegex(RuntimeError, "Unexpected file"):
                    publishing.package_files(dist, "1.2.3")
                (dist / name).unlink()

    def test_unexpected_or_mismatched_files_are_rejected(self):
        for name in ("Ballance-1.2.3-windows-x64-static.tar.gz", "Ballance-9.9.9-windows-x64-static.zip",
                     "Ballance-1.2.3-windows-x64-setup.zip",
                     "ballance-sdl-windows-x64-runtime.zip", "notes.json"):
            with self.subTest(name=name):
                dist = self.packages()
                (dist / name).write_text("x")
                with self.assertRaisesRegex(RuntimeError, "Unexpected file"):
                    publishing.package_files(dist, "1.2.3")
                (dist / name).unlink()

    def test_checksums_and_notes_cover_every_package(self):
        dist = self.packages()
        packages = publishing.package_files(dist, "1.2.3")
        checksums = publishing.write_checksums(packages, dist).read_text().splitlines()
        self.assertEqual(len(checksums), 19)
        path = packages[("macos-arm64", "static")]
        self.assertIn(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}", checksums)
        self.assertEqual(len(publishing.package_files(dist, "1.2.3")), 19)
        notes = publishing.release_notes(packages, "owner/repo", "v1.2.3", macos_notarized=False)
        for package in packages.values():
            self.assertIn(f"https://github.com/owner/repo/releases/download/v1.2.3/{package.name}", notes)
        self.assertIn("not notarized", notes)
        self.assertNotIn("not notarized", publishing.release_notes(packages, "owner/repo", "v1.2.3", True))

    def test_moved_tag_prevents_upload(self):
        dist = self.packages()
        with patch.object(publishing, "remote_tag", return_value="b" * 40), \
                patch.object(publishing, "run") as command, patch.object(publishing.subprocess, "run") as raw:
            with self.assertRaisesRegex(RuntimeError, "tag moved"):
                publishing.publish(dist, "owner/repo", "v1.2.3", "1.2.3", "a" * 40, False)
            command.assert_not_called()
            raw.assert_not_called()

    def test_rejected_notarization_does_not_staple(self):
        work = self.root / "signing"
        work.mkdir()
        signing.write_json(work / "state.json", {"identity": "identity", "team": "ABCDEFGHIJ", "profile": "profile", "keychain": "keychain"})
        image = self.root / "release.dmg"
        def command(args, **kwargs):
            if "submit" in args:
                return subprocess.CompletedProcess(args, 1, json.dumps({"id": "rejected", "status": "Invalid"}), "")
            return subprocess.CompletedProcess(args, 0, "{}", "")
        with patch.object(signing, "verify_signatures"), patch.object(signing, "run", side_effect=command) as executed:
            with self.assertRaisesRegex(RuntimeError, "did not accept"):
                signing.notarize(self.folder, image, work)
        self.assertFalse(any("stapler" in call.args[0] for call in executed.call_args_list))

    def test_disk_image_holds_only_the_two_apps(self):
        work = self.root / "signing"
        work.mkdir()
        signing.write_json(work / "state.json", {"identity": "identity", "team": "ABCDEFGHIJ", "profile": "profile", "keychain": "keychain"})
        (self.folder / "README.txt").write_text("x")
        with patch.object(signing, "run") as executed:
            with self.assertRaisesRegex(RuntimeError, "Expected only Ballance Installer.app and Ballance.app"):
                signing.notarize(self.folder, self.root / "release.dmg", work)
            executed.assert_not_called()

    def test_bundles_are_signed_with_hardened_runtime_after_their_libraries(self):
        work = self.root / "signing"
        work.mkdir()
        signing.write_json(work / "state.json", {"identity": "identity", "team": "ABCDEFGHIJ", "profile": "profile", "keychain": "keychain"})
        library = self.app / "Contents/Resources/Bin/libSDL3.0.dylib"
        library.parent.mkdir(parents=True)
        library.write_bytes(b"\xca\xfe\xba\xbe" + b"fixture")
        with patch.object(signing, "verify_signatures"), patch.object(signing, "run") as executed:
            signing.sign_folder(self.folder, work)
        signed = [call.args[0] for call in executed.call_args_list]
        self.assertEqual([args[-1] for args in signed], [self.folder / "Ballance Installer.app", library, self.app])
        self.assertNotIn("runtime", signed[1])
        self.assertIn("runtime", signed[2])

    def test_existing_release_is_updated_and_uploads_are_verified(self):
        dist = self.packages()
        calls = []
        def command(args, **kwargs):
            calls.append(args)
            if args[:3] == ["gh", "release", "view"] and "--json" in args:
                assets = [{"name": p.name, "state": "uploaded", "digest": "sha256:" + publishing.sha256(p)}
                          for p in dist.iterdir()]
                return subprocess.CompletedProcess(args, 0, json.dumps({"assets": assets}), "")
            return subprocess.CompletedProcess(args, 0, "", "")
        with patch.object(publishing, "remote_tag", return_value="a" * 40), \
                patch.object(publishing, "run", side_effect=command), \
                patch.object(publishing.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, "", "")):
            publishing.publish(dist, "owner/repo", "v1.2.3", "1.2.3", "a" * 40, False)
        self.assertTrue(any(call[:3] == ["gh", "release", "upload"] and "--clobber" in call for call in calls))
        self.assertFalse(any(call[:3] == ["gh", "release", "create"] for call in calls))

    def test_failed_upload_verification_is_reported(self):
        dist = self.packages()
        def command(args, **kwargs):
            if "--json" in args:
                return subprocess.CompletedProcess(args, 0, json.dumps({"assets": []}), "")
            return subprocess.CompletedProcess(args, 0, "", "")
        with patch.object(publishing, "remote_tag", return_value="a" * 40), \
                patch.object(publishing, "run", side_effect=command), \
                patch.object(publishing.subprocess, "run", return_value=subprocess.CompletedProcess([], 1, "", "")):
            with self.assertRaisesRegex(RuntimeError, "verification failed"):
                publishing.publish(dist, "owner/repo", "v1.2.3", "1.2.3", "a" * 40, False)

if __name__ == "__main__":
    unittest.main()
