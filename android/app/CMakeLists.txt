cmake_minimum_required(VERSION 3.25)
project(BallancedAndroid VERSION 0.1.0.0 LANGUAGES CXX)
find_package(nemo2 CONFIG REQUIRED)
set(player "${CMAKE_CURRENT_LIST_DIR}/../../Source/Player/src")
set(_player_default_rasterizer sdlgpu)
set(_player_choices sdlgpu)
set(PLAYER_SCREEN_WIDTH 1280)
set(PLAYER_SCREEN_HEIGHT 720)
set(PLAYER_SCREEN_BPP 32)
configure_file("${player}/config.h.in" PlayerBuildConfig.h @ONLY)
add_library(ballanced SHARED Project.cpp
    "${player}/Hotfix.cpp" "${player}/GameConfig.cpp" "${player}/Utils.cpp"
    "${player}/PlayerOptions.cpp" "${player}/CmdlineParser.cpp"
    "${player}/IniFile.cpp" "${player}/Logger.cpp")
target_compile_features(ballanced PRIVATE cxx_std_17)
target_include_directories(ballanced PRIVATE "${player}" "${CMAKE_CURRENT_BINARY_DIR}")
target_link_libraries(ballanced PRIVATE nemo2::nemo_android log)
