# Explicit local acceptance target. The normal build, CTest and packages
# never need a game installation or the test executable.
get_target_property(_player_dir Player SOURCE_DIR)
get_target_property(_sources Player SOURCES)
list(FILTER _sources INCLUDE REGEX "[.]cpp$")
list(FILTER _sources EXCLUDE REGEX "(^|/)Player[.]cpp$")
list(TRANSFORM _sources PREPEND "${_player_dir}/")
add_executable(PlayerRasterizerSmoke EXCLUDE_FROM_ALL PlayerRasterizerSmoke.cpp performance/FrameTiming.cpp ${_sources})
target_compile_features(PlayerRasterizerSmoke PRIVATE cxx_std_17)
target_include_directories(PlayerRasterizerSmoke PRIVATE "$<TARGET_PROPERTY:Player,INCLUDE_DIRECTORIES>")
target_compile_definitions(PlayerRasterizerSmoke PRIVATE "$<TARGET_PROPERTY:Player,COMPILE_DEFINITIONS>")
target_link_libraries(PlayerRasterizerSmoke PRIVATE "$<TARGET_PROPERTY:Player,LINK_LIBRARIES>")

if (WIN32 AND TARGET gtest_main AND TARGET player_ci_tests)
    add_executable(FrameTimingCpuSetsTest performance/PreferredCoresTest.cpp)
    target_compile_features(FrameTimingCpuSetsTest PRIVATE cxx_std_17)
    target_link_libraries(FrameTimingCpuSetsTest PRIVATE gtest_main)
    add_dependencies(player_ci_tests FrameTimingCpuSetsTest)
    add_test(NAME FrameTimingCpuSetsTest COMMAND FrameTimingCpuSetsTest)
    set_tests_properties(FrameTimingCpuSetsTest PROPERTIES LABELS owner:player)
endif ()

# The D3D12 provider resolves DXC relative to the executable.
get_property(_webgpu_runtime GLOBAL PROPERTY CKRE_WEBGPU_RUNTIME_FILES)
if (_webgpu_runtime)
    add_custom_command(TARGET PlayerRasterizerSmoke POST_BUILD
        COMMAND "${CMAKE_COMMAND}" -E copy_if_different ${_webgpu_runtime} "$<TARGET_FILE_DIR:PlayerRasterizerSmoke>"
        VERBATIM)
endif ()
