cmake_minimum_required(VERSION 3.25)

if (NOT IS_DIRECTORY "${TEST_SOURCE_DIR}/cmake" OR NOT IS_ABSOLUTE "${TEST_BINARY_DIR}")
    message(FATAL_ERROR "Set TEST_SOURCE_DIR to the Ballanced source and TEST_BINARY_DIR to an absolute build path")
endif ()

if (NOT TEST_SOURCE_DIR OR NOT TEST_BINARY_DIR)
    message(FATAL_ERROR "TEST_SOURCE_DIR and TEST_BINARY_DIR are required")
endif ()

set(fixture "${TEST_BINARY_DIR}/tests/asset-staging")
set(source "${fixture}/source")
set(build "${fixture}/build")
set(local_assets "${source}/assets")
set(explicit_assets "${fixture}/explicit assets & [override]")
file(REMOVE_RECURSE "${fixture}")

foreach (assets IN ITEMS "${local_assets}" "${explicit_assets}")
    file(MAKE_DIRECTORY "${assets}/Textures")
    file(WRITE "${assets}/base.cmo" "${assets}")
    file(WRITE "${assets}/Database.tdb" "${assets}")
    file(WRITE "${assets}/Textures/marker" "${assets}")
endforeach ()

# Exercise the real options and install rules without needing to build SDL or NeMo2.
file(MAKE_DIRECTORY "${fixture}/SDL3")
file(WRITE "${fixture}/SDL3/SDL3Config.cmake" "")
file(WRITE "${fixture}/SDL3/SDL3ConfigVersion.cmake"
     "set(PACKAGE_VERSION_COMPATIBLE TRUE)\n")
file(WRITE "${source}/CMakeLists.txt"
     "cmake_minimum_required(VERSION 3.25)\nproject(AssetStaging NONE)\n"
     "list(PREPEND CMAKE_MODULE_PATH \"${TEST_SOURCE_DIR}/cmake\")\n")
file(APPEND "${source}/CMakeLists.txt" [=[
include(BallanceCache)
include(BallanceOptions)
file(WRITE "${CMAKE_BINARY_DIR}/configured-assets-root" "$CACHE{BALLANCE_ASSETS_ROOT}")

set(manifest "${CMAKE_BINARY_DIR}/engine-components.cmake")
file(WRITE "${manifest}" "")
set_property(GLOBAL PROPERTY NEMO_RUNTIME_COMPONENT_MANIFEST "${manifest}")
include(BallanceStage)
]=])

set(configure "${CMAKE_COMMAND}" -S "${source}" -B "${build}"
    "-DSDL3_DIR=${fixture}/SDL3" -DCMAKE_BUILD_TYPE=Release)
if (TEST_GENERATOR)
    list(APPEND configure -G "${TEST_GENERATOR}")
endif ()
if (TEST_PLATFORM)
    list(APPEND configure -A "${TEST_PLATFORM}")
endif ()
if (TEST_TOOLSET)
    list(APPEND configure -T "${TEST_TOOLSET}")
endif ()

function(check_stage name expected_assets expected_cache)
    set(prefix "${fixture}/${name}")
    execute_process(COMMAND ${configure} ${ARGN}
        RESULT_VARIABLE result OUTPUT_VARIABLE output ERROR_VARIABLE error)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "${name}: configure failed: ${output}${error}")
    endif ()

    file(READ "${build}/configured-assets-root" cached)
    if (NOT cached STREQUAL expected_cache)
        message(FATAL_ERROR "${name}: asset path in cache is '${cached}', expected '${expected_cache}'")
    endif ()

    execute_process(COMMAND "${CMAKE_COMMAND}" --install "${build}" --config Release
        --prefix "${prefix}" --component Runtime
        RESULT_VARIABLE result OUTPUT_VARIABLE output ERROR_VARIABLE error)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "${name}: install failed: ${output}${error}")
    endif ()

    foreach (path IN ITEMS base.cmo Database.tdb Textures/marker)
        if (expected_assets)
            file(READ "${prefix}/${path}" payload)
            if (NOT payload STREQUAL expected_assets)
                message(FATAL_ERROR "${name}: ${path} came from '${payload}', expected '${expected_assets}'")
            endif ()
        elseif (EXISTS "${prefix}/${path}")
            message(FATAL_ERROR "${name}: installed unexpected asset ${path}")
        endif ()
    endforeach ()

    if (expected_assets)
        set(check_assets 1)
    else ()
        set(check_assets 0)
    endif ()
    execute_process(COMMAND "${CMAKE_CTEST_COMMAND}" --test-dir "${build}" -C Release
        --show-only=json-v1 -R "^(StageLayout|MacOSAppBundle)$"
        RESULT_VARIABLE result OUTPUT_VARIABLE tests ERROR_VARIABLE error)
    if (NOT result EQUAL 0)
        message(FATAL_ERROR "${name}: CTest listing failed: ${error}")
    endif ()
    string(JSON count LENGTH "${tests}" tests)
    if (APPLE)
        set(expected_count 2)
    else ()
        set(expected_count 1)
    endif ()
    if (NOT count EQUAL expected_count)
        message(FATAL_ERROR "${name}: expected ${expected_count} stage or bundle checks, found ${count}")
    endif ()
    math(EXPR last "${count} - 1")
    foreach (index RANGE ${last})
        string(JSON command GET "${tests}" tests ${index} command)
        string(JSON test_name GET "${tests}" tests ${index} name)
        string(FIND "${command}" "\"-DCHECK_ASSETS:BOOL=${check_assets}\"" flag)
        if (flag EQUAL -1)
            message(FATAL_ERROR "${name}: ${test_name} should use CHECK_ASSETS=${check_assets}")
        endif ()
    endforeach ()
endfunction()

check_stage(default "" "")
check_stage(opt-in "${local_assets}" "" -DBALLANCE_AUTO_DETECT_ASSETS=ON)
check_stage(opt-out "" "" -DBALLANCE_AUTO_DETECT_ASSETS=OFF)
check_stage(explicit "${explicit_assets}" "${explicit_assets}"
    -DBALLANCE_AUTO_DETECT_ASSETS=ON "-DBALLANCE_ASSETS_ROOT=${explicit_assets}")
check_stage(explicit-only "${local_assets}" "${local_assets}"
    -DBALLANCE_AUTO_DETECT_ASSETS=OFF "-DBALLANCE_ASSETS_ROOT=${local_assets}")
file(REMOVE_RECURSE "${local_assets}")
check_stage(missing-local "" "" -DBALLANCE_AUTO_DETECT_ASSETS=ON -DBALLANCE_ASSETS_ROOT=)
