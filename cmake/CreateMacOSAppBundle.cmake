# Creates a self-contained macOS .app bundle from a staged Ballance runtime.
#
# Usage:
#   cmake -DSTAGE_ROOT=<staged-runtime-dir>
#         -DAPP_OUTPUT=<path/to/Ballance.app>
#         [-DASSETS_ROOT=<game-assets-dir>]
#         [-DICON_SOURCE=<path/to/icon.{icns,ico,png}>]
#         [-DAPP_NAME=Ballance]
#         [-DAPP_DISPLAY_NAME=Ballance]
#         [-DAPP_BUNDLE_IDENTIFIER=org.ballanced.player]
#         [-DAPP_SHORT_VERSION=0.2.0]
#         [-DAPP_VERSION=0.2.0.0]
#         [-DAPP_MIN_MACOS_VERSION=13.0]
#         [-DSIGN_IDENTITY=-|NONE|<identity>]
#         [-DREQUIRE_ASSETS=OFF|ON]
#         [-DZIP_OUTPUT=<path/to/Ballance.zip>]
#         [-DDMG_OUTPUT=<path/to/Ballance.dmg>]
#         -P CreateMacOSAppBundle.cmake

if (NOT APPLE)
    message(FATAL_ERROR "CreateMacOSAppBundle.cmake is supported on macOS only")
endif ()

if (NOT DEFINED STAGE_ROOT OR STAGE_ROOT STREQUAL "")
    message(FATAL_ERROR "STAGE_ROOT is required")
endif ()
if (NOT IS_DIRECTORY "${STAGE_ROOT}")
    message(FATAL_ERROR "STAGE_ROOT directory not found: ${STAGE_ROOT}")
endif ()
if (NOT DEFINED APP_OUTPUT OR APP_OUTPUT STREQUAL "")
    message(FATAL_ERROR "APP_OUTPUT is required")
endif ()

get_filename_component(STAGE_ROOT "${STAGE_ROOT}" REALPATH)
get_filename_component(APP_OUTPUT "${APP_OUTPUT}" ABSOLUTE)
if (NOT APP_OUTPUT MATCHES "\\.app$")
    message(FATAL_ERROR "APP_OUTPUT must end with .app: ${APP_OUTPUT}")
endif ()

string(LENGTH "${STAGE_ROOT}" _stage_len)
string(LENGTH "${APP_OUTPUT}" _app_len)
if (APP_OUTPUT STREQUAL STAGE_ROOT)
    message(FATAL_ERROR "APP_OUTPUT cannot equal STAGE_ROOT")
endif ()
if (_app_len GREATER _stage_len)
    string(SUBSTRING "${APP_OUTPUT}" 0 ${_stage_len} _app_prefix)
    string(SUBSTRING "${APP_OUTPUT}" ${_stage_len} 1 _app_sep)
    if (_app_prefix STREQUAL STAGE_ROOT AND _app_sep STREQUAL "/")
        message(FATAL_ERROR "APP_OUTPUT must not be inside STAGE_ROOT: ${APP_OUTPUT}")
    endif ()
endif ()

if (NOT DEFINED INFO_PLIST_TEMPLATE OR INFO_PLIST_TEMPLATE STREQUAL "")
    set(INFO_PLIST_TEMPLATE "${CMAKE_CURRENT_LIST_DIR}/macos/Info.plist.in")
endif ()
if (NOT EXISTS "${INFO_PLIST_TEMPLATE}")
    message(FATAL_ERROR "Info.plist template not found: ${INFO_PLIST_TEMPLATE}")
endif ()

if (NOT DEFINED ICON_SOURCE OR ICON_SOURCE STREQUAL "")
    set(ICON_SOURCE "${CMAKE_CURRENT_LIST_DIR}/../Source/Player/src/Player.ico")
endif ()
if (NOT EXISTS "${ICON_SOURCE}")
    message(FATAL_ERROR "App icon source not found: ${ICON_SOURCE}")
endif ()
get_filename_component(ICON_SOURCE "${ICON_SOURCE}" REALPATH)

if (NOT DEFINED APP_NAME OR APP_NAME STREQUAL "")
    get_filename_component(APP_NAME "${APP_OUTPUT}" NAME_WE)
endif ()
if (NOT DEFINED APP_DISPLAY_NAME OR APP_DISPLAY_NAME STREQUAL "")
    set(APP_DISPLAY_NAME "${APP_NAME}")
endif ()
if (NOT DEFINED APP_BUNDLE_IDENTIFIER OR APP_BUNDLE_IDENTIFIER STREQUAL "")
    set(APP_BUNDLE_IDENTIFIER "org.ballanced.player")
endif ()
if (NOT DEFINED APP_SHORT_VERSION OR APP_SHORT_VERSION STREQUAL "")
    set(APP_SHORT_VERSION "0.2.0")
endif ()
if (NOT DEFINED APP_VERSION OR APP_VERSION STREQUAL "")
    set(APP_VERSION "${APP_SHORT_VERSION}.0")
endif ()
if (NOT DEFINED APP_MIN_MACOS_VERSION OR APP_MIN_MACOS_VERSION STREQUAL "")
    set(APP_MIN_MACOS_VERSION "13.0")
endif ()
if (NOT DEFINED APP_COPYRIGHT OR APP_COPYRIGHT STREQUAL "")
    set(APP_COPYRIGHT "Ballanced")
endif ()
if (NOT DEFINED SIGN_IDENTITY)
    set(SIGN_IDENTITY "-")
endif ()
if (NOT DEFINED REQUIRE_ASSETS)
    set(REQUIRE_ASSETS OFF)
endif ()

find_program(_otool otool REQUIRED)
find_program(_install_name_tool install_name_tool REQUIRED)
find_program(_codesign codesign REQUIRED)
find_program(_plutil plutil)

function(_is_macho_file file_path out_var)
    set(${out_var} OFF PARENT_SCOPE)
    if (IS_SYMLINK "${file_path}" OR NOT EXISTS "${file_path}" OR IS_DIRECTORY "${file_path}")
        return()
    endif ()
    execute_process(
            COMMAND "${_otool}" -hv "${file_path}"
            RESULT_VARIABLE _otool_res
            OUTPUT_VARIABLE _otool_out
            ERROR_QUIET
    )
    if (_otool_res EQUAL 0 AND _otool_out MATCHES "Mach header")
        set(${out_var} ON PARENT_SCOPE)
    endif ()
endfunction()

function(_binary_has_rpath binary_path expected_rpath out_var)
    set(${out_var} OFF PARENT_SCOPE)
    execute_process(
            COMMAND "${_otool}" -l "${binary_path}"
            OUTPUT_VARIABLE _load_cmds
            COMMAND_ERROR_IS_FATAL ANY
    )
    string(REPLACE "\n" ";" _lines "${_load_cmds}")
    set(_in_rpath OFF)
    foreach (_line IN LISTS _lines)
        if (_line MATCHES "cmd LC_RPATH")
            set(_in_rpath ON)
        elseif (_in_rpath AND _line MATCHES "^[\t ]*path (.*) \\(offset ")
            if ("${CMAKE_MATCH_1}" STREQUAL "${expected_rpath}")
                set(${out_var} ON PARENT_SCOPE)
                return()
            endif ()
            set(_in_rpath OFF)
        elseif (_line MATCHES "^[\t ]*cmd ")
            set(_in_rpath OFF)
        endif ()
    endforeach ()
endfunction()

function(_build_icns source_icon output_icns work_dir)
    string(TOLOWER "${source_icon}" _icon_lc)
    if (_icon_lc MATCHES "\\.icns$")
        file(COPY_FILE "${source_icon}" "${output_icns}")
        return()
    endif ()

    find_program(_sips sips REQUIRED)
    find_program(_iconutil iconutil REQUIRED)

    set(_iconset_dir "${work_dir}/AppIcon.iconset")
    set(_base_png "${work_dir}/AppIcon-base.png")
    file(REMOVE_RECURSE "${_iconset_dir}" "${_base_png}")
    file(MAKE_DIRECTORY "${_iconset_dir}")

    execute_process(
            COMMAND "${_sips}" -s format png "${source_icon}" --out "${_base_png}"
            OUTPUT_QUIET
            COMMAND_ERROR_IS_FATAL ANY
    )

    foreach (_spec IN ITEMS
            "16:icon_16x16.png"
            "32:icon_16x16@2x.png"
            "32:icon_32x32.png"
            "64:icon_32x32@2x.png"
            "128:icon_128x128.png"
            "256:icon_128x128@2x.png"
            "256:icon_256x256.png"
            "512:icon_256x256@2x.png"
            "512:icon_512x512.png"
            "1024:icon_512x512@2x.png")
        string(REPLACE ":" ";" _parts "${_spec}")
        list(GET _parts 0 _px)
        list(GET _parts 1 _filename)
        execute_process(
                COMMAND "${_sips}" -z "${_px}" "${_px}" "${_base_png}" --out "${_iconset_dir}/${_filename}"
                OUTPUT_QUIET
                COMMAND_ERROR_IS_FATAL ANY
        )
    endforeach ()

    execute_process(
            COMMAND "${_iconutil}" -c icns "${_iconset_dir}" -o "${output_icns}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    file(REMOVE_RECURSE "${_iconset_dir}" "${_base_png}")
endfunction()

get_filename_component(_app_parent "${APP_OUTPUT}" DIRECTORY)
get_filename_component(_app_basename "${APP_OUTPUT}" NAME)
file(MAKE_DIRECTORY "${_app_parent}")

set(_staging_work "${_app_parent}/.${_app_basename}.work")
set(_staging_app "${_staging_work}/${_app_basename}")
file(REMOVE_RECURSE "${_staging_work}")
file(MAKE_DIRECTORY "${_staging_app}/Contents/MacOS" "${_staging_app}/Contents/Resources")

set(_contents_dir "${_staging_app}/Contents")
set(_macos_dir "${_contents_dir}/MacOS")
set(_resources_dir "${_contents_dir}/Resources")

message(STATUS "[MacOSApp] Staging runtime from: ${STAGE_ROOT}")
file(COPY "${STAGE_ROOT}/"
        DESTINATION "${_resources_dir}"
        PATTERN ".DS_Store" EXCLUDE
)

if (DEFINED ASSETS_ROOT AND NOT ASSETS_ROOT STREQUAL "")
    get_filename_component(ASSETS_ROOT "${ASSETS_ROOT}" REALPATH)
    if (NOT IS_DIRECTORY "${ASSETS_ROOT}")
        file(REMOVE_RECURSE "${_staging_work}")
        message(FATAL_ERROR "ASSETS_ROOT directory not found: ${ASSETS_ROOT}")
    endif ()
    message(STATUS "[MacOSApp] Copying game assets from: ${ASSETS_ROOT}")
    foreach (_asset_dir IN ITEMS Textures Sounds Text "3D Entities")
        if (IS_DIRECTORY "${ASSETS_ROOT}/${_asset_dir}")
            file(COPY "${ASSETS_ROOT}/${_asset_dir}"
                    DESTINATION "${_resources_dir}"
                    PATTERN ".DS_Store" EXCLUDE
            )
        endif ()
    endforeach ()
    foreach (_asset_file IN ITEMS base.cmo Database.tdb)
        if (EXISTS "${ASSETS_ROOT}/${_asset_file}")
            file(COPY_FILE "${ASSETS_ROOT}/${_asset_file}" "${_resources_dir}/${_asset_file}")
        endif ()
    endforeach ()
endif ()

# Move Player executable from Contents/Resources/Bin/Player to Contents/MacOS/Player.
set(_staged_player "${_resources_dir}/Bin/Player")
set(_bundle_player "${_macos_dir}/Player")
if (NOT EXISTS "${_staged_player}")
    file(REMOVE_RECURSE "${_staging_work}")
    message(FATAL_ERROR "Staged Player executable not found: ${_staged_player}")
endif ()
file(RENAME "${_staged_player}" "${_bundle_player}")
file(CHMOD "${_bundle_player}"
        PERMISSIONS OWNER_READ OWNER_WRITE OWNER_EXECUTE
                    GROUP_READ GROUP_EXECUTE
                    WORLD_READ WORLD_EXECUTE)

# Move Player.ini alongside Contents/Resources/ where SDL_GetBasePath() resolves it.
if (EXISTS "${_resources_dir}/Bin/Player.ini")
    if (NOT EXISTS "${_resources_dir}/Player.ini")
        file(RENAME "${_resources_dir}/Bin/Player.ini" "${_resources_dir}/Player.ini")
    else ()
        file(REMOVE "${_resources_dir}/Bin/Player.ini")
    endif ()
endif ()

# Relocate bundled font data (Bin/data -> Contents/Resources/data) so VxFontSearch
# resolves SDL_GetBasePath() + "data/fonts" inside the bundle.
if (IS_DIRECTORY "${_resources_dir}/Bin/data")
    file(COPY "${_resources_dir}/Bin/data/" DESTINATION "${_resources_dir}/data")
    file(REMOVE_RECURSE "${_resources_dir}/Bin/data")
endif ()

# In static builds, CK2_3D.ini is installed in Bin/; mirror it at Resources root too.
if (EXISTS "${_resources_dir}/Bin/CK2_3D.ini" AND NOT EXISTS "${_resources_dir}/CK2_3D.ini")
    file(COPY_FILE "${_resources_dir}/Bin/CK2_3D.ini" "${_resources_dir}/CK2_3D.ini")
endif ()

# Generate app icon.
set(_icon_name "Ballance")
_build_icns("${ICON_SOURCE}" "${_resources_dir}/${_icon_name}.icns" "${_staging_work}")

# Generate Info.plist and PkgInfo.
set(BALLANCE_APP_NAME "${APP_NAME}")
set(BALLANCE_APP_DISPLAY_NAME "${APP_DISPLAY_NAME}")
set(BALLANCE_APP_EXECUTABLE "Player")
set(BALLANCE_APP_ICON_NAME "${_icon_name}")
set(BALLANCE_APP_BUNDLE_IDENTIFIER "${APP_BUNDLE_IDENTIFIER}")
set(BALLANCE_APP_SHORT_VERSION "${APP_SHORT_VERSION}")
set(BALLANCE_APP_VERSION "${APP_VERSION}")
set(BALLANCE_APP_MIN_MACOS_VERSION "${APP_MIN_MACOS_VERSION}")
set(BALLANCE_APP_COPYRIGHT "${APP_COPYRIGHT}")

configure_file("${INFO_PLIST_TEMPLATE}" "${_contents_dir}/Info.plist" @ONLY)
if (_plutil)
    execute_process(COMMAND "${_plutil}" -lint -s "${_contents_dir}/Info.plist"
            COMMAND_ERROR_IS_FATAL ANY)
endif ()
file(WRITE "${_contents_dir}/PkgInfo" "APPL????")

# Ensure Contents/MacOS/Player locates libraries in Contents/Resources/Bin via @rpath.
set(_bundle_bin_rpath "@executable_path/../Resources/Bin")
_binary_has_rpath("${_bundle_player}" "${_bundle_bin_rpath}" _has_bundle_rpath)
if (NOT _has_bundle_rpath)
    message(STATUS "[MacOSApp] Adding LC_RPATH ${_bundle_bin_rpath} to Contents/MacOS/Player")
    execute_process(
            COMMAND "${_install_name_tool}" -add_rpath "${_bundle_bin_rpath}" "${_bundle_player}"
            COMMAND_ERROR_IS_FATAL ANY
    )
endif ()

# Verify required game assets if requested.
if (REQUIRE_ASSETS)
    foreach (_dir IN ITEMS Textures Sounds Text "3D Entities")
        if (NOT IS_DIRECTORY "${_resources_dir}/${_dir}")
            file(REMOVE_RECURSE "${_staging_work}")
            message(FATAL_ERROR "Required game asset directory missing from bundle: ${_dir}")
        endif ()
    endforeach ()
    foreach (_file IN ITEMS base.cmo Database.tdb)
        if (NOT EXISTS "${_resources_dir}/${_file}")
            file(REMOVE_RECURSE "${_staging_work}")
            message(FATAL_ERROR "Required game asset file missing from bundle: ${_file}")
        endif ()
    endforeach ()
endif ()

# Sign nested Mach-O binaries bottom-up, then the main executable and outer bundle.
if (NOT SIGN_IDENTITY STREQUAL "" AND NOT SIGN_IDENTITY STREQUAL "NONE")
    message(STATUS "[MacOSApp] Signing bundle with identity '${SIGN_IDENTITY}'")
    file(GLOB_RECURSE _nested_libs LIST_DIRECTORIES FALSE
            "${_resources_dir}/*.dylib"
            "${_resources_dir}/*.bmodp"
            "${_resources_dir}/*.so"
    )
    file(GLOB _bin_entries LIST_DIRECTORIES FALSE "${_resources_dir}/Bin/*")
    set(_sign_targets ${_nested_libs})
    foreach (_entry IN LISTS _bin_entries)
        list(FIND _sign_targets "${_entry}" _idx)
        if (_idx EQUAL -1)
            _is_macho_file("${_entry}" _is_macho)
            if (_is_macho)
                list(APPEND _sign_targets "${_entry}")
            endif ()
        endif ()
    endforeach ()
    list(SORT _sign_targets)

    foreach (_target IN LISTS _sign_targets)
        if (IS_SYMLINK "${_target}")
            continue()
        endif ()
        execute_process(
                COMMAND "${_codesign}" --force --sign "${SIGN_IDENTITY}" "${_target}"
                COMMAND_ERROR_IS_FATAL ANY
        )
    endforeach ()

    execute_process(
            COMMAND "${_codesign}" --force --sign "${SIGN_IDENTITY}" "${_bundle_player}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    execute_process(
            COMMAND "${_codesign}" --force --sign "${SIGN_IDENTITY}" "${_staging_app}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    execute_process(
            COMMAND "${_codesign}" --verify --deep --strict --verbose=2 "${_staging_app}"
            COMMAND_ERROR_IS_FATAL ANY
    )
endif ()

# Atomically publish the finished .app bundle.
if (EXISTS "${APP_OUTPUT}")
    file(REMOVE_RECURSE "${APP_OUTPUT}")
endif ()
file(RENAME "${_staging_app}" "${APP_OUTPUT}")
file(REMOVE_RECURSE "${_staging_work}")
message(STATUS "[MacOSApp] Created bundle: ${APP_OUTPUT}")

# Optional macOS-preserving ZIP archive.
if (DEFINED ZIP_OUTPUT AND NOT ZIP_OUTPUT STREQUAL "")
    find_program(_ditto ditto REQUIRED)
    get_filename_component(ZIP_OUTPUT "${ZIP_OUTPUT}" ABSOLUTE)
    get_filename_component(_zip_parent "${ZIP_OUTPUT}" DIRECTORY)
    file(MAKE_DIRECTORY "${_zip_parent}")
    file(REMOVE "${ZIP_OUTPUT}")
    message(STATUS "[MacOSApp] Creating ZIP archive: ${ZIP_OUTPUT}")
    execute_process(
            COMMAND "${_ditto}" -c -k --sequesterRsrc --keepParent "${APP_OUTPUT}" "${ZIP_OUTPUT}"
            COMMAND_ERROR_IS_FATAL ANY
    )
endif ()

# Optional drag-to-Applications DMG image.
if (DEFINED DMG_OUTPUT AND NOT DMG_OUTPUT STREQUAL "")
    find_program(_hdiutil hdiutil REQUIRED)
    find_program(_ditto ditto REQUIRED)
    get_filename_component(DMG_OUTPUT "${DMG_OUTPUT}" ABSOLUTE)
    get_filename_component(_dmg_parent "${DMG_OUTPUT}" DIRECTORY)
    file(MAKE_DIRECTORY "${_dmg_parent}")
    set(_dmg_stage "${_dmg_parent}/.${_app_basename}.dmg-stage")
    file(REMOVE_RECURSE "${_dmg_stage}")
    file(MAKE_DIRECTORY "${_dmg_stage}")
    execute_process(
            COMMAND "${_ditto}" "${APP_OUTPUT}" "${_dmg_stage}/${_app_basename}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    file(CREATE_LINK "/Applications" "${_dmg_stage}/Applications" SYMBOLIC)
    file(REMOVE "${DMG_OUTPUT}")
    message(STATUS "[MacOSApp] Creating DMG image: ${DMG_OUTPUT}")
    execute_process(
            COMMAND "${_hdiutil}" create
                    -volname "${APP_DISPLAY_NAME}"
                    -srcfolder "${_dmg_stage}"
                    -ov
                    -format UDZO
                    "${DMG_OUTPUT}"
            COMMAND_ERROR_IS_FATAL ANY
    )
    file(REMOVE_RECURSE "${_dmg_stage}")
endif ()
