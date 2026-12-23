import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import macos_release as signing
import publish_release as publishing
import verify_linux_abi as linux_abi


class LinuxAbiTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.module = self.root / "RenderEngines/CK2_3D.so"
        self.module.parent.mkdir()
        self.module.write_bytes(b"\x7fELFfixture")
        (self.root / "README.txt").write_text("data")

    def test_only_imported_glibc_versions_count(self):
        readelf = """Version definition section '.gnu.version_d' contains 1 entry:
  000000: Rev: 1  Flags: none  Index: 1  Cnt: 1  Name: GLIBC_2.43
Version needs section '.gnu.version_r' contains 1 entry:
  000000: Version: 1  File: libc.so.6  Cnt: 4
  0x0010:   Name: GLIBC_2.9  Flags: none  Version: 2
  0x0020:   Name: GLIBC_2.39  Flags: none  Version: 3
  0x0030:   Name: GLIBCXX_3.4.32  Flags: none  Version: 4
  0x0040:   Name: GLIBC_ABI_DT_RELR  Flags: none  Version: 5
"""
        with patch.object(linux_abi.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, readelf)) as run:
            linux_abi.verify([self.root], "2.39")
        self.assertEqual(run.call_args.args[0][-1], self.module)
        self.assertEqual(run.call_count, 1)

    def test_incompatible_module_reports_path_and_versions(self):
        with patch.object(linux_abi, "glibc_requirements", return_value={"GLIBC_2.43", "GLIBC_PRIVATE"}):
            with self.assertRaisesRegex(RuntimeError, r"CK2_3D.so: requires GLIBC_2\.43") as failure:
                linux_abi.verify([self.root], "2.39")
        self.assertIn("CK2_3D.so: requires GLIBC_PRIVATE", str(failure.exception))

    def test_bundled_loader_is_rejected(self):
        loader = self.root / "ld-linux-x86-64.so.2"
        loader.write_bytes(b"\x7fELFfixture")
        with patch.object(linux_abi, "glibc_requirements", return_value=set()):
            with self.assertRaisesRegex(RuntimeError, r"ld-linux-x86-64.so.2: bundled glibc runtime"):
                linux_abi.verify([loader], "2.39")

    def test_payload_must_contain_an_elf_file(self):
        self.module.unlink()
        with self.assertRaisesRegex(RuntimeError, "No ELF files found"):
            linux_abi.verify([self.root], "2.39")


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name).resolve()
        self.folder = self.root / "package" / "Ballance-1.2.3-macos-arm64-modular"
        self.app = self.folder / "Ballance.app"
        self.player = self.app / "Contents/MacOS/Player"
        self.player.parent.mkdir(parents=True)
        self.player.write_bytes(b"\xcf\xfa\xed\xfe" + b"fixture")
        installer = self.folder / "Ballance Installer.app/Contents/MacOS/Installer"
        installer.parent.mkdir(parents=True)
        installer.write_bytes(b"\xcf\xfa\xed\xfe" + b"fixture")
        self.revision = "a" * 40

    def packages(self, version="1.2.3"):
        dist = self.root / "dist"
        dist.mkdir(exist_ok=True)
        for platform, variant in publishing.expected_packages():
            path = dist / publishing.package_name(version, platform, variant)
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

    def verify_with_entitlements(self, entitlements):
        details = f"Executable={self.player}\nTeamIdentifier=ABCDEFGHIJ\nAuthority=Developer ID Application: Test\nTimestamp=now\nflags=0x10000(runtime)\n"
        def command(args, **kwargs):
            return subprocess.CompletedProcess([], 0, entitlements if "--entitlements" in args else "", details)
        with patch.object(signing, "run", side_effect=command):
            signing.verify_signatures(self.folder, "ABCDEFGHIJ")

    def test_game_without_library_validation_entitlement_is_rejected(self):
        for entitlements in ("<plist><dict/></plist>", "",
                             f"<plist><dict><key>{signing.LIBRARY_VALIDATION}</key><false/></dict></plist>"):
            with self.subTest(entitlements=entitlements):
                with self.assertRaisesRegex(RuntimeError, "mod libraries"):
                    self.verify_with_entitlements(entitlements)

    def test_game_that_allows_mod_libraries_is_accepted(self):
        self.verify_with_entitlements(f"<plist><dict><key>{signing.LIBRARY_VALIDATION}</key><true/></dict></plist>")

    def test_release_requires_the_versioned_android_apk(self):
        dist = self.packages()
        apk = dist / "Ballance-1.2.3-android-arm64.apk"
        apk.unlink()
        with self.assertRaisesRegex(RuntimeError, "android-arm64-apk"):
            publishing.package_files(dist, "1.2.3")
        desktop = publishing.package_files(dist, "1.2.3", include_android=False)
        self.assertEqual(len(desktop), 23)
        self.assertNotIn(".apk", publishing.release_notes(desktop, "owner/repo", "v1.2.3", False))
        (dist / "org.ballanced.app-debug.apk").touch()
        with self.assertRaisesRegex(RuntimeError, "Unexpected file"):
            publishing.package_files(dist, "1.2.3")

    def test_every_desktop_platform_needs_both_variants(self):
        dist = self.packages()
        self.assertEqual(len(publishing.package_files(dist, "1.2.3")), 24)
        (dist / "Ballance-1.2.3-linux-arm64-modular.tar.gz").unlink()
        with self.assertRaisesRegex(RuntimeError, "linux-arm64-modular"):
            publishing.package_files(dist, "1.2.3")

    def test_appimages_are_required_only_on_linux(self):
        dist = self.packages()
        for platform in ("linux-x64", "linux-arm64"):
            image = dist / f"Ballance-1.2.3-{platform}.AppImage"
            image.unlink()
            with self.assertRaisesRegex(RuntimeError, f"{platform}-appimage"):
                publishing.package_files(dist, "1.2.3")
            image.touch()
        (dist / "Ballance-1.2.3-windows-x64.AppImage").touch()
        with self.assertRaisesRegex(RuntimeError, "Unexpected file"):
            publishing.package_files(dist, "1.2.3")

    def test_every_platform_needs_a_setup_of_its_own_kind(self):
        for package, extension in (("windows-arm64-setup", "exe"), ("macos-x64-setup", "pkg"),
                                   ("linux-x64-setup", "run")):
            with self.subTest(package=package):
                dist = self.packages()
                (dist / f"Ballance-1.2.3-{package}.{extension}").unlink()
                with self.assertRaisesRegex(RuntimeError, package):
                    publishing.package_files(dist, "1.2.3")
        for name in ("Ballance-1.2.3-macos-arm64-setup.dmg", "Ballance-1.2.3-linux-x64-setup.exe",
                     "Ballance-1.2.3-windows-x64-setup.run", "Ballance-1.2.3-macos-arm64-setup.exe"):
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
        self.assertEqual(len(checksums), 24)
        path = packages[("macos-arm64", "static")]
        self.assertIn(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}", checksums)
        self.assertEqual(len(publishing.package_files(dist, "1.2.3")), 24)
        notes = publishing.release_notes(packages, "owner/repo", "v1.2.3", macos_notarized=False)
        for package in packages.values():
            self.assertIn(f"https://github.com/owner/repo/releases/download/v1.2.3/{package.name}", notes)
        self.assertIn("not notarized", notes)
        self.assertIn("setups are **not signed**", notes)
        notarized = publishing.release_notes(packages, "owner/repo", "v1.2.3", True)
        self.assertNotIn("not notarized", notarized)
        self.assertIn("setups are **not signed**", notarized)
        signed = publishing.release_notes(packages, "owner/repo", "v1.2.3", True, True)
        self.assertIn("disk images and setups are signed and notarized", signed)
        self.assertNotIn("**not", signed)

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

    def test_installer_certificate_secrets_come_in_pairs(self):
        secrets = {name: "x" for name in signing.REQUIRED_SECRETS}
        secrets["APPLE_TEAM_ID"] = "ABCDEFGHIJ"
        signing.check_secrets(secrets)
        signing.check_secrets({**secrets, **{name: "x" for name in signing.INSTALLER_SECRETS}})
        with self.assertRaisesRegex(RuntimeError, "MACOS_INSTALLER_CERTIFICATE_PASSWORD"):
            signing.check_secrets({**secrets, "MACOS_INSTALLER_CERTIFICATE_P12_BASE64": "x"})

    def test_setup_package_is_rebuilt_unsigned_without_an_installer_identity(self):
        work = self.root / "signing"
        work.mkdir()
        signing.write_json(work / "state.json", {"identity": "identity", "team": "ABCDEFGHIJ", "profile": "profile", "keychain": "keychain"})
        package = self.root / "Ballance-1.2.3-macos-arm64-setup.pkg"
        with patch.object(signing, "verify_signatures") as verified, patch.object(signing, "run") as executed:
            signing.setup_package(self.folder, package, work)
        verified.assert_called_once_with(self.folder, "ABCDEFGHIJ")
        [build] = [call.args[0] for call in executed.call_args_list]
        self.assertEqual(build[0], "cmake")
        self.assertIn(f"-DOUTPUT={package}", build)
        self.assertFalse(any(str(argument).startswith("-DSIGN_IDENTITY") for argument in build))

    def test_signed_setup_package_is_notarized_and_assessed(self):
        work = self.root / "signing"
        work.mkdir()
        signing.write_json(work / "state.json", {"identity": "identity", "team": "ABCDEFGHIJ", "profile": "profile",
                                                 "keychain": "keychain", "installer_identity": "Developer ID Installer: Test (ABCDEFGHIJ)"})
        package = self.root / "Ballance-1.2.3-macos-arm64-setup.pkg"
        package.write_bytes(b"xar!")
        def command(args, **kwargs):
            if args[0] == "pkgutil":
                return subprocess.CompletedProcess(args, 0, "1. Developer ID Installer: Test (ABCDEFGHIJ)\n", "")
            if "submit" in args:
                return subprocess.CompletedProcess(args, 0, json.dumps({"id": "accepted", "status": "Accepted"}), "")
            return subprocess.CompletedProcess(args, 0, "", "")
        with patch.object(signing, "verify_signatures"), patch.object(signing, "run", side_effect=command) as executed:
            signing.setup_package(self.folder, package, work)
        calls = [call.args[0] for call in executed.call_args_list]
        self.assertIn("-DSIGN_IDENTITY=Developer ID Installer: Test (ABCDEFGHIJ)", calls[0])
        self.assertIn(["xcrun", "stapler", "staple", package], calls)
        self.assertEqual(calls[-1][:4], ["spctl", "--assess", "--type", "install"])
        self.assertTrue((work / "notary-pkg-result.json").exists())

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
        self.assertNotIn("--entitlements", signed[0])
        entitlements = signed[2][signed[2].index("--entitlements") + 1]
        self.assertIn(signing.LIBRARY_VALIDATION, entitlements.read_text())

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
