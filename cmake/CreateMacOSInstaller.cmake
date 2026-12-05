# Creates Ballance Installer.app, which imports the original game's data into
# the user's Ballance folder. It ships next to Ballance.app in the disk image
# and the setup package.
#
#   cmake -DINSTALLER_EXECUTABLE=<build>/BallanceInstaller
#         -DSDL3_LIBRARY=<stage>/Bin/libSDL3.0.dylib
#         -DAPP_OUTPUT=<path/to/Ballance Installer.app>
#         [-DAPP_BUNDLE_IDENTIFIER=io.github.doyagu.ballance.installer]
#         [-DAPP_SHORT_VERSION=0.2.0] [-DAPP_VERSION=0.2.0]
#         [-DAPP_MIN_MACOS_VERSION=13.0] [-DICON_SOURCE=<icon>]
#         [-DSIGN_IDENTITY=-|NONE|<identity>]
#         -P CreateMacOSInstaller.cmake
cmake_minimum_required(VERSION 3.25)
include("${CMAKE_CURRENT_LIST_DIR}/MacOSBundleIcon.cmake")

foreach (required IN ITEMS INSTALLER_EXECUTABLE SDL3_LIBRARY APP_OUTPUT)
    if (NOT DEFINED ${required} OR "${${required}}" STREQUAL "")
        message(FATAL_ERROR "${required} is required")
    endif ()
endforeach ()
foreach (input IN ITEMS INSTALLER_EXECUTABLE SDL3_LIBRARY)
    if (NOT EXISTS "${${input}}" OR IS_DIRECTORY "${${input}}")
        message(FATAL_ERROR "${input} not found: ${${input}}")
    endif ()
endforeach ()
if (NOT APP_OUTPUT MATCHES "\\.app$")
    message(FATAL_ERROR "APP_OUTPUT must end with .app: ${APP_OUTPUT}")
endif ()
if (NOT DEFINED APP_BUNDLE_IDENTIFIER OR APP_BUNDLE_IDENTIFIER STREQUAL "")
    set(APP_BUNDLE_IDENTIFIER "io.github.doyagu.ballance.installer")
endif ()
if (NOT DEFINED APP_SHORT_VERSION OR APP_SHORT_VERSION STREQUAL "")
    set(APP_SHORT_VERSION "0.2.0")
endif ()
if (NOT DEFINED APP_VERSION OR APP_VERSION STREQUAL "")
    set(APP_VERSION "${APP_SHORT_VERSION}")
endif ()
if (NOT DEFINED APP_MIN_MACOS_VERSION OR APP_MIN_MACOS_VERSION STREQUAL "")
    set(APP_MIN_MACOS_VERSION "13.0")
endif ()
if (NOT DEFINED ICON_SOURCE OR ICON_SOURCE STREQUAL "")
    set(ICON_SOURCE "${CMAKE_CURRENT_LIST_DIR}/../Source/Player/src/Player.ico")
endif ()
if (NOT DEFINED SIGN_IDENTITY)
    set(SIGN_IDENTITY "-")
endif ()
find_program(otool otool REQUIRED)
find_program(install_name_tool install_name_tool REQUIRED)
find_program(codesign codesign REQUIRED)

get_filename_component(APP_OUTPUT "${APP_OUTPUT}" ABSOLUTE)
get_filename_component(app_name "${APP_OUTPUT}" NAME_WE)
get_filename_component(work "${APP_OUTPUT}" DIRECTORY)
set(work "${work}/.installer.work")
set(app "${work}/${app_name}.app")
set(executable "BallanceInstaller")
file(REMOVE_RECURSE "${work}")
file(MAKE_DIRECTORY "${app}/Contents/MacOS" "${app}/Contents/Frameworks" "${app}/Contents/Resources")

file(COPY_FILE "${INSTALLER_EXECUTABLE}" "${app}/Contents/MacOS/${executable}")
file(CHMOD "${app}/Contents/MacOS/${executable}" PERMISSIONS
        OWNER_READ OWNER_WRITE OWNER_EXECUTE GROUP_READ GROUP_EXECUTE WORLD_READ WORLD_EXECUTE)
get_filename_component(sdl_name "${SDL3_LIBRARY}" NAME)
file(COPY_FILE "${SDL3_LIBRARY}" "${app}/Contents/Frameworks/${sdl_name}")

# Replace the build tree's search paths with the bundle's Frameworks folder.
execute_process(COMMAND "${otool}" -l "${app}/Contents/MacOS/${executable}"
        OUTPUT_VARIABLE load_commands COMMAND_ERROR_IS_FATAL ANY)
string(REGEX MATCHALL "cmd LC_RPATH\n[^\n]*\n *path [^\n]* \\(offset" rpath_commands "${load_commands}")
foreach (command IN LISTS rpath_commands)
    string(REGEX REPLACE ".* path (.*) \\(offset$" "\\1" rpath "${command}")
    execute_process(COMMAND "${install_name_tool}" -delete_rpath "${rpath}" "${app}/Contents/MacOS/${executable}"
            COMMAND_ERROR_IS_FATAL ANY)
endforeach ()
execute_process(COMMAND "${install_name_tool}" -add_rpath "@executable_path/../Frameworks"
        "${app}/Contents/MacOS/${executable}" COMMAND_ERROR_IS_FATAL ANY)

ballance_build_icns("${ICON_SOURCE}" "${app}/Contents/Resources/Ballance.icns" "${work}")
set(BALLANCE_APP_NAME "${app_name}")
set(BALLANCE_APP_DISPLAY_NAME "${app_name}")
set(BALLANCE_APP_EXECUTABLE "${executable}")
set(BALLANCE_APP_ICON_NAME "Ballance")
set(BALLANCE_APP_BUNDLE_IDENTIFIER "${APP_BUNDLE_IDENTIFIER}")
set(BALLANCE_APP_SHORT_VERSION "${APP_SHORT_VERSION}")
set(BALLANCE_APP_VERSION "${APP_VERSION}")
set(BALLANCE_APP_MIN_MACOS_VERSION "${APP_MIN_MACOS_VERSION}")
set(BALLANCE_APP_COPYRIGHT "Unofficial Ballance runtime")
configure_file("${CMAKE_CURRENT_LIST_DIR}/macos/Info.plist.in" "${app}/Contents/Info.plist" @ONLY)
file(WRITE "${app}/Contents/PkgInfo" "APPL????")

if (NOT SIGN_IDENTITY STREQUAL "" AND NOT SIGN_IDENTITY STREQUAL "NONE")
    foreach (target IN ITEMS "${app}/Contents/Frameworks/${sdl_name}" "${app}/Contents/MacOS/${executable}" "${app}")
        execute_process(COMMAND "${codesign}" --force --sign "${SIGN_IDENTITY}" "${target}"
                COMMAND_ERROR_IS_FATAL ANY)
    endforeach ()
    execute_process(COMMAND "${codesign}" --verify --deep --strict "${app}" COMMAND_ERROR_IS_FATAL ANY)
endif ()

execute_process(COMMAND "${app}/Contents/MacOS/${executable}" --check
        RESULT_VARIABLE result OUTPUT_QUIET ERROR_VARIABLE check_error TIMEOUT 15)
if (NOT result EQUAL 0)
    message(FATAL_ERROR "Ballance Installer does not start: ${check_error}")
endif ()

file(REMOVE_RECURSE "${APP_OUTPUT}")
file(RENAME "${app}" "${APP_OUTPUT}")
file(REMOVE_RECURSE "${work}")
message(STATUS "[MacOSApp] Created bundle: ${APP_OUTPUT}")
