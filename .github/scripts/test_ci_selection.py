import unittest

from app_ci import classify


class ApplicationSelectionTest(unittest.TestCase):
    def test_validate_workflow_runs_numerical_isolation(self):
        result = classify(['.github/workflows/validate.yml'])
        self.assertEqual(result['checks'], ['ApplicationNumericalIsolation'])
        self.assertIn('ci', result['scripts'])
        self.assertTrue(result['layout'])

    def test_game_building_block_changes_select_application_checks(self):
        plugin = 'Source/BuildingBlocks/physics_RT'
        for path, layout in ((plugin, True), (plugin + '/CMakeLists.txt', True),
                             (plugin + '/PhysicsObject.cpp', False)):
            with self.subTest(path=path):
                result = classify([path])
                self.assertEqual(result['modules'], ['assembly'])
                self.assertEqual(result['checks'], ['ApplicationNumericalIsolation'])
                self.assertTrue(result['build'])
                self.assertEqual(result['layout'], layout)

    def test_android_changes_do_not_select_desktop_builds(self):
        for path in ('android/app/CMakeLists.txt', 'Source/NeMo2/android/tests/check.py'):
            result = classify([path])
            self.assertEqual(result['scripts'], ['android'])
            self.assertFalse(result['build'])
            self.assertEqual(result['modules'], [])
        self.assertEqual(classify(['android/README.md'])['scripts'], [])

    def test_nested_engine_documentation_does_not_run_application_tests(self):
        result = classify(['Source/NeMo2/README.md', 'Source/NeMo2/LICENSES/notice.txt', 'README.md'])
        self.assertFalse(result['build'])
        self.assertEqual(result['modules'], [])

    def test_player_source_selects_only_player_units(self):
        result = classify(['Source/Player/src/GamePlayer.cpp'])
        self.assertEqual(result['modules'], ['player'])
        self.assertEqual(result['checks'], ['ApplicationNumericalIsolation', 'PlayerSdlShortcutsTest'])

    def test_engine_change_selects_assembly_without_player_units(self):
        result = classify(['Source/NeMo2/Source/VxMath/src/VxVector.cpp'])
        self.assertEqual(result['modules'], ['assembly'])

    def test_windows_version_resources_keep_the_application_matrix_on_windows(self):
        result = classify(['Source/NeMo2/Source/CK2/src/Version.rc.in'])
        self.assertTrue(result['resources_only'])
        self.assertEqual(result['modules'], ['assembly'])
        mixed = classify(['Source/NeMo2/Source/CK2/src/Version.rc.in', 'Source/Player/src/GamePlayer.cpp'])
        self.assertFalse(mixed['resources_only'])

    def test_cpu_set_changes_select_player_tests(self):
        for path in ('tests/player/CMakeLists.txt', 'tests/player/performance/PreferredCores.h',
                     'tests/player/performance/PreferredCoresTest.cpp'):
            result = classify([path])
            self.assertEqual(result['modules'], ['player'])
            self.assertEqual(result['scripts'], ['player_sessions'])

    def test_player_tools_do_not_build_or_test_engine(self):
        result = classify(['tests/player/player_session.py'])
        self.assertEqual(result['scripts'], ['player_sessions'])
        self.assertFalse(result['build'])
        self.assertEqual(result['modules'], [])

    def test_release_tool_changes_do_not_run_player_tests(self):
        result = classify(['.github/scripts/macos_release.py'])
        self.assertEqual(result['scripts'], ['release'])
        self.assertEqual(result['modules'], [])

    def test_asset_staging_check_runs_for_both_producers_and_its_fixture(self):
        for path in ('cmake/BallanceOptions.cmake', 'cmake/BallanceStage.cmake',
                     'cmake/TestAssetStaging.cmake'):
            with self.subTest(path=path):
                self.assertIn('AssetStaging', classify([path])['checks'])
        self.assertFalse(classify(['cmake/TestAssetStaging.cmake'])['build'])


if __name__ == '__main__':
    unittest.main()
