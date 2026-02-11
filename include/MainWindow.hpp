#ifndef MAINWINDOW_HPP
#define MAINWINDOW_HPP

#include <string>
#include <vector>
#include <thread>
#include <atomic>
#include <mutex>
#include <unordered_map>
#include <unordered_set>
#include "ActorManager.hpp"

// ImGui headers are not strictly needed in the header if we only expose a Render() method,
// but usually convenient.
#include "imgui.h"

class MainWindow {
public:
    MainWindow(void* nativeWindow);
    ~MainWindow();

    // The main GUI loop function, called every frame
    void Render();

private:
    void* m_hwnd;
    
    // State
    char m_previewPathBuf[256] = "";
    char m_mainPathBuf[256] = "";
    char m_outputPathBuf[256] = ""; 
    char m_fontSearchBuf[128] = "";
    
    // Actor State
    ActorManager m_actorMgr;
    int m_currentActorIdx = 0;
        bool m_showActorEditor = false;
        bool m_focusActorEditor = false;
        bool m_dialogActive = false;
    bool m_showOverwritePopup = false;
    bool m_actorMgrSaved = false;
    float m_saveMsgTimer = 0.0f;
    int m_assetEditIdx = -1;
     // Added to track asset editing state

    // Trimming State
    double m_videoDuration = 0.0;

    // Helpers
    unsigned int loadTextureFromFile(const char* filename);

    // Status / Logs
    std::string m_logBuffer;
    std::mutex m_logMutex;
    float m_progress = 0.0f;
    float m_downloadProgress = 0.0f;
    bool m_isProcessing = false;

    // Background Threading
    std::thread m_workerThread;
    std::atomic<bool> m_shouldAbort{false};
    void runProcessingPipeline();

    // Helper
    void log(const std::string& msg);
    void startProcessing();
    void scanSystemFonts();
    void openFileDialog(); 
    void openSaveDialog(); // New: Save As dialog
    std::string browseForFile(const char* filter);
    int runSystemCommand(const std::string& utf8Cmd);
    void addFontsFromDir(const std::string& dir);
    ImFont* getPreviewFont(const std::string& fontPath);

    // Encoding Helper
    std::string ToUtf8(const std::string& str);

    struct FontInfo {
        std::string name;
        std::string path;
    };
    std::vector<FontInfo> m_systemFonts;
    std::unordered_map<std::string, ImFont*> m_fontCache;
    std::unordered_set<std::string> m_missingFontsLogged;
};

#endif // MAINWINDOW_HPP