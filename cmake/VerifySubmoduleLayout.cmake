cmake_minimum_required(VERSION 3.25)

find_package(Git REQUIRED)
include("${CMAKE_CURRENT_LIST_DIR}/BallanceBuildingBlocks.cmake")

function(read_submodule_paths directory output)
    execute_process(
            COMMAND "${GIT_EXECUTABLE}" -c core.quotepath=false ls-files --stage
            WORKING_DIRECTORY "${directory}"
            OUTPUT_VARIABLE entries
            COMMAND_ERROR_IS_FATAL ANY)
    string(REPLACE "\r\n" "\n" entries "${entries}")
    string(REPLACE "\n" ";" entries "${entries}")
    set(paths)
    foreach (entry IN LISTS entries)
        if (entry MATCHES "^160000 [0-9a-f]+ 0\t(.+)$")
            list(APPEND paths "${CMAKE_MATCH_1}")
        endif ()
    endforeach ()
    set(${output} "${paths}" PARENT_SCOPE)
endfunction()

set(source "${CMAKE_CURRENT_LIST_DIR}/..")
set(expected Source/NeMo2 Source/Player)
foreach (module IN LISTS BALLANCE_BUILDING_BLOCKS)
    list(APPEND expected "Source/BuildingBlocks/${module}")
endforeach ()
read_submodule_paths("${source}" actual)
list(SORT expected)
list(SORT actual)
if (NOT actual STREQUAL expected)
    message(FATAL_ERROR "Unexpected application submodule layout\nExpected: ${expected}\nActual: ${actual}")
endif ()

read_submodule_paths("${source}/Source/NeMo2" engine_modules)
foreach (manager IN ITEMS SdlInputManager SdlSoundManager)
    if (NOT "Source/Managers/${manager}" IN_LIST engine_modules)
        message(FATAL_ERROR "NeMo2 must track ${manager} as a submodule")
    endif ()
endforeach ()
