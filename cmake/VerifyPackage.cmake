# Verifies a release package folder, a .zip/.tar.gz archive of one, or a
# macOS disk image.
#
#   cmake (-DPACKAGE_ROOT=<folder> [-DREQUIRE_README=ON|OFF]
#          | -DARCHIVE_PATH=<archive> [-DEXTRACT_ROOT=<dir>]
#          | -DDISK_IMAGE=<image.dmg>)
#         -DBALLANCE_COMPONENT_MANIFEST=<build>/RuntimeComponents.cmake
#         [-DBALLANCE_BUILD_STATIC=ON] [-DCHECK_SDL3_RUNTIME=ON|OFF]
#         -P VerifyPackage.cmake
#
# An archive must unpack into exactly one folder named after the archive. The
# folder must pass the stage layout check, carry README.txt, LICENSE.txt and
# VERSION.txt, and contain no game assets or Finder metadata.
#
# A disk image must hold exactly Ballance.app and Ballance Installer.app. The
# game app must pass the bundle check and start; the installer must start.
cmake_minimum_required(VERSION 3.25)

if (NOT DEFINED BALLANCE_BUILD_STATIC)
    set(BALLANCE_BUILD_STATIC OFF)
endif ()
if (NOT DEFINED CHECK_SDL3_RUNTIME)
    set(CHECK_SDL3_RUNTIME ON)
endif ()
if (NOT DEFINED REQUIRE_README)
    set(REQUIRE_README ON)
endif ()

if (DEFINED DISK_IMAGE AND NOT DISK_IMAGE STREQUAL "")
    get_filename_component(DISK_IMAGE "${DISK_IMAGE}" ABSOLUTE)
    find_program(hdiutil hdiutil REQUIRED)
    # hdiutil refuses mount points on some volumes, such as RAM disks.
    execute_process(COMMAND mktemp -d -t ballance-dmg OUTPUT_VARIABLE mount
            OUTPUT_STRIP_TRAILING_WHITESPACE COMMAND_ERROR_IS_FATAL ANY)
    execute_process(COMMAND "${hdiutil}" attach -readonly -nobrowse -noautoopen -mountpoint "${mount}" "${DISK_IMAGE}"
            OUTPUT_QUIET RESULT_VARIABLE result)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "Failed to mount ${DISK_IMAGE}")
    endif ()
    file(GLOB entries LIST_DIRECTORIES TRUE RELATIVE "${mount}" "${mount}/*")
    set(failure "")
    list(SORT entries)
    if (NOT entries STREQUAL "Ballance Installer.app;Ballance.app")
        set(failure "The disk image must hold only Ballance.app and Ballance Installer.app, found: ${entries}")
    endif ()
    if (failure STREQUAL "")
        set(game "${mount}/Ballance.app")
        execute_process(COMMAND "${CMAKE_COMMAND}" "-DAPP_BUNDLE=${game}"
                "-DBALLANCE_COMPONENT_MANIFEST=${BALLANCE_COMPONENT_MANIFEST}"
                "-DBALLANCE_BUILD_STATIC=${BALLANCE_BUILD_STATIC}"
                "-DCHECK_SDL3_RUNTIME=${CHECK_SDL3_RUNTIME}" -DCHECK_ASSETS=OFF -DCHECK_LAUNCH=ON
                -P "${CMAKE_CURRENT_LIST_DIR}/VerifyMacOSAppBundle.cmake"
                RESULT_VARIABLE result)
        if (NOT result EQUAL 0)
            set(failure "Ballance.app failed verification")
        endif ()
    endif ()
    if (failure STREQUAL "")
        foreach (file IN ITEMS LICENSE.txt VERSION.txt Licenses)
            if (NOT EXISTS "${game}/Contents/Resources/${file}")
                set(failure "Ballance.app is missing Contents/Resources/${file}")
            endif ()
        endforeach ()
        foreach (asset IN ITEMS "3D Entities" Sounds Text Textures base.cmo Database.tdb README.txt)
            if (EXISTS "${game}/Contents/Resources/${asset}")
                set(failure "Ballance.app must not contain ${asset}")
            endif ()
        endforeach ()
    endif ()
    if (failure STREQUAL "")
        set(installer "${mount}/Ballance Installer.app")
        execute_process(COMMAND codesign --verify --deep --strict "${installer}" RESULT_VARIABLE result)
        execute_process(COMMAND "${installer}/Contents/MacOS/Installer" --check
                WORKING_DIRECTORY "/" RESULT_VARIABLE check OUTPUT_VARIABLE output TIMEOUT 15)
        if (NOT result EQUAL 0 OR NOT check EQUAL 0 OR NOT output MATCHES "^Ballance Installer")
            set(failure "Ballance Installer.app failed verification")
        endif ()
    endif ()
    execute_process(COMMAND "${hdiutil}" detach "${mount}" OUTPUT_QUIET)
    execute_process(COMMAND rmdir "${mount}")
    if (NOT failure STREQUAL "")
        message(FATAL_ERROR "${failure}")
    endif ()
    message(STATUS "[Package] Disk image verification complete")
    return()
endif ()

if (DEFINED ARCHIVE_PATH AND NOT ARCHIVE_PATH STREQUAL "")
    get_filename_component(ARCHIVE_PATH "${ARCHIVE_PATH}" ABSOLUTE)
    if (NOT EXISTS "${ARCHIVE_PATH}")
        message(FATAL_ERROR "Archive not found: ${ARCHIVE_PATH}")
    endif ()
    get_filename_component(archive_name "${ARCHIVE_PATH}" NAME)
    if (NOT archive_name MATCHES "^(.+)\\.(zip|tar\\.gz)$")
        message(FATAL_ERROR "Unsupported package archive: ${archive_name}")
    endif ()
    set(expected_folder "${CMAKE_MATCH_1}")
    if (NOT DEFINED EXTRACT_ROOT OR EXTRACT_ROOT STREQUAL "")
        set(EXTRACT_ROOT "${CMAKE_CURRENT_BINARY_DIR}/package-check")
    endif ()
    get_filename_component(EXTRACT_ROOT "${EXTRACT_ROOT}" ABSOLUTE)
    file(REMOVE_RECURSE "${EXTRACT_ROOT}")
    file(MAKE_DIRECTORY "${EXTRACT_ROOT}")
    execute_process(COMMAND "${CMAKE_COMMAND}" -E tar xf "${ARCHIVE_PATH}"
            WORKING_DIRECTORY "${EXTRACT_ROOT}" RESULT_VARIABLE result)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "Failed to extract archive: ${ARCHIVE_PATH}")
    endif ()
    file(GLOB top_level LIST_DIRECTORIES TRUE RELATIVE "${EXTRACT_ROOT}" "${EXTRACT_ROOT}/*" "${EXTRACT_ROOT}/.*")
    if (NOT top_level STREQUAL expected_folder OR NOT IS_DIRECTORY "${EXTRACT_ROOT}/${expected_folder}")
        message(FATAL_ERROR "Archive must contain only the folder ${expected_folder}, found: ${top_level}")
    endif ()
    set(PACKAGE_ROOT "${EXTRACT_ROOT}/${expected_folder}")
endif ()

if (NOT DEFINED PACKAGE_ROOT OR NOT IS_DIRECTORY "${PACKAGE_ROOT}")
    message(FATAL_ERROR "PACKAGE_ROOT or ARCHIVE_PATH must name a release package")
endif ()
message(STATUS "[Package] Verifying ${PACKAGE_ROOT}")

execute_process(COMMAND "${CMAKE_COMMAND}" "-DSTAGE_ROOT=${PACKAGE_ROOT}"
        "-DBALLANCE_COMPONENT_MANIFEST=${BALLANCE_COMPONENT_MANIFEST}"
        "-DBALLANCE_BUILD_STATIC=${BALLANCE_BUILD_STATIC}"
        "-DCHECK_SDL3_RUNTIME=${CHECK_SDL3_RUNTIME}" -DCHECK_ASSETS=OFF -DCHECK_ENGINE_MANIFEST=OFF
        -P "${CMAKE_CURRENT_LIST_DIR}/VerifyStage.cmake"
        RESULT_VARIABLE result)
if (NOT result EQUAL 0)
    message(FATAL_ERROR "Package runtime layout is invalid: ${PACKAGE_ROOT}")
endif ()

set(required_files LICENSE.txt VERSION.txt)
if (REQUIRE_README)
    list(PREPEND required_files README.txt)
endif ()
foreach (file IN LISTS required_files)
    if (NOT EXISTS "${PACKAGE_ROOT}/${file}")
        message(FATAL_ERROR "Package is missing ${file}")
    endif ()
endforeach ()
file(READ "${PACKAGE_ROOT}/VERSION.txt" version_text)
if (NOT version_text MATCHES "^Ballance [0-9]+\\.[0-9]+\\.[0-9]+\n" OR NOT version_text MATCHES "\nEngine: NeMo2 ")
    message(FATAL_ERROR "Package VERSION.txt does not identify the build")
endif ()
foreach (asset IN ITEMS "3D Entities" Sounds Text Textures base.cmo Database.tdb)
    if (EXISTS "${PACKAGE_ROOT}/${asset}")
        message(FATAL_ERROR "Package must not contain game assets: ${asset}")
    endif ()
endforeach ()
file(GLOB_RECURSE finder_files LIST_DIRECTORIES FALSE "${PACKAGE_ROOT}/.DS_Store")
if (finder_files)
    message(FATAL_ERROR "Package contains Finder metadata: ${finder_files}")
endif ()
message(STATUS "[Package] Verification complete")
