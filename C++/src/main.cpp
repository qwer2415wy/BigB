#include "imgui.h"
#include "backends/imgui_impl_win32.h"
#include "backends/imgui_impl_opengl3.h"
#include <windows.h>
#include <dwmapi.h>
#include <GL/gl.h>
#include <tchar.h>
#include <iostream>
#include <filesystem>
#include "MainWindow.hpp"
#include "DependencyManager.hpp"

// Data
static HGLRC g_hRC;
static WNDCLASSEXW g_wc;

// Helper to Create OpenGL Context
bool CreateDeviceWGL(HWND hWnd, WNDCLASSEXW* wc);
void CleanupDeviceWGL(HWND hWnd, WNDCLASSEXW* wc);
void ResetDeviceWGL();
LRESULT WINAPI WndProc(HWND hWnd, UINT msg, WPARAM wParam, LPARAM lParam);

// 前置檢查函數
void PerformDependencyCheck()
{
    DependencyManager dm;
    bool allGood = true;

    std::cout << "\n========== 前置依賴檢查 ==========" << std::endl;

    // 檢查 FFmpeg
    std::cout << "\n[1/3] 檢查 FFmpeg..." << std::endl;
    if (dm.checkFFmpeg()) {
        std::cout << "✓ FFmpeg 已安裝" << std::endl;
        std::cout << "  路徑: " << dm.getFFmpegPath() << std::endl;
    } else {
        std::cout << "✗ FFmpeg 未找到，嘗試自動安裝..." << std::endl;
        if (dm.installFFmpeg(true)) {
            std::cout << "✓ FFmpeg 安裝成功" << std::endl;
        } else {
            std::cout << "✗ FFmpeg 自動安裝失敗，請手動安裝:" << std::endl;
            std::cout << "  https://ffmpeg.org/download.html 或" << std::endl;
            std::cout << "  使用 choco install ffmpeg -y (需要 Chocolatey)" << std::endl;
            allGood = false;
        }
    }

    // 檢查 Whisper
    std::cout << "\n[2/3] 檢查 Whisper.cpp..." << std::endl;
    if (dm.checkWhisper()) {
        std::cout << "✓ Whisper 已安裝" << std::endl;
        std::cout << "  路徑: " << dm.getWhisperPath() << std::endl;
    } else {
        std::cout << "✗ Whisper 未找到，嘗試自動安裝..." << std::endl;
        if (dm.installWhisper(true)) {
            std::cout << "✓ Whisper 安裝成功" << std::endl;
        } else {
            std::cout << "✗ Whisper 自動安裝失敗，請手動安裝:" << std::endl;
            std::cout << "  https://github.com/ggerganov/whisper.cpp/releases" << std::endl;
            allGood = false;
        }
    }

    // 檢查 Whisper 模型
    std::cout << "\n[3/3] 檢查 Whisper 模型 (base)..." << std::endl;
    if (dm.checkWhisperModel("base")) {
        std::cout << "✓ Whisper base 模型已存在" << std::endl;
        std::cout << "  路徑: " << dm.getWhisperModelPath() << std::endl;
    } else {
        std::cout << "✗ Whisper base 模型不存在，開始自動下載..." << std::endl;
        std::cout << "  提示: 首次使用需要下載 (~141MB)，可能需要幾分鐘" << std::endl;
        if (dm.downloadWhisperModel("base")) {
            std::cout << "✓ Whisper base 模型下載完成" << std::endl;
            std::cout << "  路徑: " << dm.getWhisperModelPath() << std::endl;
        } else {
            std::cout << "✗ Whisper base 模型下載失敗，請稍後重試" << std::endl;
            allGood = false;
        }
    }

    std::cout << "\n==================================\n" << std::endl;

    if (!allGood) {
        std::cout << "警告: 部分依賴未安裝，部分功能可能無法使用。" << std::endl;
        std::cout << "按任意鍵繼續啟動程式..." << std::endl;
        std::cin.get();
    }
}

// Main Code
int main(int, char**)
{
    // Fix UTF-8 characters in Console
    SetConsoleOutputCP(65001);
    SetConsoleCP(65001);

    // Allocate console for debugging
    AllocConsole();
    FILE* fDummy;
    freopen_s(&fDummy, "CONOUT$", "w", stdout);
    freopen_s(&fDummy, "CONOUT$", "w", stderr);
    
    std::cout << "Video Automation Tool - Debug Console (UTF-8 Mode)" << std::endl;

    // 執行前置依賴檢查
    PerformDependencyCheck();

    // Fix blurry text by enabling DPI awareness
    ::SetProcessDPIAware();

    WNDCLASSEXW wc = { sizeof(wc), CS_OWNDC, WndProc, 0L, 0L, GetModuleHandle(nullptr), nullptr, nullptr, nullptr, nullptr, L"ImGui Example", nullptr };
    ::RegisterClassExW(&wc);
    
    HWND hwnd = ::CreateWindowExW(0, wc.lpszClassName, L"Video Automation Tool", WS_OVERLAPPEDWINDOW, 
                                 100, 100, 1280, 800, nullptr, nullptr, wc.hInstance, nullptr);

    if (!CreateDeviceWGL(hwnd, &wc))
    {
        CleanupDeviceWGL(hwnd, &wc);
        ::DestroyWindow(hwnd);
        ::UnregisterClassW(wc.lpszClassName, wc.hInstance);
        return 1;
    }
    ::ShowWindow(hwnd, SW_SHOWDEFAULT);
    ::UpdateWindow(hwnd);

    IMGUI_CHECKVERSION();
    ImGui::CreateContext();
    ImGuiIO& io = ImGui::GetIO(); (void)io;
    
    wchar_t exePath[MAX_PATH];
    GetModuleFileNameW(NULL, exePath, MAX_PATH);
    std::filesystem::path iniPath = std::filesystem::path(exePath).parent_path() / "imgui.ini";
    static std::string iniPathStr = iniPath.string();
    io.IniFilename = iniPathStr.c_str();

    io.ConfigFlags |= ImGuiConfigFlags_NavEnableKeyboard;
    io.Fonts->AddFontFromFileTTF("C:\\Windows\\Fonts\\msjh.ttc", 18.0f, NULL, io.Fonts->GetGlyphRangesChineseFull());
    ImGui::StyleColorsDark();

    ImGui_ImplWin32_InitForOpenGL(hwnd);
    ImGui_ImplOpenGL3_Init();

    ImVec4 clear_color = ImVec4(0.10f, 0.10f, 0.10f, 1.00f);
    MainWindow gui((void*)hwnd);

    bool done = false;
    while (!done)
    {
        MSG msg;
        while (::PeekMessage(&msg, nullptr, 0U, 0U, PM_REMOVE))
        {
            ::TranslateMessage(&msg);
            ::DispatchMessage(&msg);
            if (msg.message == WM_QUIT)
                done = true;
        }
        if (done) break;

        ImGui_ImplOpenGL3_NewFrame();
        ImGui_ImplWin32_NewFrame();
        ImGui::NewFrame();

        RECT rect;
        ::GetClientRect(hwnd, &rect);
        int width = rect.right - rect.left;
        int height = rect.bottom - rect.top;
        io.DisplaySize = ImVec2((float)width, (float)height);

        gui.Render();

        ImGui::Render();
        glViewport(0, 0, width, height);
        glClearColor(clear_color.x, clear_color.y, clear_color.z, clear_color.w);
        glClear(GL_COLOR_BUFFER_BIT);
        ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());
        
        HDC hDc = ::GetDC(hwnd);
        ::SwapBuffers(hDc);
        ::ReleaseDC(hwnd, hDc);
    }

    ImGui_ImplOpenGL3_Shutdown();
    ImGui_ImplWin32_Shutdown();
    ImGui::DestroyContext();

    CleanupDeviceWGL(hwnd, &wc);
    ::DestroyWindow(hwnd);
    ::UnregisterClassW(wc.lpszClassName, wc.hInstance);

    return 0;
}

bool CreateDeviceWGL(HWND hWnd, WNDCLASSEXW* wc)
{
    PIXELFORMATDESCRIPTOR pfd = {
        sizeof(PIXELFORMATDESCRIPTOR), 1,
        PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER,
        PFD_TYPE_RGBA, 32, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 24, 8, 0, PFD_MAIN_PLANE, 0, 0, 0, 0
    };
    HDC hDc = ::GetDC(hWnd);
    int pixelFormat = ::ChoosePixelFormat(hDc, &pfd);
    if (pixelFormat == 0) return false;
    if (::SetPixelFormat(hDc, pixelFormat, &pfd) == FALSE) return false;
    g_hRC = wglCreateContext(hDc);
    if (g_hRC == NULL) return false;
    if (wglMakeCurrent(hDc, g_hRC) == FALSE) return false;
    ::ReleaseDC(hWnd, hDc);
    return true;
}

void CleanupDeviceWGL(HWND hWnd, WNDCLASSEXW* wc)
{
    wglMakeCurrent(NULL, NULL);
    if (g_hRC) wglDeleteContext(g_hRC);
}

extern IMGUI_IMPL_API LRESULT ImGui_ImplWin32_WndProcHandler(HWND hWnd, UINT msg, WPARAM wParam, LPARAM lParam);
LRESULT WINAPI WndProc(HWND hWnd, UINT msg, WPARAM wParam, LPARAM lParam)
{
    if (ImGui_ImplWin32_WndProcHandler(hWnd, msg, wParam, lParam))
        return true;

    switch (msg)
    {
    case WM_SIZE:
        if (wParam != SIZE_MINIMIZED) {
            glViewport(0, 0, LOWORD(lParam), HIWORD(lParam));
        }
        return 0;
    case WM_SYSCOMMAND:
        if ((wParam & 0xfff0) == SC_KEYMENU)
            return 0;
        break;
    case WM_DESTROY:
        ::PostQuitMessage(0);
        return 0;
    }
    return ::DefWindowProcW(hWnd, msg, wParam, lParam);
}
