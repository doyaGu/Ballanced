# Root-only staging, asset installation, and layout test registration.

include(CTest)
include(BallanceComponentRegistry)

configure_file("${CMAKE_CURRENT_LIST_DIR}/RuntimeComponents.cmake.in"
        "${CMAKE_CURRENT_BINARY_DIR}/RuntimeComponents.cmake" @ONLY)
set(_ballance_component_manifest "${CMAKE_CURRENT_BINARY_DIR}/RuntimeComponents.cmake")

set(_ballance_can_run_target_executables ON)
if (WIN32 AND CMAKE_GENERATOR_PLATFORM)
    string(TOLOWER "${CMAKE_GENERATOR_PLATFORM}" _ballance_target_platform_lc)
    string(TOLOWER "${CMAKE_HOST_SYSTEM_PROCESSOR}" _ballance_host_processor_lc)
    if (_ballance_target_platform_lc STREQUAL "arm64" AND
            NOT _ballance_host_processor_lc MATCHES "^(arm64|aarch64)$")
        set(_ballance_can_run_target_executables OFF)
    endif ()
endif ()

set(_ballance_sdl3_runtime_target "")
if (TARGET SDL3::SDL3-shared)
    set(_ballance_sdl3_runtime_target SDL3::SDL3-shared)
elseif (TARGET SDL3::SDL3)
    get_target_property(_ballance_sdl3_runtime_target SDL3::SDL3 ALIASED_TARGET)
    if (NOT _ballance_sdl3_runtime_target)
        set(_ballance_sdl3_runtime_target SDL3::SDL3)
    endif ()
    get_target_property(_ballance_sdl3_type ${_ballance_sdl3_runtime_target} TYPE)
    get_target_property(_ballance_sdl3_imported ${_ballance_sdl3_runtime_target} IMPORTED)
    if (NOT _ballance_sdl3_imported OR NOT _ballance_sdl3_type STREQUAL "SHARED_LIBRARY")
        set(_ballance_sdl3_runtime_target "")
    endif ()
endif ()

if (BUILD_TESTING AND PLAYER_BUILD_TESTS AND TARGET SDL3::SDL3 AND _ballance_can_run_target_executables)
    add_executable(PlayerSdlShortcutsTest
            "${CMAKE_SOURCE_DIR}/Source/Player/tests/PlayerSdlShortcutsTest.cpp"
            "${CMAKE_SOURCE_DIR}/Source/Player/src/PlayerSdlShortcuts.cpp"
    )
    target_compile_features(PlayerSdlShortcutsTest PRIVATE cxx_std_17)
    target_include_directories(PlayerSdlShortcutsTest PRIVATE
            "${CMAKE_SOURCE_DIR}/Source/Player/src"
    )
    target_link_libraries(PlayerSdlShortcutsTest PRIVATE SDL3::SDL3)
    set_target_properties(PlayerSdlShortcutsTest PROPERTIES FOLDER "Tests")
    if (COMMAND ckre_copy_runtime_dependencies)
        ckre_copy_runtime_dependencies(PlayerSdlShortcutsTest)
    endif ()
    if (_ballance_sdl3_runtime_target)
        set_target_properties(PlayerSdlShortcutsTest PROPERTIES
                BUILD_WITH_INSTALL_RPATH FALSE
                BUILD_RPATH "$<TARGET_FILE_DIR:${_ballance_sdl3_runtime_target}>"
        )
    endif ()
    add_test(NAME PlayerSdlShortcutsTest COMMAND PlayerSdlShortcutsTest)
elseif (BUILD_TESTING AND PLAYER_BUILD_TESTS AND NOT _ballance_can_run_target_executables)
    message(STATUS "PlayerSdlShortcutsTest disabled: host cannot run target executables")
endif ()

get_property(_ballance_stage_is_multi_config GLOBAL PROPERTY GENERATOR_IS_MULTI_CONFIG)

add_custom_target(ballance_ci_tests)
foreach (_test_target IN ITEMS player_ci_tests PlayerSdlShortcutsTest)
    if (TARGET ${_test_target})
        add_dependencies(ballance_ci_tests ${_test_target})
    endif ()
endforeach ()

if (_ballance_stage_is_multi_config)
    set(_ballance_install_cmd "${CMAKE_COMMAND}" --install "${CMAKE_BINARY_DIR}" --config "$<CONFIG>" --component Runtime)
else ()
    set(_ballance_install_cmd "${CMAKE_COMMAND}" --install "${CMAKE_BINARY_DIR}" --component Runtime)
endif ()

if (APPLE)
    set(_ballance_stage_snapshot "${CMAKE_BINARY_DIR}/stage-install-snapshot")
    add_custom_target(stage
            COMMAND "${CMAKE_COMMAND}" -E rm -rf "${_ballance_stage_snapshot}"
            COMMAND ${_ballance_install_cmd} --prefix "${_ballance_stage_snapshot}"
            COMMAND "${CMAKE_COMMAND}"
            -DBUILD_ROOT:PATH=${CMAKE_BINARY_DIR}
            -DSNAPSHOT_ROOT:PATH=${_ballance_stage_snapshot}
            -DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}
            -P "${CMAKE_CURRENT_LIST_DIR}/PromoteStageSnapshot.cmake"
            COMMENT "Installing to ${CMAKE_INSTALL_PREFIX}"
            USES_TERMINAL
            VERBATIM
    )
else ()
    add_custom_target(stage
            COMMAND ${_ballance_install_cmd}
            COMMENT "Installing to ${CMAKE_INSTALL_PREFIX}"
            USES_TERMINAL
            VERBATIM
    )
endif ()

foreach (_target IN LISTS BALLANCE_RUNTIME_TARGETS)
    if (TARGET ${_target})
        add_dependencies(stage ${_target})
    endif ()
endforeach ()

add_test(NAME ComponentRegistry
        COMMAND "${CMAKE_COMMAND}"
            -DSOURCE_DIR:PATH=${CMAKE_SOURCE_DIR}
            -DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${_ballance_component_manifest}
            -P "${CMAKE_CURRENT_LIST_DIR}/VerifyComponentRegistry.cmake"
)
add_test(NAME ComponentRegistrySelection
        COMMAND "${CMAKE_COMMAND}"
            "-DTEST_SOURCE_DIR=${CMAKE_SOURCE_DIR}"
            "-DTEST_BINARY_DIR=${CMAKE_CURRENT_BINARY_DIR}/Testing"
            -P "${CMAKE_CURRENT_LIST_DIR}/TestComponentRegistrySelection.cmake"
)
if (TARGET PlayerSdlShortcutsTest)
    add_dependencies(stage PlayerSdlShortcutsTest)
endif ()

set(_ballance_check_sdl3_runtime OFF)
if (_ballance_sdl3_runtime_target)
    set(_ballance_check_sdl3_runtime ON)
    if (APPLE)
        get_target_property(_ballance_sdl3_is_framework
                ${_ballance_sdl3_runtime_target} FRAMEWORK)
        if (_ballance_sdl3_is_framework)
            message(FATAL_ERROR
                    "SDL3 framework packages are not supported by the macOS stage layout; use a shared-library package")
        endif ()
        install(SCRIPT "${CMAKE_CURRENT_LIST_DIR}/RelocateMacOSRuntime.cmake"
                COMPONENT Runtime)
    endif ()
endif ()

if (BALLANCE_EFFECTIVE_ASSETS_ROOT AND EXISTS "${BALLANCE_EFFECTIVE_ASSETS_ROOT}")
    message(STATUS "[Ballance] Staging assets from: ${BALLANCE_EFFECTIVE_ASSETS_ROOT}")

    install(DIRECTORY
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/Textures"
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/Sounds"
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/Text"
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/3D Entities"
            DESTINATION . OPTIONAL
            COMPONENT Runtime
    )

    install(FILES
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/base.cmo"
            "${BALLANCE_EFFECTIVE_ASSETS_ROOT}/Database.tdb"
            DESTINATION . OPTIONAL
            COMPONENT Runtime
    )
elseif (BALLANCE_EFFECTIVE_ASSETS_ROOT)
    message(WARNING "[Ballance] Asset path not found: ${BALLANCE_EFFECTIVE_ASSETS_ROOT}")
endif ()

if (BALLANCE_DIR AND EXISTS "${BALLANCE_DIR}")
    message(STATUS "[Ballance] Deploy target: ${BALLANCE_DIR}")
    message(STATUS "  Sync ${CMAKE_INSTALL_PREFIX} manually after staging")
elseif (BALLANCE_DIR)
    message(NOTICE "[Ballance] Deploy path not found: ${BALLANCE_DIR}")
endif ()

add_test(NAME StageInstall
        COMMAND "${CMAKE_COMMAND}"
        -DSOURCE_DIR:PATH=${CMAKE_SOURCE_DIR}
        -DBUILD_DIR:PATH=${CMAKE_BINARY_DIR}
        -DCONFIG:STRING=${BALLANCE_TEST_CONFIG}
        -P "${CMAKE_CURRENT_LIST_DIR}/RunStageInstall.cmake"
)

# StageInstall may regenerate and relink libraries used by the other tests.
# Keep the build-tree mutation separate from processes loading those libraries.
set_tests_properties(StageInstall PROPERTIES RUN_SERIAL TRUE)

add_test(NAME StageLayout
        COMMAND "${CMAKE_COMMAND}"
        -DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}
        -DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${_ballance_component_manifest}
        -DBALLANCE_BUILD_STATIC:BOOL=${BALLANCE_BUILD_STATIC}
        -DCHECK_ASSETS:BOOL=$<BOOL:${BALLANCE_EFFECTIVE_ASSETS_ROOT}>
        -DCHECK_SDL3_RUNTIME:BOOL=${_ballance_check_sdl3_runtime}
        -P "${CMAKE_CURRENT_LIST_DIR}/VerifyStage.cmake"
)

set_tests_properties(StageLayout PROPERTIES DEPENDS StageInstall)

# dist: stage, then write the release package for this platform and linkage.
if (WIN32)
    set(_ballance_package_format zip)
elseif (APPLE)
    set(_ballance_package_format dmg)
else ()
    set(_ballance_package_format tar.gz)
endif ()
if (BALLANCE_BUILD_STATIC)
    set(_ballance_package_variant static)
else ()
    set(_ballance_package_variant modular)
endif ()
add_custom_target(dist
        COMMAND "${CMAKE_COMMAND}"
                "-DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}"
                "-DWORK_DIR:PATH=${CMAKE_BINARY_DIR}/package"
                "-DDIST_DIR:PATH=${BALLANCE_DIST_DIR}"
                "-DSOURCE_DIR:PATH=${PROJECT_SOURCE_DIR}"
                "-DVERSION=${PROJECT_VERSION}"
                "-DPLATFORM=${BALLANCE_PACKAGE_PLATFORM}"
                "-DVARIANT=${_ballance_package_variant}"
                "-DFORMAT=${_ballance_package_format}"
                "-DHOMEPAGE=${PROJECT_HOMEPAGE_URL}"
                "-DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${_ballance_component_manifest}"
                "-DCHECK_SDL3_RUNTIME:BOOL=${_ballance_check_sdl3_runtime}"
                -P "${CMAKE_CURRENT_LIST_DIR}/PackageRelease.cmake"
        COMMENT "Packaging Ballance-${PROJECT_VERSION}-${BALLANCE_PACKAGE_PLATFORM}-${_ballance_package_variant}.${_ballance_package_format}"
        USES_TERMINAL
        VERBATIM
)
add_dependencies(dist stage)

if (APPLE)
    set(_ballance_app_min_macos "${CMAKE_OSX_DEPLOYMENT_TARGET}")
    if (NOT _ballance_app_min_macos)
        set(_ballance_app_min_macos "13.0")
    endif ()
    set(_ballance_app_icon_arg)
    if (BALLANCE_APP_ICON)
        list(APPEND _ballance_app_icon_arg "-DICON_SOURCE:FILEPATH=${BALLANCE_APP_ICON}")
    endif ()
    add_custom_target(macos_app
            COMMAND "${CMAKE_COMMAND}"
                    "-DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}"
                    "-DAPP_OUTPUT:PATH=${BALLANCE_APP_OUTPUT}"
                    "-DAPP_NAME:STRING=${BALLANCE_APP_NAME}"
                    "-DAPP_BUNDLE_IDENTIFIER:STRING=${BALLANCE_APP_BUNDLE_IDENTIFIER}"
                    "-DAPP_SHORT_VERSION:STRING=${PROJECT_VERSION}"
                    "-DAPP_VERSION:STRING=${BALLANCE_RUNTIME_VERSION}"
                    "-DAPP_MIN_MACOS_VERSION:STRING=${_ballance_app_min_macos}"
                    "-DSIGN_IDENTITY:STRING=${BALLANCE_APP_SIGN_IDENTITY}"
                    ${_ballance_app_icon_arg}
                    -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSAppBundle.cmake"
            DEPENDS stage
            COMMENT "Packaging macOS app bundle ${BALLANCE_APP_OUTPUT}"
            USES_TERMINAL
            VERBATIM
    )
    add_custom_target(macos_dmg
            COMMAND "${CMAKE_COMMAND}"
                    "-DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}"
                    "-DAPP_OUTPUT:PATH=${BALLANCE_APP_OUTPUT}"
                    "-DDMG_OUTPUT:PATH=${CMAKE_BINARY_DIR}/${BALLANCE_APP_NAME}.dmg"
                    "-DAPP_NAME:STRING=${BALLANCE_APP_NAME}"
                    "-DAPP_BUNDLE_IDENTIFIER:STRING=${BALLANCE_APP_BUNDLE_IDENTIFIER}"
                    "-DAPP_SHORT_VERSION:STRING=${PROJECT_VERSION}"
                    "-DAPP_VERSION:STRING=${BALLANCE_RUNTIME_VERSION}"
                    "-DAPP_MIN_MACOS_VERSION:STRING=${_ballance_app_min_macos}"
                    "-DSIGN_IDENTITY:STRING=${BALLANCE_APP_SIGN_IDENTITY}"
                    ${_ballance_app_icon_arg}
                    -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSAppBundle.cmake"
            DEPENDS stage
            COMMENT "Packaging macOS DMG image ${CMAKE_BINARY_DIR}/${BALLANCE_APP_NAME}.dmg"
            USES_TERMINAL
            VERBATIM
    )
endif ()

if (BUILD_TESTING AND APPLE AND _ballance_check_sdl3_runtime)
    add_test(NAME MacOSRuntimeRelocation
            COMMAND "${CMAKE_COMMAND}"
            -DBUILD_DIR:PATH=${CMAKE_BINARY_DIR}
            -DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}
            -DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${_ballance_component_manifest}
            -DBALLANCE_BUILD_STATIC:BOOL=${BALLANCE_BUILD_STATIC}
            -DCHECK_ASSETS:BOOL=OFF
            -P "${CMAKE_CURRENT_LIST_DIR}/TestMacOSRuntimeRelocation.cmake")
    set_tests_properties(MacOSRuntimeRelocation PROPERTIES DEPENDS StageInstall)
endif ()

if (BUILD_TESTING AND APPLE)
    add_test(NAME MacOSAppBundle
            COMMAND "${CMAKE_COMMAND}"
            -DBUILD_DIR:PATH=${CMAKE_BINARY_DIR}
            -DSTAGE_ROOT:PATH=${CMAKE_INSTALL_PREFIX}
            -DBALLANCE_COMPONENT_MANIFEST:FILEPATH=${_ballance_component_manifest}
            -DBALLANCE_BUILD_STATIC:BOOL=${BALLANCE_BUILD_STATIC}
            -DCHECK_ASSETS:BOOL=$<BOOL:${BALLANCE_EFFECTIVE_ASSETS_ROOT}>
            -DCHECK_SDL3_RUNTIME:BOOL=${_ballance_check_sdl3_runtime}
            -DAPP_SHORT_VERSION:STRING=${PROJECT_VERSION}
            -DAPP_VERSION:STRING=${BALLANCE_RUNTIME_VERSION}
            -P "${CMAKE_CURRENT_LIST_DIR}/TestMacOSAppBundle.cmake")
    set_tests_properties(MacOSAppBundle PROPERTIES DEPENDS StageInstall)
endif ()

if (_ballance_stage_is_multi_config)
    set_tests_properties(StageInstall StageLayout PROPERTIES
            CONFIGURATIONS "${BALLANCE_TEST_CONFIG}"
    )
endif ()
