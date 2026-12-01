# Builds and verifies a macOS Ballance.app bundle from STAGE_ROOT, including
# relocating the bundle to a path with spaces and Unicode characters and
# launching Player from working directory "/".

if (NOT DEFINED BUILD_DIR OR NOT DEFINED STAGE_ROOT)
    message(FATAL_ERROR "BUILD_DIR and STAGE_ROOT are required")
endif ()

set(_test_root "${BUILD_DIR}/macos-app-bundle-test")
file(REMOVE_RECURSE "${_test_root}")
file(MAKE_DIRECTORY "${_test_root}")

set(_app_bundle "${_test_root}/Ballance.app")

execute_process(
        COMMAND "${CMAKE_COMMAND}"
                "-DSTAGE_ROOT:PATH=${STAGE_ROOT}"
                "-DAPP_OUTPUT:PATH=${_app_bundle}"
                "-DAPP_SHORT_VERSION:STRING=${APP_SHORT_VERSION}"
                "-DAPP_VERSION:STRING=${APP_VERSION}"
                "-DSIGN_IDENTITY:STRING=-"
                -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSAppBundle.cmake"
        COMMAND_ERROR_IS_FATAL ANY
)

execute_process(
        COMMAND "${CMAKE_COMMAND}"
                "-DAPP_BUNDLE:PATH=${_app_bundle}"
                "-DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${BALLANCE_COMPONENT_MANIFEST}"
                "-DBALLANCE_BUILD_STATIC:BOOL=${BALLANCE_BUILD_STATIC}"
                "-DCHECK_ASSETS:BOOL=${CHECK_ASSETS}"
                "-DCHECK_SDL3_RUNTIME:BOOL=${CHECK_SDL3_RUNTIME}"
                "-DCHECK_SIGNATURE:BOOL=ON"
                "-DCHECK_LAUNCH:BOOL=ON"
                -P "${CMAKE_CURRENT_LIST_DIR}/VerifyMacOSAppBundle.cmake"
        COMMAND_ERROR_IS_FATAL ANY
)

# Verify the bundle stays self-contained after moving to a folder with spaces and Unicode.
set(_relocated_dir "${_test_root}/移动 应用")
file(MAKE_DIRECTORY "${_relocated_dir}")
set(_relocated_app "${_relocated_dir}/Ballance.app")
file(RENAME "${_app_bundle}" "${_relocated_app}")

execute_process(
        COMMAND "${CMAKE_COMMAND}"
                "-DAPP_BUNDLE:PATH=${_relocated_app}"
                "-DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${BALLANCE_COMPONENT_MANIFEST}"
                "-DBALLANCE_BUILD_STATIC:BOOL=${BALLANCE_BUILD_STATIC}"
                "-DCHECK_ASSETS:BOOL=${CHECK_ASSETS}"
                "-DCHECK_SDL3_RUNTIME:BOOL=${CHECK_SDL3_RUNTIME}"
                "-DCHECK_SIGNATURE:BOOL=ON"
                "-DCHECK_LAUNCH:BOOL=ON"
                -P "${CMAKE_CURRENT_LIST_DIR}/VerifyMacOSAppBundle.cmake"
        COMMAND_ERROR_IS_FATAL ANY
)

# Verify bundled font relocation if the stage carried Bin/data/fonts.
if (IS_DIRECTORY "${STAGE_ROOT}/Bin/data/fonts")
    if (NOT IS_DIRECTORY "${_relocated_app}/Contents/Resources/data/fonts")
        message(FATAL_ERROR "Bundled fonts were not relocated to Contents/Resources/data/fonts")
    endif ()
endif ()

file(REMOVE_RECURSE "${_test_root}")
message(STATUS "[MacOSAppBundle] Bundle creation, relocation, codesign, and launch checks passed")
