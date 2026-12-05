# Verifies a packaged macOS .app bundle for Ballanced.
#
# Usage:
#   cmake -DAPP_BUNDLE=<path/to/Ballance.app>
#         -DBALLANCE_COMPONENT_MANIFEST=<build>/RuntimeComponents.cmake
#         [-DBALLANCE_BUILD_STATIC=OFF]
#         [-DCHECK_ASSETS=OFF]
#         [-DCHECK_SDL3_RUNTIME=ON]
#         [-DCHECK_SIGNATURE=ON]
#         [-DCHECK_LAUNCH=OFF]
#         -P VerifyMacOSAppBundle.cmake

if (NOT APPLE)
    message(FATAL_ERROR "VerifyMacOSAppBundle.cmake is supported on macOS only")
endif ()

if (NOT DEFINED APP_BUNDLE OR APP_BUNDLE STREQUAL "")
    message(FATAL_ERROR "APP_BUNDLE is required")
endif ()
if (NOT IS_DIRECTORY "${APP_BUNDLE}")
    message(FATAL_ERROR "APP_BUNDLE directory not found: ${APP_BUNDLE}")
endif ()
if (NOT DEFINED BALLANCE_COMPONENT_MANIFEST OR NOT EXISTS "${BALLANCE_COMPONENT_MANIFEST}")
    message(FATAL_ERROR "BALLANCE_COMPONENT_MANIFEST must name the configured RuntimeComponents.cmake")
endif ()

get_filename_component(APP_BUNDLE "${APP_BUNDLE}" REALPATH)
include("${CMAKE_CURRENT_LIST_DIR}/BallanceComponentRegistry.cmake")

if (NOT DEFINED CHECK_ASSETS)
    set(CHECK_ASSETS OFF)
endif ()
if (NOT DEFINED BALLANCE_BUILD_STATIC)
    set(BALLANCE_BUILD_STATIC OFF)
endif ()
if (NOT DEFINED CHECK_SDL3_RUNTIME)
    set(CHECK_SDL3_RUNTIME ON)
endif ()
if (NOT DEFINED CHECK_SIGNATURE)
    set(CHECK_SIGNATURE ON)
endif ()
if (NOT DEFINED CHECK_LAUNCH)
    set(CHECK_LAUNCH OFF)
endif ()

set(_contents "${APP_BUNDLE}/Contents")
set(_macos "${_contents}/MacOS")
set(_resources "${_contents}/Resources")

function(_require_bundle_dir rel)
    if (NOT IS_DIRECTORY "${APP_BUNDLE}/${rel}")
        message(FATAL_ERROR "Missing bundle directory: ${APP_BUNDLE}/${rel}")
    endif ()
endfunction()

function(_require_bundle_file rel)
    if (NOT EXISTS "${APP_BUNDLE}/${rel}")
        message(FATAL_ERROR "Missing bundle file: ${APP_BUNDLE}/${rel}")
    endif ()
endfunction()

function(_forbid_bundle_path rel)
    if (EXISTS "${APP_BUNDLE}/${rel}")
        message(FATAL_ERROR "Unexpected path inside bundle: ${APP_BUNDLE}/${rel}")
    endif ()
endfunction()

function(_require_resource_dylib rel_without_ext)
    get_filename_component(_lib_dir "${rel_without_ext}" DIRECTORY)
    get_filename_component(_lib_name "${rel_without_ext}" NAME)
    if (_lib_dir STREQUAL "")
        set(_alt_rel "lib${_lib_name}")
    else ()
        set(_alt_rel "${_lib_dir}/lib${_lib_name}")
    endif ()
    foreach (_prefix IN ITEMS "${rel_without_ext}" "${_alt_rel}")
        if (EXISTS "${_resources}/${_prefix}.dylib")
            return()
        endif ()
        file(GLOB _versioned LIST_DIRECTORIES FALSE "${_resources}/${_prefix}.*.dylib")
        if (_versioned)
            return()
        endif ()
    endforeach ()
    message(FATAL_ERROR "Missing shared library in bundle Resources: ${_resources}/${rel_without_ext}")
endfunction()

message(STATUS "[MacOSAppVerify] Verifying bundle: ${APP_BUNDLE}")

_require_bundle_dir("Contents")
_require_bundle_dir("Contents/MacOS")
_require_bundle_dir("Contents/Resources")
_require_bundle_dir("Contents/Resources/Bin")
_require_bundle_file("Contents/Info.plist")
_require_bundle_file("Contents/PkgInfo")
_require_bundle_file("Contents/MacOS/Player")
_require_bundle_file("Contents/Resources/Ballance.icns")
_require_bundle_file("Contents/Resources/Player.ini")
_forbid_bundle_path("Contents/Resources/Bin/Player")
_forbid_bundle_path("Contents/Resources/Bin/Player.ini")
_forbid_bundle_path("Contents/Resources/Bin/BallanceInstaller")
_forbid_bundle_path("Contents/Resources/include")
_forbid_bundle_path("Contents/Resources/lib")

file(READ "${_contents}/PkgInfo" _pkg_info)
if (NOT _pkg_info STREQUAL "APPL????")
    message(FATAL_ERROR "Invalid PkgInfo contents: '${_pkg_info}'")
endif ()

find_program(_plutil plutil REQUIRED)
execute_process(COMMAND "${_plutil}" -lint -s "${_contents}/Info.plist"
        COMMAND_ERROR_IS_FATAL ANY)
foreach (_pair IN ITEMS
        "CFBundleExecutable:Player"
        "CFBundleIconFile:Ballance"
        "CFBundlePackageType:APPL"
        "NSHighResolutionCapable:true"
        "SDL_FILESYSTEM_BASE_DIR_TYPE:resource")
    string(REPLACE ":" ";" _kv "${_pair}")
    list(GET _kv 0 _key)
    list(GET _kv 1 _expected)
    execute_process(
            COMMAND "${_plutil}" -extract "${_key}" raw -o - "${_contents}/Info.plist"
            OUTPUT_VARIABLE _actual
            OUTPUT_STRIP_TRAILING_WHITESPACE
            COMMAND_ERROR_IS_FATAL ANY
    )
    if (NOT _actual STREQUAL _expected)
        message(FATAL_ERROR "Info.plist key ${_key} expected '${_expected}', got '${_actual}'")
    endif ()
endforeach ()

# Verify LC_RPATH on Contents/MacOS/Player.
find_program(_otool otool REQUIRED)
execute_process(
        COMMAND "${_otool}" -l "${_macos}/Player"
        OUTPUT_VARIABLE _player_loads
        COMMAND_ERROR_IS_FATAL ANY
)
if (NOT _player_loads MATCHES "path @executable_path/\\.\\./Resources/Bin \\(offset ")
    message(FATAL_ERROR "Contents/MacOS/Player is missing LC_RPATH @executable_path/../Resources/Bin")
endif ()

# Verify runtime libraries and relocatable SDL3 install names.
if (CHECK_SDL3_RUNTIME)
    _require_resource_dylib("Bin/SDL3")
    file(GLOB _sdl_candidates LIST_DIRECTORIES FALSE
            "${_resources}/Bin/libSDL3*.dylib"
            "${_resources}/Bin/SDL3*.dylib")
    set(_sdl_files "")
    foreach (_candidate IN LISTS _sdl_candidates)
        if (NOT IS_SYMLINK "${_candidate}")
            list(APPEND _sdl_files "${_candidate}")
        endif ()
    endforeach ()
    list(LENGTH _sdl_files _sdl_count)
    if (NOT _sdl_count EQUAL 1)
        message(FATAL_ERROR "Expected one regular SDL3 dylib in bundle Bin/, found ${_sdl_count}")
    endif ()
    list(GET _sdl_files 0 _sdl_path)
    get_filename_component(_sdl_name "${_sdl_path}" NAME)
    set(_sdl_install_name "@rpath/${_sdl_name}")
    execute_process(COMMAND "${_otool}" -D "${_sdl_path}"
            OUTPUT_VARIABLE _sdl_id_out COMMAND_ERROR_IS_FATAL ANY)
    string(REPLACE "\n" ";" _sdl_id_lines "${_sdl_id_out}")
    list(FILTER _sdl_id_lines EXCLUDE REGEX "^$")
    list(GET _sdl_id_lines -1 _sdl_id)
    string(STRIP "${_sdl_id}" _sdl_id)
    if (NOT _sdl_id STREQUAL _sdl_install_name)
        message(FATAL_ERROR "Non-relocatable SDL3 install name in bundle: ${_sdl_id}")
    endif ()

    set(_macho_files "${_macos}/Player")
    foreach (_dir IN ITEMS Bin RenderEngines Managers Plugins BuildingBlocks)
        file(GLOB _libs LIST_DIRECTORIES FALSE "${_resources}/${_dir}/*.dylib")
        list(APPEND _macho_files ${_libs})
    endforeach ()
    foreach (_macho IN LISTS _macho_files)
        if (IS_SYMLINK "${_macho}")
            continue()
        endif ()
        execute_process(COMMAND "${_otool}" -L "${_macho}"
                OUTPUT_VARIABLE _deps COMMAND_ERROR_IS_FATAL ANY)
        string(REPLACE "\n" ";" _dep_lines "${_deps}")
        foreach (_line IN LISTS _dep_lines)
            if (_line MATCHES "^[\t ]+(.+) \\(compatibility version ")
                set(_dep "${CMAKE_MATCH_1}")
                get_filename_component(_dep_name "${_dep}" NAME)
                if (_dep_name STREQUAL _sdl_name AND NOT _dep STREQUAL _sdl_install_name)
                    message(FATAL_ERROR "Non-relocatable SDL3 dependency in ${_macho}: ${_dep}")
                endif ()
            endif ()
        endforeach ()
    endforeach ()
endif ()

if (BALLANCE_BUILD_STATIC)
    foreach (_config IN LISTS BALLANCE_RENDER_ENGINE_RUNTIME_CONFIGS)
        _require_bundle_file("Contents/Resources/${_config}")
        _forbid_bundle_path("Contents/Resources/Bin/${_config}")
    endforeach ()
else ()
    foreach (_dir IN ITEMS RenderEngines Managers Plugins BuildingBlocks)
        _require_bundle_dir("Contents/Resources/${_dir}")
    endforeach ()
    _require_resource_dylib("Bin/CK2")
    _require_resource_dylib("Bin/VxMath")
    foreach (_renderer IN LISTS BALLANCE_RENDER_ENGINE_RUNTIME_OUTPUTS)
        _require_resource_dylib("RenderEngines/${_renderer}")
    endforeach ()
    foreach (_config IN LISTS BALLANCE_RENDER_ENGINE_RUNTIME_CONFIGS)
        _require_bundle_file("Contents/Resources/RenderEngines/${_config}")
    endforeach ()
    foreach (_mgr IN LISTS BALLANCE_MANAGER_RUNTIME_OUTPUTS)
        _require_resource_dylib("Managers/${_mgr}")
    endforeach ()
    foreach (_plugin IN LISTS BALLANCE_PLUGIN_RUNTIME_OUTPUTS)
        _require_resource_dylib("Plugins/${_plugin}")
    endforeach ()
    foreach (_bb IN LISTS BALLANCE_BUILDING_BLOCK_REQUIRED_OUTPUTS)
        _require_resource_dylib("BuildingBlocks/${_bb}")
    endforeach ()
endif ()

if (CHECK_ASSETS)
    foreach (_dir IN ITEMS Textures Sounds Text "3D Entities")
        _require_bundle_dir("Contents/Resources/${_dir}")
    endforeach ()
    foreach (_file IN ITEMS base.cmo Database.tdb)
        _require_bundle_file("Contents/Resources/${_file}")
    endforeach ()
endif ()

if (CHECK_SIGNATURE)
    find_program(_codesign codesign REQUIRED)
    execute_process(
            COMMAND "${_codesign}" --verify --deep --strict --verbose=2 "${APP_BUNDLE}"
            COMMAND_ERROR_IS_FATAL ANY
    )
endif ()

if (CHECK_LAUNCH)
    set(_probe_cfg "${CMAKE_CURRENT_BINARY_DIR}/app-bundle-launch-probe.ini")
    file(REMOVE "${_probe_cfg}")
    # Launch from "/" just like Finder / LaunchServices does.
    execute_process(
            COMMAND "${CMAKE_COMMAND}" -E env "DYLD_PRINT_LIBRARIES=1"
                    "${_macos}/Player" --config "${_probe_cfg}" --rasterizer bundle-probe-invalid
            WORKING_DIRECTORY "/"
            RESULT_VARIABLE _launch_res
            OUTPUT_VARIABLE _launch_out
            ERROR_VARIABLE _launch_err
            TIMEOUT 15
    )
    file(REMOVE "${_probe_cfg}")
    if (NOT _launch_res EQUAL 2 OR NOT _launch_err MATCHES "Invalid rasterizer selection")
        message(FATAL_ERROR
                "Bundled Player failed launch probe from '/': exit=${_launch_res}\n${_launch_out}\n${_launch_err}")
    endif ()
    if (CHECK_SDL3_RUNTIME)
        string(FIND "${_launch_err}" "${_sdl_path}" _loaded_bundle_sdl)
        if (_loaded_bundle_sdl LESS 0)
            message(FATAL_ERROR "Bundled Player did not load SDL3 from ${_sdl_path}:\n${_launch_err}")
        endif ()
    endif ()
    message(STATUS "[MacOSAppVerify] Launch probe from '/' succeeded and loaded bundled SDL3")
endif ()

message(STATUS "[MacOSAppVerify] Verification complete")
