# Creates Ballance-<version>-macos-<arch>-setup.pkg from the disk image folder,
# which holds exactly Ballance.app and Ballance Installer.app. The macOS
# Installer puts both into /Applications, then opens Ballance Installer for the
# player at the screen unless their game data is installed already.
#
#   cmake -DAPPS_DIR=<folder with the two apps> -DOUTPUT=<setup.pkg>
#         [-DSIGN_IDENTITY=<Developer ID Installer identity> [-DKEYCHAIN=<keychain>]]
#         -P CreateMacOSSetup.cmake
#
# Version, identifier, minimum macOS version and architecture come from
# Ballance.app, so release signing can rebuild the package from signed apps.
cmake_minimum_required(VERSION 3.25)

foreach (required IN ITEMS APPS_DIR OUTPUT)
    if (NOT DEFINED ${required} OR "${${required}}" STREQUAL "")
        message(FATAL_ERROR "${required} is required")
    endif ()
endforeach ()
set(apps "Ballance.app" "Ballance Installer.app")
foreach (app IN LISTS apps)
    if (NOT IS_DIRECTORY "${APPS_DIR}/${app}")
        message(FATAL_ERROR "${app} not found in ${APPS_DIR}")
    endif ()
endforeach ()
find_program(plutil plutil REQUIRED)
find_program(lipo lipo REQUIRED)
find_program(pkgbuild pkgbuild REQUIRED)
find_program(productbuild productbuild REQUIRED)

set(game "${APPS_DIR}/Ballance.app/Contents")
function(read_game_info key variable)
    execute_process(COMMAND "${plutil}" -extract "${key}" raw -o - "${game}/Info.plist"
            OUTPUT_VARIABLE value OUTPUT_STRIP_TRAILING_WHITESPACE COMMAND_ERROR_IS_FATAL ANY)
    set(${variable} "${value}" PARENT_SCOPE)
endfunction()
read_game_info(CFBundleShortVersionString VERSION)
read_game_info(CFBundleIdentifier game_identifier)
read_game_info(LSMinimumSystemVersion MIN_MACOS_VERSION)
set(IDENTIFIER "${game_identifier}.pkg")
execute_process(COMMAND "${lipo}" -archs "${game}/MacOS/Player"
        OUTPUT_VARIABLE architectures OUTPUT_STRIP_TRAILING_WHITESPACE COMMAND_ERROR_IS_FATAL ANY)
string(REPLACE " " "," HOST_ARCHITECTURES "${architectures}")

set(source "${CMAKE_CURRENT_LIST_DIR}/package/macos-setup")
set(work "${OUTPUT}.work")
file(REMOVE_RECURSE "${work}")
file(REMOVE "${OUTPUT}")

file(COPY "${source}/postinstall" DESTINATION "${work}/scripts" FILE_PERMISSIONS
        OWNER_READ OWNER_WRITE OWNER_EXECUTE GROUP_READ GROUP_EXECUTE WORLD_READ WORLD_EXECUTE)
file(COPY "${source}/Welcome.txt" "${source}/Conclusion.txt" DESTINATION "${work}/resources")
file(COPY_FILE "${game}/Resources/LICENSE.txt" "${work}/resources/License.txt")
configure_file("${source}/Distribution.xml.in" "${work}/Distribution.xml" @ONLY)
file(MAKE_DIRECTORY "${work}/packages")

# Install each app where the package says, and update it there, even when a
# copy with the same identifier lives elsewhere.
set(components "")
foreach (app IN LISTS apps)
    string(APPEND components "    <dict>
        <key>BundleHasStrictIdentifier</key><true/>
        <key>BundleIsRelocatable</key><false/>
        <key>BundleIsVersionChecked</key><false/>
        <key>BundleOverwriteAction</key><string>upgrade</string>
        <key>RootRelativeBundlePath</key><string>${app}</string>
    </dict>
")
endforeach ()
file(WRITE "${work}/components.plist" "<?xml version=\"1.0\" encoding=\"UTF-8\"?>
<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">
<plist version=\"1.0\">
<array>
${components}</array>
</plist>
")

execute_process(COMMAND "${pkgbuild}" --quiet --root "${APPS_DIR}" --install-location /Applications
        --component-plist "${work}/components.plist" --scripts "${work}/scripts"
        --identifier "${IDENTIFIER}" --version "${VERSION}" "${work}/packages/ballance.pkg"
        COMMAND_ERROR_IS_FATAL ANY)
set(sign_args)
if (DEFINED SIGN_IDENTITY AND NOT SIGN_IDENTITY STREQUAL "")
    set(sign_args --sign "${SIGN_IDENTITY}" --timestamp)
    if (DEFINED KEYCHAIN AND NOT KEYCHAIN STREQUAL "")
        list(APPEND sign_args --keychain "${KEYCHAIN}")
    endif ()
endif ()
execute_process(COMMAND "${productbuild}" --quiet --distribution "${work}/Distribution.xml"
        --resources "${work}/resources" --package-path "${work}/packages" ${sign_args} "${OUTPUT}"
        COMMAND_ERROR_IS_FATAL ANY)
file(REMOVE_RECURSE "${work}")
