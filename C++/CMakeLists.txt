cmake_minimum_required(VERSION 3.16)

project(VideoAutomationTool VERSION 0.1.0 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ImGui Configuration
set(IMGUI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/imgui_src")
include_directories(${IMGUI_DIR})
include_directories(${IMGUI_DIR}/backends)

# ImGui Sources
set(IMGUI_SOURCES
    ${IMGUI_DIR}/imgui.cpp
    ${IMGUI_DIR}/imgui_demo.cpp
    ${IMGUI_DIR}/imgui_draw.cpp
    ${IMGUI_DIR}/imgui_tables.cpp
    ${IMGUI_DIR}/imgui_widgets.cpp
    ${IMGUI_DIR}/backends/imgui_impl_win32.cpp
    ${IMGUI_DIR}/backends/imgui_impl_opengl3.cpp
)

# Project Include directories
include_directories(include)

# Source files
set(SOURCES
    src/main.cpp
    src/SilenceDetector.cpp
    src/TranscriptionAnalyzer.cpp
    src/CommandBuilder.cpp
    src/DependencyManager.cpp
    src/ActorManager.cpp
    src/MainWindow.cpp
    ${IMGUI_SOURCES}
)

# Add WIN32 to hide console window (optional, but good for release)
# For debug now, let's keep console visible to see logs? No, ImGui usually needs its own window.
# Let's use WIN32 but we can alloc console if needed.
add_executable(VideoAutomationTool WIN32 ${SOURCES})

# Link libraries
# OpenGL32 is system lib on Windows. dwmapi is for window management if needed.
target_link_libraries(VideoAutomationTool PRIVATE 
    opengl32
    dwmapi
    mfplat
    mfreadwrite
    mfuuid
    ole32
)

# Installation rules
install(TARGETS VideoAutomationTool
    BUNDLE DESTINATION .
    RUNTIME DESTINATION ${CMAKE_INSTALL_BINDIR}
)
