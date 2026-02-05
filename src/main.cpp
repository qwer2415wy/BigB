#include "imgui.h"
#include "backends/imgui_impl_win32.h"
#include "backends/imgui_impl_opengl3.h"
#include <windows.h>
#include <dwmapi.h>
#include <GL/gl.h>
#include <tchar.h>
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

// Main Code
int main(int, char**)
{
    // Fix blurry text by enabling DPI awareness
    ::SetProcessDPIAware();

    // Check Env
    DependencyManager depMgr;

    WNDCLASSEXW wc = { sizeof(wc), CS_OWNDC, WndProc, 0L, 0L, GetModuleHandle(nullptr), nullptr, nullptr, nullptr, nullptr, L"ImGui Example", nullptr };
    ::RegisterClassExW(&wc);
    
    // Create standard resizable window with title bar
    HWND hwnd = ::CreateWindowExW(0, wc.lpszClassName, L"Video Automation Tool", WS_OVERLAPPEDWINDOW, 
                                 100, 100, 1280, 800, nullptr, nullptr, wc.hInstance, nullptr);

    // Initialize OpenGL
    if (!CreateDeviceWGL(hwnd, &wc))
    {
        CleanupDeviceWGL(hwnd, &wc);
        ::DestroyWindow(hwnd);
        ::UnregisterClassW(wc.lpszClassName, wc.hInstance);
        return 1;
    }
    ::ShowWindow(hwnd, SW_SHOWDEFAULT);
    ::UpdateWindow(hwnd);

    // Setup Dear ImGui context
    IMGUI_CHECKVERSION();
    ImGui::CreateContext();
    ImGuiIO& io = ImGui::GetIO(); (void)io;
    
    // Fix imgui.ini location once and for all using absolute exe path
    wchar_t exePath[MAX_PATH];
    GetModuleFileNameW(NULL, exePath, MAX_PATH);
    std::filesystem::path iniPath = std::filesystem::path(exePath).parent_path() / "imgui.ini";
    static std::string iniPathStr = iniPath.string();
    io.IniFilename = iniPathStr.c_str();

    io.ConfigFlags |= ImGuiConfigFlags_NavEnableKeyboard;

    // Load Chinese Font (Microsoft JhengHei)
    io.Fonts->AddFontFromFileTTF("C:\\Windows\\Fonts\\msjh.ttc", 18.0f, NULL, io.Fonts->GetGlyphRangesChineseFull());

    // Setup Dear ImGui style
    ImGui::StyleColorsDark();

    // Setup Platform/Renderer backends
    ImGui_ImplWin32_InitForOpenGL(hwnd);
    ImGui_ImplOpenGL3_Init();

    // Dark grey background for the Win32 client area
    ImVec4 clear_color = ImVec4(0.10f, 0.10f, 0.10f, 1.00f);
    MainWindow gui((void*)hwnd);

    // Main loop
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

        // Start the Dear ImGui frame
        ImGui_ImplOpenGL3_NewFrame();
        ImGui_ImplWin32_NewFrame();
        ImGui::NewFrame();

        // Ensure ImGui and OpenGL know the current window size
        RECT rect;
        ::GetClientRect(hwnd, &rect);
        int width = rect.right - rect.left;
        int height = rect.bottom - rect.top;
        io.DisplaySize = ImVec2((float)width, (float)height);

        gui.Render();

        // Rendering
        ImGui::Render();
        glViewport(0, 0, width, height);
        glClearColor(clear_color.x, clear_color.y, clear_color.z, clear_color.w);
        glClear(GL_COLOR_BUFFER_BIT);
        ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());
        
        HDC hDc = ::GetDC(hwnd);
        ::SwapBuffers(hDc);
        ::ReleaseDC(hwnd, hDc);
    }

    // Cleanup
    ImGui_ImplOpenGL3_Shutdown();
    ImGui_ImplWin32_Shutdown();
    ImGui::DestroyContext();

    CleanupDeviceWGL(hwnd, &wc);
    ::DestroyWindow(hwnd);
    ::UnregisterClassW(wc.lpszClassName, wc.hInstance);

    return 0;
}

// Helper functions for WGL (OpenGL on Windows)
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

// Win32 message handler
extern IMGUI_IMPL_API LRESULT ImGui_ImplWin32_WndProcHandler(HWND hWnd, UINT msg, WPARAM wParam, LPARAM lParam);
LRESULT WINAPI WndProc(HWND hWnd, UINT msg, WPARAM wParam, LPARAM lParam)
{
    if (ImGui_ImplWin32_WndProcHandler(hWnd, msg, wParam, lParam))
        return true;

    switch (msg)
    {
    case WM_SIZE:
        if (wParam != SIZE_MINIMIZED) {
            // Update OpenGL viewport when window is resized
            glViewport(0, 0, LOWORD(lParam), HIWORD(lParam));
        }
        return 0;
    case WM_SYSCOMMAND:
        if ((wParam & 0xfff0) == SC_KEYMENU) // Disable ALT application menu
            return 0;
        break;
    case WM_DESTROY:
        ::PostQuitMessage(0);
        return 0;
    }
    return ::DefWindowProcW(hWnd, msg, wParam, lParam);
}
