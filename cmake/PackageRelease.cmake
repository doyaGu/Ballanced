# Turns the staged runtime into a release package in DIST_DIR.
#
#   cmake -DSTAGE_ROOT=<stage> -DWORK_DIR=<build>/package -DDIST_DIR=<dist>
#         -DSOURCE_DIR=<source> -DVERSION=<x.y.z> -DPLATFORM=<os-arch>
#         -DVARIANT=static|modular -DFORMAT=zip|tar.gz|dmg
#         -DBALLANCE_COMPONENT_MANIFEST=<build>/RuntimeComponents.cmake
#         [-DHOMEPAGE=<url>] [-DCHECK_SDL3_RUNTIME=ON|OFF] [-DREQUIRE_SETUP=ON]
#         [-DAPP_BUNDLE_IDENTIFIER=<id>] [-DAPP_VERSION=<x.y.z.w>]
#         [-DAPP_MIN_MACOS_VERSION=13.0] [-DICON_SOURCE=<icon>]
#         [-DSIGN_IDENTITY=-|NONE|<identity>] -P PackageRelease.cmake
#
# A zip or tar.gz package is one folder, Ballance-<version>-<platform>-<variant>,
# holding the runtime, README.txt, LICENSE.txt and VERSION.txt. Players run
# Bin/Installer to copy the original game's data next to Bin.
#
# A dmg holds exactly Ballance.app and Ballance Installer.app. The game app
# carries the runtime, LICENSE.txt and VERSION.txt; the installer copies the
# player's original game data to ~/Library/Application Support/Ballance/Game.
# WORK_DIR/<name> keeps the volume's folder, which release signing works on
# before it rebuilds the disk image and the setup.
#
# The modular variant, which mods need, also yields
# Ballance-<version>-<platform>-setup, which installs the package and copies the
# original game's data:
#   .exe  Windows: a per-user setup that NSIS builds from the package folder;
#         without NSIS it is skipped, unless REQUIRE_SETUP is ON.
#   .pkg  macOS: installs both apps into /Applications (CreateMacOSSetup.cmake).
#   .run  Linux: a self-extracting shell script that installs for the current
#         user into ~/.local/share/Ballance.
#
# Game assets that a local build staged are left out of every package.
cmake_minimum_required(VERSION 3.25)

foreach (required IN ITEMS STAGE_ROOT WORK_DIR DIST_DIR SOURCE_DIR VERSION PLATFORM VARIANT FORMAT
        BALLANCE_COMPONENT_MANIFEST)
    if (NOT DEFINED ${required} OR "${${required}}" STREQUAL "")
        message(FATAL_ERROR "${required} is required")
    endif ()
endforeach ()
if (NOT VARIANT MATCHES "^(static|modular)$")
    message(FATAL_ERROR "VARIANT must be static or modular: ${VARIANT}")
endif ()
if (NOT FORMAT MATCHES "^(zip|tar\\.gz|dmg)$")
    message(FATAL_ERROR "FORMAT must be zip, tar.gz or dmg: ${FORMAT}")
endif ()
if (NOT PLATFORM MATCHES "^[a-z0-9]+-[a-z0-9_]+$")
    message(FATAL_ERROR "PLATFORM must look like windows-x64: ${PLATFORM}")
endif ()
if (NOT IS_DIRECTORY "${STAGE_ROOT}")
    message(FATAL_ERROR "Stage root not found: ${STAGE_ROOT}")
endif ()
if (NOT DEFINED HOMEPAGE OR HOMEPAGE STREQUAL "")
    set(HOMEPAGE "https://github.com/doyaGu/Ballanced")
endif ()
if (NOT DEFINED CHECK_SDL3_RUNTIME)
    set(CHECK_SDL3_RUNTIME ON)
endif ()
if (FORMAT STREQUAL "dmg" AND NOT DEFINED SIGN_IDENTITY)
    set(SIGN_IDENTITY "-")
endif ()
foreach (path_var IN ITEMS STAGE_ROOT WORK_DIR DIST_DIR SOURCE_DIR)
    get_filename_component(${path_var} "${${path_var}}" ABSOLUTE)
endforeach ()

set(name "Ballance-${VERSION}-${PLATFORM}-${VARIANT}")
if (FORMAT STREQUAL "dmg")
    # The runtime folder becomes the app's Resources; the volume folder holds the apps.
    set(package "${WORK_DIR}/runtime")
    set(volume "${WORK_DIR}/${name}")
else ()
    set(package "${WORK_DIR}/${name}")
endif ()
set(archive "${DIST_DIR}/${name}.${FORMAT}")
set(asset_items "3D Entities" Sounds Text Textures base.cmo Database.tdb)
message(STATUS "[Package] ${name}.${FORMAT}")

file(REMOVE_RECURSE "${WORK_DIR}")
file(MAKE_DIRECTORY "${package}")
file(COPY "${STAGE_ROOT}/" DESTINATION "${package}"
        PATTERN ".DS_Store" EXCLUDE)
foreach (item IN LISTS asset_items)
    if (EXISTS "${package}/${item}")
        message(STATUS "[Package] Leaving out staged game asset: ${item}")
        file(REMOVE_RECURSE "${package}/${item}")
    endif ()
endforeach ()

# README.txt, which the disk image leaves out: its two apps explain themselves.
if (FORMAT STREQUAL "dmg")
    set(readme OFF)
elseif (PLATFORM MATCHES "^windows-")
    set(PLAYER_COMMAND_EN "double-click Bin\\Player.exe")
    set(PLAYER_COMMAND_ZH "双击 Bin\\Player.exe")
    set(INSTALLER_COMMAND_EN "double-click Bin\\Installer.exe")
    set(INSTALLER_COMMAND_ZH "双击 Bin\\Installer.exe")
    set(STEP_UNPACK_EN "Unpack this archive anywhere you like, for example to your Desktop.")
    set(STEP_UNPACK_ZH "把压缩包解压到任意位置，例如桌面。")
    set(PLATFORM_NOTES_EN "")
    set(PLATFORM_NOTES_ZH "")
else ()
    set(PLAYER_COMMAND_EN "run ./Bin/Player from this folder")
    set(PLAYER_COMMAND_ZH "在本文件夹运行 ./Bin/Player")
    set(INSTALLER_COMMAND_EN "run ./Bin/Installer from this folder")
    set(INSTALLER_COMMAND_ZH "在本文件夹运行 ./Bin/Installer")
    set(STEP_UNPACK_EN "Unpack this archive anywhere you like:
       tar -xzf ${name}.tar.gz")
    set(STEP_UNPACK_ZH "把压缩包解压到任意位置：
       tar -xzf ${name}.tar.gz")
    set(PLATFORM_NOTES_EN "
   The player needs Vulkan or desktop OpenGL 3.3 Core. If the installer
   cannot open a folder dialog, give it the folder instead:
       ./Bin/Installer /path/to/Ballance
")
    set(PLATFORM_NOTES_ZH "
   运行需要支持 Vulkan 或桌面 OpenGL 3.3 Core 的显卡驱动。如果安装程序打不开选择文件夹的窗口，
   可以直接把文件夹作为参数传给它：
       ./Bin/Installer /path/to/Ballance
")
endif ()
# Only the modular variant ships the engine module folders.
if (VARIANT STREQUAL "modular")
    set(PACKAGE_LAYOUT "        3D Entities/  BuildingBlocks/  Bin/  Fonts/  Licenses/  Managers/
        Plugins/  RenderEngines/  Sounds/  Text/  Textures/")
else ()
    set(PACKAGE_LAYOUT "        3D Entities/  Bin/  Fonts/  Licenses/  Sounds/  Text/  Textures/")
endif ()
if (NOT DEFINED readme)
    set(BALLANCE_VERSION "${VERSION}")
    set(PACKAGE_PLATFORM "${PLATFORM}")
    set(PACKAGE_VARIANT "${VARIANT}")
    set(PACKAGE_NAME "${name}")
    set(PROJECT_HOMEPAGE "${HOMEPAGE}")
    configure_file("${CMAKE_CURRENT_LIST_DIR}/package/README.txt.in" "${package}/README.txt" @ONLY)
    if (PLATFORM MATCHES "^windows-")
        # Notepad and other Windows editors expect CRLF line endings.
        file(READ "${package}/README.txt" readme)
        string(REPLACE "\n" "\r\n" readme "${readme}")
        file(WRITE "${package}/README.txt" "${readme}")
    endif ()
endif ()

# LICENSE.txt
file(COPY_FILE "${SOURCE_DIR}/LICENSE" "${package}/LICENSE.txt")

# VERSION.txt
function(_git_revision directory out_revision out_modified)
    set(${out_revision} "unknown" PARENT_SCOPE)
    set(${out_modified} "" PARENT_SCOPE)
    find_package(Git QUIET)
    if (NOT GIT_EXECUTABLE)
        return()
    endif ()
    execute_process(COMMAND "${GIT_EXECUTABLE}" -C "${directory}" rev-parse HEAD
            RESULT_VARIABLE result OUTPUT_VARIABLE revision ERROR_QUIET OUTPUT_STRIP_TRAILING_WHITESPACE)
    if (NOT result EQUAL 0)
        return()
    endif ()
    execute_process(COMMAND "${GIT_EXECUTABLE}" -C "${directory}" status --porcelain --untracked-files=no
            OUTPUT_VARIABLE status ERROR_QUIET)
    set(${out_revision} "${revision}" PARENT_SCOPE)
    if (NOT status STREQUAL "")
        set(${out_modified} " (modified)" PARENT_SCOPE)
    endif ()
endfunction()

_git_revision("${SOURCE_DIR}" source_revision source_modified)
_git_revision("${SOURCE_DIR}/Source/Player" player_revision player_modified)
# string(TIMESTAMP) follows SOURCE_DATE_EPOCH for reproducible packages.
string(TIMESTAMP built "%Y-%m-%d %H:%M UTC" UTC)
set(version_text "Ballance ${VERSION}
Platform: ${PLATFORM}
Variant: ${VARIANT}
Built: ${built}
Source: ${HOMEPAGE}/tree/${source_revision}${source_modified}
Player: ${player_revision}${player_modified}
")
set(engine_manifest "${package}/Bin/NeMo2-manifest.json")
if (EXISTS "${engine_manifest}")
    file(READ "${engine_manifest}" engine)
    string(JSON engine_version GET "${engine}" version)
    string(APPEND version_text "Engine: NeMo2 ${engine_version}\n")
    string(JSON component_count LENGTH "${engine}" components)
    math(EXPR last "${component_count} - 1")
    foreach (index RANGE ${last})
        string(JSON component MEMBER "${engine}" components ${index})
        string(JSON revision GET "${engine}" components "${component}" revision)
        string(JSON modified GET "${engine}" components "${component}" modified)
        set(suffix "")
        if (modified)
            set(suffix " (modified)")
        endif ()
        string(APPEND version_text "  ${component}: ${revision}${suffix}\n")
    endforeach ()
else ()
    message(FATAL_ERROR "Staged runtime has no engine manifest: ${engine_manifest}")
endif ()
file(WRITE "${package}/VERSION.txt" "${version_text}")
# VERSION.txt now carries what players and bug reports need from the manifest.
file(REMOVE "${engine_manifest}")

set(static OFF)
if (VARIANT STREQUAL "static")
    set(static ON)
endif ()
set(verify_args "-DBALLANCE_COMPONENT_MANIFEST=${BALLANCE_COMPONENT_MANIFEST}"
        "-DBALLANCE_BUILD_STATIC=${static}" "-DCHECK_SDL3_RUNTIME=${CHECK_SDL3_RUNTIME}")
if (FORMAT STREQUAL "dmg")
    list(APPEND verify_args -DREQUIRE_README=OFF)
endif ()
execute_process(COMMAND "${CMAKE_COMMAND}" "-DPACKAGE_ROOT=${package}" ${verify_args}
        -P "${CMAKE_CURRENT_LIST_DIR}/VerifyPackage.cmake"
        RESULT_VARIABLE result)
if (NOT result EQUAL 0)
    message(FATAL_ERROR "Package folder failed verification: ${package}")
endif ()

file(MAKE_DIRECTORY "${DIST_DIR}")
file(REMOVE "${archive}")
if (FORMAT STREQUAL "dmg")
    find_program(hdiutil hdiutil REQUIRED)
    set(app_args "-DAPP_SHORT_VERSION=${VERSION}" "-DSIGN_IDENTITY=${SIGN_IDENTITY}")
    foreach (option IN ITEMS APP_VERSION APP_MIN_MACOS_VERSION ICON_SOURCE)
        if (DEFINED ${option} AND NOT "${${option}}" STREQUAL "")
            list(APPEND app_args "-D${option}=${${option}}")
        endif ()
    endforeach ()
    set(game_id_arg)
    set(installer_id_arg)
    if (DEFINED APP_BUNDLE_IDENTIFIER AND NOT APP_BUNDLE_IDENTIFIER STREQUAL "")
        set(game_id_arg "-DAPP_BUNDLE_IDENTIFIER=${APP_BUNDLE_IDENTIFIER}")
        set(installer_id_arg "-DAPP_BUNDLE_IDENTIFIER=${APP_BUNDLE_IDENTIFIER}.installer")
    endif ()
    file(MAKE_DIRECTORY "${volume}")
    # The installer becomes an app of its own; Ballance.app leaves it out.
    execute_process(COMMAND "${CMAKE_COMMAND}" "-DINSTALLER_EXECUTABLE=${package}/Bin/Installer"
            "-DSDL3_LIBRARY=${package}/Bin/libSDL3.0.dylib"
            "-DAPP_OUTPUT=${volume}/Ballance Installer.app" ${app_args} ${installer_id_arg}
            -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSInstaller.cmake"
            COMMAND_ERROR_IS_FATAL ANY)
    execute_process(COMMAND "${CMAKE_COMMAND}" "-DSTAGE_ROOT=${package}"
            "-DAPP_OUTPUT=${volume}/Ballance.app" ${app_args} ${game_id_arg}
            -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSAppBundle.cmake"
            COMMAND_ERROR_IS_FATAL ANY)
    file(REMOVE_RECURSE "${package}")
    execute_process(COMMAND "${hdiutil}" create -ov -volname Ballance -srcfolder "${volume}"
            -fs HFS+ -format UDZO "${archive}"
            OUTPUT_QUIET COMMAND_ERROR_IS_FATAL ANY)
    execute_process(COMMAND "${CMAKE_COMMAND}" "-DDISK_IMAGE=${archive}" ${verify_args}
            -P "${CMAKE_CURRENT_LIST_DIR}/VerifyPackage.cmake"
            RESULT_VARIABLE result)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "Disk image failed verification: ${archive}")
    endif ()
else ()
    if (FORMAT STREQUAL "zip")
        set(tar_args cf "${archive}" --format=zip)
    else ()
        set(tar_args czf "${archive}")
    endif ()
    execute_process(COMMAND "${CMAKE_COMMAND}" -E tar ${tar_args} "${name}"
            WORKING_DIRECTORY "${WORK_DIR}" COMMAND_ERROR_IS_FATAL ANY)
    execute_process(COMMAND "${CMAKE_COMMAND}" "-DARCHIVE_PATH=${archive}"
            "-DEXTRACT_ROOT=${WORK_DIR}/.verify" ${verify_args}
            -P "${CMAKE_CURRENT_LIST_DIR}/VerifyPackage.cmake"
            RESULT_VARIABLE result)
    file(REMOVE_RECURSE "${WORK_DIR}/.verify")
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "Package archive failed verification: ${archive}")
    endif ()
endif ()
message(STATUS "[Package] Wrote ${archive}")

# The modular variant's setup, described at the top.
if (NOT VARIANT STREQUAL "modular")
    return()
endif ()
set(setup_base "Ballance-${VERSION}-${PLATFORM}-setup")

# Copies the package into the payload of the Windows and Linux setups, without
# README.txt: a setup explains itself.
function(copy_setup_payload package payload)
    file(REMOVE_RECURSE "${payload}")
    file(COPY "${package}/" DESTINATION "${payload}")
    file(REMOVE "${payload}/README.txt")
endfunction()

# Writes the installed-files.txt of the Windows and Linux setups: every file
# of the payload except Bin/Player.ini, the player's settings, which a setup
# installs only once, then every folder, deepest first and ending in the
# separator. Updates and uninstalling remove exactly these, so the settings and
# the files that players add, such as mods, stay.
function(write_installed_files root output separator)
    file(GLOB_RECURSE entries LIST_DIRECTORIES true RELATIVE "${root}" "${root}/*")
    set(files)
    set(folders)
    foreach (entry IN LISTS entries)
        if (IS_DIRECTORY "${root}/${entry}" AND NOT IS_SYMLINK "${root}/${entry}")
            list(APPEND folders "${entry}/")
        elseif (NOT entry MATCHES "^(Bin/Player\\.ini|installed-files\\.txt)$")
            list(APPEND files "${entry}")
        endif ()
    endforeach ()
    list(SORT files)
    list(SORT folders)
    list(REVERSE folders)
    list(JOIN files "\n" text)
    list(JOIN folders "\n" folder_text)
    string(APPEND text "\n${folder_text}\n")
    string(REPLACE "/" "${separator}" text "${text}")
    file(WRITE "${output}" "${text}")
endfunction()

if (PLATFORM MATCHES "^windows-(.+)$")
    set(setup_arch "${CMAKE_MATCH_1}")
    set(setup "${DIST_DIR}/${setup_base}.exe")
    set(program_files_x86 "ProgramFiles(x86)")
    find_program(makensis makensis
            PATHS "$ENV{${program_files_x86}}/NSIS" "$ENV{ProgramFiles}/NSIS" NO_CACHE)
    if (NOT makensis)
        if (REQUIRE_SETUP)
            message(FATAL_ERROR "NSIS (makensis) is required to build ${setup}")
        endif ()
        message(WARNING "[Package] NSIS (makensis) not found: skipping ${setup}")
        return()
    endif ()
    file(REMOVE "${setup}")
    # makensis outside Windows aborts without a UTF-8 locale.
    set(nsis_env)
    if (NOT CMAKE_HOST_WIN32)
        set(nsis_env "${CMAKE_COMMAND}" -E env LC_ALL=C.UTF-8)
    endif ()
    set(setup_work "${WORK_DIR}/setup")
    copy_setup_payload("${package}" "${setup_work}/payload")
    write_installed_files("${setup_work}/payload" "${setup_work}/payload/installed-files.txt" "\\")
    # The setup installs Bin/Player.ini on its own, only once.
    file(RENAME "${setup_work}/payload/Bin/Player.ini" "${setup_work}/Player.ini")
    set(setup_settings "${setup_work}/Player.ini")
    cmake_path(NATIVE_PATH setup_settings native_setup_settings)
    execute_process(COMMAND ${nsis_env} "${makensis}" -V2 -INPUTCHARSET UTF8
            "-DVERSION=${VERSION}" "-DARCH=${setup_arch}" "-DPAYLOAD_DIR=${setup_work}/payload"
            "-DSETTINGS=${native_setup_settings}" "-DOUTFILE=${setup}" "-DICON=${SOURCE_DIR}/Source/Player/src/Player.ico"
            "-DHOMEPAGE=${HOMEPAGE}"
            "${CMAKE_CURRENT_LIST_DIR}/package/BallanceSetup.nsi"
            RESULT_VARIABLE result)
    file(REMOVE_RECURSE "${setup_work}")
    if (NOT result EQUAL 0 OR NOT EXISTS "${setup}")
        message(FATAL_ERROR "NSIS failed to build ${setup}")
    endif ()
elseif (FORMAT STREQUAL "dmg")
    set(setup "${DIST_DIR}/${setup_base}.pkg")
    execute_process(COMMAND "${CMAKE_COMMAND}" "-DAPPS_DIR=${volume}" "-DOUTPUT=${setup}"
            -P "${CMAKE_CURRENT_LIST_DIR}/CreateMacOSSetup.cmake"
            COMMAND_ERROR_IS_FATAL ANY)
elseif (PLATFORM MATCHES "^linux-(.+)$")
    # ARCH, MACHINES (uname -m values) and SETUP_NAME fill in BallanceSetup.sh.in.
    set(ARCH "${CMAKE_MATCH_1}")
    if (ARCH STREQUAL "x64")
        set(MACHINES "x86_64|amd64")
    elseif (ARCH STREQUAL "arm64")
        set(MACHINES "aarch64|arm64")
    else ()
        message(FATAL_ERROR "No Linux setup for ${PLATFORM}")
    endif ()
    set(SETUP_NAME "${setup_base}.run")
    set(setup "${DIST_DIR}/${SETUP_NAME}")
    set(setup_work "${WORK_DIR}/setup")
    set(executable OWNER_READ OWNER_WRITE OWNER_EXECUTE GROUP_READ GROUP_EXECUTE WORLD_READ WORLD_EXECUTE)
    # The payload also holds the menu icon, uninstall.sh and the list of the
    # files it installs.
    file(REMOVE_RECURSE "${setup_work}")
    copy_setup_payload("${package}" "${setup_work}/payload")
    file(COPY_FILE "${CMAKE_CURRENT_LIST_DIR}/package/Ballance.png" "${setup_work}/payload/Ballance.png")
    file(COPY_FILE "${CMAKE_CURRENT_LIST_DIR}/package/BallanceUninstall.sh" "${setup_work}/payload/uninstall.sh")
    file(CHMOD "${setup_work}/payload/uninstall.sh" PERMISSIONS ${executable})
    write_installed_files("${setup_work}/payload" "${setup_work}/payload/installed-files.txt" "/")
    execute_process(COMMAND "${CMAKE_COMMAND}" -E tar czf "${setup_work}/payload.tar.gz" .
            WORKING_DIRECTORY "${setup_work}/payload" COMMAND_ERROR_IS_FATAL ANY)
    # The script ends with its payload marker line; the archive follows it.
    configure_file("${CMAKE_CURRENT_LIST_DIR}/package/BallanceSetup.sh.in" "${setup_work}/setup.sh" @ONLY)
    execute_process(COMMAND "${CMAKE_COMMAND}" -E cat "${setup_work}/setup.sh" "${setup_work}/payload.tar.gz"
            OUTPUT_FILE "${setup}" COMMAND_ERROR_IS_FATAL ANY)
    file(CHMOD "${setup}" PERMISSIONS ${executable})
    file(REMOVE_RECURSE "${setup_work}")
else ()
    return()
endif ()
message(STATUS "[Package] Wrote ${setup}")
