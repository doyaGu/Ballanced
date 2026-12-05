# Relocate and sign the installed engine libraries together with the executables.
set(NEMO_RUNTIME_EXECUTABLES Bin/Player Bin/BallanceInstaller)
include("${CMAKE_CURRENT_LIST_DIR}/../Source/NeMo2/cmake/RelocateMacOSRuntime.cmake")
