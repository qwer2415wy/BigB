#include "MainWindow.hpp"
#include <windows.h>
#include <commdlg.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mfreadwrite.h>
#include <combaseapi.h>
#include <iostream>
#include <fstream>
#include <vector>
#include <filesystem>
#include <GL/gl.h>
#include <thread>
#include <sstream>
#include <algorithm>
#include <cfloat>

#define STB_IMAGE_IMPLEMENTATION
#include "stb_image.h"
#include "DependencyManager.hpp"
#include "backends/imgui_impl_opengl3.h"

namespace fs = std::filesystem;
#include "CommandBuilder.hpp"
#include "TranscriptionAnalyzer.hpp"
#include "SilenceDetector.hpp"

template <typename T>
void SafeRelease(T** ppT)
{
    if (ppT && *ppT) {
        (*ppT)->Release();
        *ppT = nullptr;
    }
}

static bool ProbeVideoDimensionsMF(const std::wstring& path, int& outW, int& outH, int& outRot)
{
    outW = 0;
    outH = 0;
    outRot = 0;

    HRESULT hrCo = CoInitializeEx(NULL, COINIT_MULTITHREADED);
    bool coInit = SUCCEEDED(hrCo);

    HRESULT hr = MFStartup(MF_VERSION, MFSTARTUP_LITE);
    if (FAILED(hr)) {
        if (coInit) CoUninitialize();
        return false;
    }

    IMFSourceReader* reader = nullptr;
    IMFMediaType* type = nullptr;

    hr = MFCreateSourceReaderFromURL(path.c_str(), NULL, &reader);
    if (SUCCEEDED(hr)) {
        hr = reader->GetNativeMediaType(MF_SOURCE_READER_FIRST_VIDEO_STREAM, 0, &type);
        if (SUCCEEDED(hr)) {
            UINT32 w = 0, h = 0;
            if (SUCCEEDED(MFGetAttributeSize(type, MF_MT_FRAME_SIZE, &w, &h))) {
                outW = static_cast<int>(w);
                outH = static_cast<int>(h);
            }

            UINT32 rot = 0;
            if (SUCCEEDED(type->GetUINT32(MF_MT_VIDEO_ROTATION, &rot))) {
                outRot = static_cast<int>(rot);
            }
        }
    }

    SafeRelease(&type);
    SafeRelease(&reader);
    MFShutdown();
    if (coInit) CoUninitialize();

    return outW > 0 && outH > 0;
}

// Helper to display a little (?) mark which shows a tooltip when hovered.
static void HelpMarker(const char* desc)
{
    ImGui::TextDisabled("(?)");
    if (ImGui::BeginItemTooltip())
    {
        ImGui::PushTextWrapPos(ImGui::GetFontSize() * 35.0f);
        ImGui::TextUnformatted(desc);
        ImGui::PopTextWrapPos();
        ImGui::EndTooltip();
    }
}

// Helper to convert UTF-8 to WideChar (UTF-16)
std::wstring ToWide(const std::string& utf8) {
    if (utf8.empty()) return L"";
    int wlen = MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, NULL, 0);
    std::vector<wchar_t> wbuf(wlen);
    MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, wbuf.data(), wlen);
    return std::wstring(wbuf.data());
}

static std::string getAppRelativePath(const std::string& fileName) {
    wchar_t buffer[MAX_PATH];
    GetModuleFileNameW(NULL, buffer, MAX_PATH);
    fs::path exePath(buffer);
    return (exePath.parent_path() / fileName).string();
}

// Helper to convert ANSI (System Codepage) to UTF-8
std::string MainWindow::ToUtf8(const std::string& str) {
    if (str.empty()) return "";
    int wLen = MultiByteToWideChar(CP_ACP, 0, str.c_str(), -1, NULL, 0);
    if (wLen == 0) return str;
    std::vector<wchar_t> wBuf(wLen);
    MultiByteToWideChar(CP_ACP, 0, str.c_str(), -1, wBuf.data(), wLen);
    int uLen = WideCharToMultiByte(CP_UTF8, 0, wBuf.data(), -1, NULL, 0, NULL, NULL);
    if (uLen == 0) return str;
    std::vector<char> uBuf(uLen);
    WideCharToMultiByte(CP_UTF8, 0, wBuf.data(), -1, uBuf.data(), uLen, NULL, NULL);
    return std::string(uBuf.data());
}

ImFont* MainWindow::getPreviewFont(const std::string& fontPath) {
    if (fontPath.empty()) return ImGui::GetFont();
    if (!fs::exists(fontPath)) {
        if (m_missingFontsLogged.insert(fontPath).second) {
            log("Font file missing, using default: " + fontPath);
        }
        return ImGui::GetFont();
    }

    auto it = m_fontCache.find(fontPath);
    if (it != m_fontCache.end() && it->second) return it->second;

    ImGuiIO& io = ImGui::GetIO();
    ImFontConfig cfg;
    cfg.OversampleH = 2;
    cfg.OversampleV = 2;
    cfg.PixelSnapH = false;

    ImFont* font = io.Fonts->AddFontFromFileTTF(fontPath.c_str(), 18.0f, &cfg, io.Fonts->GetGlyphRangesChineseFull());
    if (!font) {
        log("Failed to load font for preview, using default: " + fontPath);
        return ImGui::GetFont();
    }

    io.Fonts->Build();
    ImGui_ImplOpenGL3_DestroyFontsTexture();
    ImGui_ImplOpenGL3_CreateFontsTexture();
    m_fontCache[fontPath] = font;
    return font;
}

void MainWindow::addFontsFromDir(const std::string& dir) {
    if (!fs::exists(dir)) return;
    for (const auto& entry : fs::directory_iterator(dir)) {
        std::string ext = entry.path().extension().string();
        std::transform(ext.begin(), ext.end(), ext.begin(), ::tolower);
        if (ext == ".ttf" || ext == ".otf" || ext == ".ttc") {
            std::string fontPath = entry.path().u8string();
            bool exists = std::any_of(m_systemFonts.begin(), m_systemFonts.end(), [&](const FontInfo& f) {
                return f.path == fontPath;
            });
            if (!exists) {
                m_systemFonts.push_back({entry.path().filename().u8string(), fontPath});
            }
        }
    }
}

void MainWindow::scanSystemFonts() {
    m_systemFonts.clear();
    // System fonts
    addFontsFromDir("C:\\Windows\\Fonts");

    // Current user fonts
    char localAppData[MAX_PATH] = {0};
    DWORD localLen = GetEnvironmentVariableA("LOCALAPPDATA", localAppData, MAX_PATH);
    if (localLen > 0) {
        addFontsFromDir(std::string(localAppData) + "\\Microsoft\\Windows\\Fonts");
    }

    char appData[MAX_PATH] = {0};
    DWORD appLen = GetEnvironmentVariableA("APPDATA", appData, MAX_PATH);
    if (appLen > 0) {
        addFontsFromDir(std::string(appData) + "\\Microsoft\\Windows\\Fonts");
    }

    // Sort fonts alphabetically
    std::sort(m_systemFonts.begin(), m_systemFonts.end(), [](const FontInfo& a, const FontInfo& b) {
        return a.name < b.name;
    });
}

MainWindow::MainWindow(void* nativeWindow) : m_hwnd(nativeWindow) {
    if (!m_actorMgr.load()) {
        m_actorMgr.save(); // Save defaults
    }
    scanSystemFonts();
    strncpy(m_outputPathBuf, "output_final.mp4", sizeof(m_outputPathBuf) - 1);
}

MainWindow::~MainWindow() {
    m_shouldAbort = true;
    if (m_workerThread.joinable()) {
        m_workerThread.join();
    }
}

void MainWindow::log(const std::string& msg) {
    std::lock_guard<std::mutex> lock(m_logMutex);
    m_logBuffer += "> " + msg + "\n";
    std::cout << "[LOG] " << msg << std::endl;
}

// Helper to execute UTF-8 commands on Windows using CreateProcessW
int MainWindow::runSystemCommand(const std::string& utf8Cmd) {
    log("Executing: " + utf8Cmd);
    int wlen = MultiByteToWideChar(CP_UTF8, 0, utf8Cmd.c_str(), -1, NULL, 0);
    if (wlen <= 0) return -1;
    std::vector<wchar_t> wbuf(wlen);
    MultiByteToWideChar(CP_UTF8, 0, utf8Cmd.c_str(), -1, wbuf.data(), wlen);
    
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    si.dwFlags |= STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    ZeroMemory(&pi, sizeof(pi));
    
    // Exact wrapper from version 754f3b9: ensures complex paths and filters work
    std::wstring fullCmd = L"cmd.exe /c \"" + std::wstring(wbuf.data()) + L"\"";
    
    if (CreateProcessW(NULL, (LPWSTR)fullCmd.c_str(), NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
        WaitForSingleObject(pi.hProcess, INFINITE);
        DWORD exitCode = 0;
        GetExitCodeProcess(pi.hProcess, &exitCode);
        CloseHandle(pi.hProcess);
        CloseHandle(pi.hThread);
        return (int)exitCode;
    }
    return -1;
}

void MainWindow::startProcessing() {
    if (m_isProcessing) return;
    m_isProcessing = true;
    m_progress = 0.0f;
    if (m_workerThread.joinable()) m_workerThread.join();
    m_workerThread = std::thread(&MainWindow::runProcessingPipeline, this);
}

void MainWindow::runProcessingPipeline() {
    try {
        log("Initializing DependencyManager...");
        DependencyManager depMgr;
        depMgr.checkFFmpeg();
        depMgr.checkWhisper();
        depMgr.checkWhisperModel("base");
        
        bool useGpu = depMgr.hasEncoder("h264_nvenc");
        if (useGpu) log("Hardware acceleration (NVENC) detected and enabled!");
        else log("Using software encoder (libx264).");

        wchar_t tempPathW[MAX_PATH];
        GetTempPathW(MAX_PATH, tempPathW);
        fs::path systemTempDir = fs::path(tempPathW);

        auto processVideo = [&](const std::string& input, const std::string& label, bool isMain, float progressStart) -> std::pair<double, double> {
            if (input.empty()) return {0.0, -1.0};
            log("--- Analyzing " + label + " ---");
            m_progress = progressStart;
            
            double duration = 0.0;
            std::string durLog = (systemTempDir / (label + "_dur.txt")).string();
            std::string durCmd = "\"" + depMgr.getFFprobePath() + "\" -v error -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 \"" + input + "\" > \"" + durLog + "\"";
            if (runSystemCommand(durCmd) == 0) {
                std::ifstream ifs(ToWide(durLog).c_str()); ifs >> duration; ifs.close(); fs::remove(ToWide(durLog));
                log(label + " natural duration: " + std::to_string(duration));
            }
            m_progress = progressStart + 0.05f;

            const double HEAD_SIZE = 5.0;
            const double TAIL_SIZE = 10.0;
            bool isLong = (duration > (HEAD_SIZE + TAIL_SIZE + 5.0));

            std::string audioWav = (systemTempDir / (label + "_temp.wav")).string();
            std::string extractCmd;
            if (isLong) {
                extractCmd = "\"" + depMgr.getFFmpegPath() + "\" -y -i \"" + input + "\" "
                             "-filter_complex \"[0:a]atrim=start=0:end=" + std::to_string(HEAD_SIZE) + "[h];"
                             "[0:a]atrim=start=" + std::to_string(duration - TAIL_SIZE) + ":end=" + std::to_string(duration) + "[t];"
                             "[h][t]concat=n=2:v=0:a=1\" "
                             "-ar 16000 -ac 1 -c:a pcm_s16le \"" + audioWav + "\"";
            } else {
                extractCmd = "\"" + depMgr.getFFmpegPath() + "\" -y -i \"" + input + "\" -ar 16000 -ac 1 -c:a pcm_s16le \"" + audioWav + "\"";
            }
            runSystemCommand(extractCmd);
            m_progress = progressStart + 0.15f;

            std::string whisperJson = audioWav + ".json";
            std::string whisperCmd = "\"" + depMgr.getWhisperPath() + "\" -m \"" + depMgr.getWhisperModelPath() + "\" -f \"" + audioWav + "\" -oj -sow -l zh --prompt \"以下是繁體中文內容。\"";
            runSystemCommand(whisperCmd);
            m_progress = progressStart + 0.25f;

                                    std::string silenceLog = audioWav + ".silence.txt";

                                    std::string silenceCmd = "\"" + depMgr.getFFmpegPath() + "\" -i \"" + input + "\" "

                                                             "-af \"silencedetect=n=-40dB:d=0.1\" "

                                                             "-f null - 2> \"" + silenceLog + "\"";

                                    runSystemCommand(silenceCmd);

                                    m_progress = progressStart + 0.35f;

                        

                                    TranscriptionAnalyzer analyzer;

                                    std::ifstream jf(ToWide(whisperJson).c_str());

                                    if (jf.is_open()) { std::stringstream ss; ss << jf.rdbuf(); analyzer.parseJson(ss.str()); jf.close(); }

                        

                                    SilenceDetector sd;

                                    std::ifstream sf(ToWide(silenceLog).c_str());

                                    if (sf.is_open()) { std::stringstream ss; ss << sf.rdbuf(); sd.parseLog(ss.str()); sf.close(); }

                        

                                    const auto& actor = m_actorMgr.getActors()[m_currentActorIdx];

                                    double rawStart = analyzer.findStartKeyword(actor.startKeywords);

                                    double rawEnd = analyzer.findEndKeyword(actor.endKeywords);

                        

                                    double globalKwStart = rawStart;

                                    double globalKwEnd = rawEnd;

                                    if (isLong) {

                                        if (rawStart > HEAD_SIZE) globalKwStart = (rawStart - HEAD_SIZE) + (duration - TAIL_SIZE);

                                        if (rawEnd > HEAD_SIZE) globalKwEnd = (rawEnd - HEAD_SIZE) + (duration - TAIL_SIZE);

                                        else if (rawEnd > 0.0) globalKwEnd = rawEnd;

                                    }

                        

                                    double tS = 0.0;

                                    if (globalKwStart > 0.0 && globalKwStart < HEAD_SIZE) {

                                        tS = sd.getFirstNonSilentPointAfter(globalKwStart + 0.1);

                                    } else {

                                        double p1 = sd.getFirstNonSilentPointAfter(0.0);

                                        double p2 = sd.getFirstNonSilentPointAfter(p1 + 0.2);

                                        double p3 = sd.getFirstNonSilentPointAfter(p2 + 0.2);

                                        tS = (p3 < HEAD_SIZE && p3 > 0.0) ? p3 : ((p2 < HEAD_SIZE && p2 > 0.0) ? p2 : p1);

                                    }

                                    

                                    log(label + " Sound Points: p1=" + std::to_string(sd.getFirstNonSilentPointAfter(0.0)) + 

                                        ", p2=" + std::to_string(sd.getFirstNonSilentPointAfter(sd.getFirstNonSilentPointAfter(0.0) + 0.2)) + 

                                        ", KwStart=" + std::to_string(globalKwStart));

                        

            
                                                const auto& segments = analyzer.getSegments();
            if (!segments.empty()) {
                const auto& lastSeg = segments.back();
                double gLastS = lastSeg.start;
                if (isLong && lastSeg.start > HEAD_SIZE) gLastS = (lastSeg.start - HEAD_SIZE) + (duration - TAIL_SIZE);
                if (gLastS > (duration - 3.0)) {
                    if (lastSeg.text.find("好") != std::string::npos || lastSeg.text.find("OK") != std::string::npos) {
                        if (globalKwEnd == 0.0 || globalKwEnd > gLastS) globalKwEnd = gLastS;
                    }
                }
            }
            
            double searchEndLimit = (globalKwEnd > (duration - 3.0)) ? globalKwEnd : duration;
            double tE = sd.getLastNonSilentPointBefore(searchEndLimit, tS);

            log(label + " Final Trim: [" + std::to_string(tS) + " to " + std::to_string(tE) + "]");

            fs::remove(ToWide(audioWav)); fs::remove(ToWide(whisperJson)); fs::remove(ToWide(silenceLog));
            m_progress = progressStart + 0.40f;
            return std::make_pair(tS, tE);
        };

        auto resP = processVideo(m_previewPathBuf, "Preview", false, 0.05f);
        auto resM = processVideo(m_mainPathBuf, "Main", true, 0.45f);

        log("Step 5: Final Rendering Preparation...");
        m_progress = 0.85f;
        CommandBuilder cmdBuilder;
        cmdBuilder.setExecutable(depMgr.getFFmpegPath());
        if (useGpu) cmdBuilder.setEncoder("h264_nvenc");
        else cmdBuilder.setEncoder("libx264");

        if (m_previewPathBuf[0] != '\0') {
            cmdBuilder.setPreview(m_previewPathBuf, resP.first, resP.second);
        }
        cmdBuilder.setMainVideo(m_mainPathBuf, resM.first, resM.second);

        const auto& actor = m_actorMgr.getActors()[m_currentActorIdx];
        std::vector<AssetConfig> sanitizedAssets = actor.assets;
        for (auto& asset : sanitizedAssets) {
            if (asset.type == AssetType::TEXT && !asset.path.empty() && !fs::exists(asset.path)) {
                log("Font file missing for render, falling back to default: " + asset.path);
                asset.path.clear();
            }
        }
        cmdBuilder.setActorAssets(sanitizedAssets);
        cmdBuilder.setOutput(m_outputPathBuf);

        log("Executing Final Render Command...");
        if (runSystemCommand(cmdBuilder.build()) == 0) log("SUCCESS: BigB video created!");
        else log("Error: Render failed.");

        m_isProcessing = false;
        m_progress = 1.0f;
    } catch (const std::exception& e) {
        log("CRITICAL EXCEPTION: " + std::string(e.what()));
        m_isProcessing = false;
    } catch (...) { m_isProcessing = false; }
}

unsigned int MainWindow::loadTextureFromFile(const char* filename) {
    int width, height, channels;
    unsigned char* data = stbi_load(filename, &width, &height, &channels, 4);
    if (data == NULL) return 0;
    GLuint texture;
    glGenTextures(1, &texture);
    glBindTexture(GL_TEXTURE_2D, texture);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
    stbi_image_free(data);
    return (unsigned int)texture;
}

void MainWindow::Render() {
    const ImGuiViewport* viewport = ImGui::GetMainViewport();
    ImGui::SetNextWindowPos(viewport->WorkPos);
    ImGui::SetNextWindowSize(viewport->WorkSize);
    ImGui::Begin("Main Panel", nullptr, ImGuiWindowFlags_NoDecoration | ImGuiWindowFlags_NoBringToFrontOnFocus);
    ImGui::Text("Full-Auto Video Automation Tool (BigB)");
    ImGui::Separator();
    auto& actors = m_actorMgr.getActors();
    
    ImGui::BeginDisabled(m_isProcessing);
    ImGui::Text("Step 1: Select Actor Profile");
    if (!actors.empty()) {
        if (ImGui::BeginCombo("##ActorCombo", actors[m_currentActorIdx].name.c_str())) {
            for (int n = 0; n < (int)actors.size(); n++) if (ImGui::Selectable(actors[n].name.c_str(), m_currentActorIdx == n)) m_currentActorIdx = n;
            ImGui::EndCombo();
        }
    }
    ImGui::SameLine(); if (ImGui::Button("Manage Actors...")) { m_showActorEditor = true; m_focusActorEditor = true; }
    ImGui::Separator();
    ImGui::Text("Step 2: Select Video Sources");
    if (ImGui::Button("Browse Preview...")) { std::string p = browseForFile("*.mp4;*.mov\0"); if (!p.empty()) strncpy(m_previewPathBuf, p.c_str(), 255); }
    ImGui::SameLine(); if (ImGui::Button("X##preview")) { m_previewPathBuf[0] = '\0'; }
    ImGui::SameLine(); ImGui::TextUnformatted(m_previewPathBuf[0] == '\0' ? "(None)" : m_previewPathBuf);
    if (ImGui::Button("Browse Main Feature...")) { std::string p = browseForFile("*.mp4;*.mov\0"); if (!p.empty()) strncpy(m_mainPathBuf, p.c_str(), 255); }
    ImGui::SameLine(); if (ImGui::Button("X##main")) { m_mainPathBuf[0] = '\0'; }
    ImGui::SameLine(); ImGui::TextUnformatted(m_mainPathBuf[0] == '\0' ? "(None)" : m_mainPathBuf);
    ImGui::Separator();
    if (m_isProcessing) { ImGui::ProgressBar(m_progress, ImVec2(-1, 0)); ImGui::TextColored(ImVec4(1, 1, 0, 1), "Processing..."); }
    else {
        if (ImGui::Button("START FULL AUTO RENDER", ImVec2(200, 40))) {
            if (fs::exists(m_outputPathBuf)) {
                ImGui::OpenPopup("Overwrite Warning");
            } else {
                startProcessing();
            }
        }
    }

    // --- Overwrite Confirmation Popup ---
    if (ImGui::BeginPopupModal("Overwrite Warning", nullptr, ImGuiWindowFlags_AlwaysAutoResize)) {
        ImGui::Text("The file \"%s\" already exists.\nDo you want to overwrite it?", m_outputPathBuf);
        ImGui::Separator();
        if (ImGui::Button("Yes, Overwrite", ImVec2(120, 0))) {
            ImGui::CloseCurrentPopup();
            startProcessing();
        }
        ImGui::SameLine();
        if (ImGui::Button("No, Cancel", ImVec2(120, 0))) {
            ImGui::CloseCurrentPopup();
        }
        ImGui::EndPopup();
    }
    
    ImGui::EndDisabled();

    if (m_saveMsgTimer > 0.0f) m_saveMsgTimer -= ImGui::GetIO().DeltaTime;

    ImGui::Text("Logs:");
    ImGui::BeginChild("LogRegion", ImVec2(-1, -1), true, ImGuiWindowFlags_HorizontalScrollbar);
    ImGui::TextUnformatted(m_logBuffer.c_str());
    if (ImGui::GetScrollY() >= ImGui::GetScrollMaxY()) ImGui::SetScrollHereY(1.0f);
    ImGui::EndChild();

    if (m_showActorEditor) {
        static int editingIdx = -1;
        if (m_focusActorEditor) { 
            ImGui::SetNextWindowFocus(); 
            m_focusActorEditor = false; 
            if (editingIdx == -1 && !actors.empty()) editingIdx = 0;
        }
        ImGui::Begin("Actor Asset Manager", &m_showActorEditor, ImGuiWindowFlags_AlwaysAutoResize);
        
        if (ImGui::BeginChild("ActorList", ImVec2(150, 300), true)) {
            for (int i = 0; i < (int)actors.size(); i++) {
                if (ImGui::Selectable(actors[i].name.c_str(), editingIdx == i)) { editingIdx = i; m_assetEditIdx = -1; }
            }
            ImGui::Separator();
            if (ImGui::Button("Add Actor", ImVec2(-1, 0))) {
                ActorConfig na;
                na.name = "New Actor";
                m_actorMgr.addActor(na);
                editingIdx = (int)actors.size() - 1;
                m_assetEditIdx = -1;
            }
            ImGui::EndChild();
        }
        ImGui::SameLine();
        if (editingIdx != -1) {
            auto& a = actors[editingIdx];
            ImGui::BeginGroup();
            char nB[128]; strncpy(nB, a.name.c_str(), 127); if (ImGui::InputText("Actor Name", nB, 128)) a.name = nB;
            ImGui::Separator();
            for (int i = 0; i < (int)a.assets.size(); i++) {
                auto& asset = a.assets[i];
                ImGui::PushID(i);
                ImGui::Checkbox("##en", &asset.enabled); ImGui::SameLine();
                if (ImGui::Button("Edit")) m_assetEditIdx = i; ImGui::SameLine();
                if (ImGui::Button("X")) { a.assets.erase(a.assets.begin() + i); m_assetEditIdx = -1; }
                ImGui::SameLine(); 
                ImGui::Text("[%s] %s", (asset.type == AssetType::TEXT ? "T" : "M"), asset.name.c_str());
                ImGui::PopID();
            }
            if (ImGui::Button("Add New Asset")) { AssetConfig na; na.name = "New"; a.assets.push_back(na); m_assetEditIdx = (int)a.assets.size()-1; }
            if (ImGui::Button("Save Actor Configuration")) { m_actorMgr.save(); m_saveMsgTimer = 3.0f; }
            if (m_saveMsgTimer > 0.0f) ImGui::TextColored(ImVec4(0, 1, 0, 1), "Configuration Saved!");
            ImGui::EndGroup();

            if (m_assetEditIdx != -1 && m_assetEditIdx < (int)a.assets.size()) {
                auto& asset = a.assets[m_assetEditIdx];
                ImGui::SetNextWindowSize(ImVec2(520, 0), ImGuiCond_Appearing);
                ImGui::Begin("Edit Asset", nullptr, ImGuiWindowFlags_AlwaysAutoResize);
                
                char abB[128]; strncpy(abB, asset.name.c_str(), 127); if (ImGui::InputText("Name", abB, 128)) asset.name = abB;
                
                const char* typeItems[] = { "Media (Video/Img)", "Text (Bar/Title)" };
                int typeInt = (int)asset.type;
                if (ImGui::Combo("Asset Type", &typeInt, typeItems, IM_ARRAYSIZE(typeItems))) {
                    asset.type = (AssetType)typeInt;
                }

                if (asset.type == AssetType::MEDIA) {
                    char apB[256]; strncpy(apB, asset.path.c_str(), 255); if (ImGui::InputText("Path", apB, 256)) asset.path = apB;
                    ImGui::SameLine(); 
                    if (ImGui::Button("B")) { 
                        std::string p = browseForFile("*.mp4;*.mov;*.png;*.jpg\0"); 
                        if(!p.empty()) {
                            asset.path = p;
                            asset.width = -1; // Loading
                            
                            // 1. Image Check (Windows UTF-8 compatible)
                            bool imgSuccess = false;
                            std::wstring wp = ToWide(p);
                            FILE* f = _wfopen(wp.c_str(), L"rb");
                            if (f) {
                                int iw, ih, ic;
                                if (stbi_info_from_file(f, &iw, &ih, &ic)) {
                                    asset.width = iw; asset.height = ih;
                                    imgSuccess = true;
                                }
                                fclose(f);
                            }

                            if (!imgSuccess) {
                                // 2. Video Check (Media Foundation)
                                std::thread([p, &asset, this]() {
                                    int w = 0, h = 0, rot = 0;
                                    if (ProbeVideoDimensionsMF(ToWide(p), w, h, rot)) {
                                        if (rot == 90 || rot == 270) std::swap(w, h);
                                        asset.width = w;
                                        asset.height = h;
                                    } else {
                                        asset.width = 0; // Failure flag
                                        log("Failed to detect dimensions for: " + p);
                                    }
                                }).detach();
                            }
                        }
                    }
                } else {
                    char txtB[512]; strncpy(txtB, asset.text.c_str(), 511);
                    if (ImGui::InputTextMultiline("Text Content", txtB, 512, ImVec2(0, 60))) asset.text = txtB;
                    
                    if (ImGui::BeginCombo("Select Font", asset.path.empty() ? "Select font..." : fs::path(asset.path).filename().string().c_str())) {
                        ImGui::InputTextWithHint("##FontSearch", "Search font...", m_fontSearchBuf, sizeof(m_fontSearchBuf));
                        ImGui::Separator();
                        std::string searchStr = m_fontSearchBuf;
                        std::transform(searchStr.begin(), searchStr.end(), searchStr.begin(), ::tolower);

                        if (ImGui::BeginChild("FontList", ImVec2(0, 200))) {
                            for (const auto& font : m_systemFonts) {
                                std::string fontNameLower = font.name;
                                std::transform(fontNameLower.begin(), fontNameLower.end(), fontNameLower.begin(), ::tolower);
                                
                                if (!searchStr.empty() && fontNameLower.find(searchStr) == std::string::npos)
                                    continue;

                                bool isSelected = (asset.path == font.path);
                                if (ImGui::Selectable(font.name.c_str(), isSelected)) {
                                    asset.path = font.path;
                                }
                                if (isSelected) ImGui::SetItemDefaultFocus();
                            }
                            ImGui::EndChild();
                        }
                        ImGui::EndCombo();
                    }
                    ImGui::SameLine();
                    if (ImGui::Button("B##font")) {
                        std::string p = browseForFile("*.ttf;*.otf\0");
                        if (!p.empty()) asset.path = p;
                    }
                    ImGui::DragInt("Font Size", &asset.fontSize, 1, 10, 500);
                    // For text assets, we don't strictly need real width/height for placement 
                    // since we'll use drawtext, but we can set defaults.
                    if (asset.width <= 0) { asset.width = 1920; asset.height = 100; }
                }

                ImGui::Separator();
                
                bool isText = (asset.type == AssetType::TEXT);
                const char* itemsFull[] = { "預告前 (獨立)", "正片前 (獨立)", "結尾 (獨立)", "全局疊加 (Bar)", "僅預告期間疊加", "僅正片期間疊加", "客製化時間 (僅正片)" };
                const char* itemsText[] = { "全局疊加 (Bar)", "僅預告期間疊加", "僅正片期間疊加", "客製化時間 (僅正片)" };
                
                int current = (int)asset.placement;
                bool changed = false;

                if (isText) {
                    // Map placement to 0-3 index for the UI combo
                    int textIdx = 0;
                    if (current == (int)AssetPlacement::ALWAYS_ON_TOP) textIdx = 0;
                    else if (current == (int)AssetPlacement::DURING_PREVIEW) textIdx = 1;
                    else if (current == (int)AssetPlacement::DURING_MAIN) textIdx = 2;
                    else if (current == (int)AssetPlacement::CUSTOM) textIdx = 3;
                    else {
                        // If it was a forbidden type, default to ALWAYS_ON_TOP
                        asset.placement = AssetPlacement::ALWAYS_ON_TOP;
                        textIdx = 0;
                    }

                    if (ImGui::Combo("出現位置", &textIdx, itemsText, IM_ARRAYSIZE(itemsText))) {
                        if (textIdx == 0) asset.placement = AssetPlacement::ALWAYS_ON_TOP;
                        else if (textIdx == 1) asset.placement = AssetPlacement::DURING_PREVIEW;
                        else if (textIdx == 2) asset.placement = AssetPlacement::DURING_MAIN;
                        else if (textIdx == 3) asset.placement = AssetPlacement::CUSTOM;
                        changed = true;
                    }
                } else {
                    if (ImGui::Combo("出現位置", &current, itemsFull, IM_ARRAYSIZE(itemsFull))) {
                        asset.placement = (AssetPlacement)current;
                        changed = true;
                    }
                }

                if (changed) {
                    // Reset times if not custom
                    if (asset.placement != AssetPlacement::CUSTOM) {
                        asset.startTime = -1.0f;
                        asset.endTime = -1.0f;
                    } else if (asset.startTime < 0) {
                        asset.startTime = 0.0f;
                    }
                }

                if (asset.placement == AssetPlacement::CUSTOM) {
                    ImGui::Indent();
                    ImGui::Text("時間控制 (相對於剪切後的正片):");
                    ImGui::PushItemWidth(120);
                    ImGui::DragFloat("開始時間 (秒)", &asset.startTime, 0.1f, 0.0f, 3600.0f, "%.1f");
                    ImGui::SameLine();
                    ImGui::DragFloat("結束時間 (秒)", &asset.endTime, 0.1f, -1.0f, 3600.0f, "%.1f");
                    ImGui::PopItemWidth();
                    ImGui::TextDisabled("-1 表示持續到片段結束");
                    ImGui::Unindent();
                }

                                        

                                        ImGui::Separator();

                                        if (asset.width == -1) {

                                            ImGui::TextColored(ImVec4(1, 1, 0, 1), "Probing Media Dimensions...");

                                        } else if (asset.width > 0) {

                                            ImGui::TextColored(ImVec4(0, 1, 0, 1), "Detected Resolution: %d x %d %s", 

                                                asset.width, asset.height, (asset.width > asset.height) ? "(Landscape)" : "(Portrait)");

                                        } else {

                                            ImGui::TextColored(ImVec4(1, 0, 0, 1), "Dimension Detection Failed.");

                                        }

                        

                                        ImGui::Text("Anchor Point (Asset Center):");

                                        ImGui::PushItemWidth(120);

                                        ImGui::DragInt("X Pos", &asset.x, 1.0f, 0, 1920);

                                        ImGui::SameLine();

                                        ImGui::DragInt("Y Pos", &asset.y, 1.0f, 0, 1080);

                                        ImGui::PopItemWidth();

                        

                                        if (ImGui::Button("Center H")) asset.x = 960; 

                                        ImGui::SameLine(); if (ImGui::Button("Center V")) asset.y = 540;

                                        ImGui::SameLine(); if (ImGui::Button("Reset")) { asset.x = 0; asset.y = 0; }

                        

                                        ImGui::Spacing();

                                        

                                        ImVec2 canvas_pos = ImGui::GetCursorScreenPos();

                                        float v_scale = 0.25f; // 1/4 scale

                                        ImVec2 canvas_size = ImVec2(1920 * v_scale, 1080 * v_scale);

                                        

                                        ImDrawList* draw_list = ImGui::GetWindowDrawList();

                                        draw_list->AddRectFilled(canvas_pos, ImVec2(canvas_pos.x + canvas_size.x, canvas_pos.y + canvas_size.y), IM_COL32(10, 10, 10, 255));

                                        draw_list->AddRect(canvas_pos, ImVec2(canvas_pos.x + canvas_size.x, canvas_pos.y + canvas_size.y), IM_COL32(150, 150, 150, 255));

                                        

                                        // --- PREVIEW BOX LOGIC ---

                                        float effW = (asset.width > 0) ? (float)asset.width : 1920.0f;

                                        float effH = (asset.height > 0) ? (float)asset.height : 1080.0f;

                                        

                                        // Mimic FFmpeg's 'force_original_aspect_ratio=decrease'

                                        if (asset.placement != AssetPlacement::ALWAYS_ON_TOP) {

                                            float s_ratio = std::min(1920.0f / effW, 1080.0f / effH);

                                            effW *= s_ratio; effH *= s_ratio;

                                        }

                        

                                        ImVec2 box_size_on_canvas = ImVec2(effW * v_scale, effH * v_scale);

                                        ImVec2 anchor_on_canvas = ImVec2(canvas_pos.x + asset.x * v_scale, canvas_pos.y + asset.y * v_scale);

                                        

                                        // Auxiliary lines (Visual Guide)

                                        draw_list->AddLine(ImVec2(canvas_pos.x, anchor_on_canvas.y), ImVec2(canvas_pos.x + canvas_size.x, anchor_on_canvas.y), IM_COL32(255, 255, 0, 40));

                                        draw_list->AddLine(ImVec2(anchor_on_canvas.x, canvas_pos.y), ImVec2(anchor_on_canvas.x, canvas_pos.y + canvas_size.y), IM_COL32(255, 255, 0, 40));

                        

                                        // Asset Box (Centered on anchor)

                                        ImVec2 p1 = ImVec2(anchor_on_canvas.x - box_size_on_canvas.x/2, anchor_on_canvas.y - box_size_on_canvas.y/2);

                                        ImVec2 p2 = ImVec2(p1.x + box_size_on_canvas.x, p1.y + box_size_on_canvas.y);

                                        

                                        draw_list->PushClipRect(canvas_pos, ImVec2(canvas_pos.x + canvas_size.x, canvas_pos.y + canvas_size.y), true);

                                        if (asset.type == AssetType::MEDIA) {
                                            draw_list->AddRectFilled(p1, p2, IM_COL32(0, 255, 255, 50));
                                            draw_list->AddRect(p1, p2, IM_COL32(0, 255, 255, 180), 0, 0, 2.0f);
                                        } else {
                                            // Optimized Text Preview (use selected font if available)
                                            ImFont* previewFont = getPreviewFont(asset.path);
                                            float textSize = (float)asset.fontSize * v_scale;
                                            ImVec2 textBound = previewFont->CalcTextSizeA(previewFont->FontSize, FLT_MAX, 0.0f, asset.text.c_str());
                                            // Scale text to match fontSize
                                            float textScale = textSize / previewFont->FontSize;
                                            ImVec2 finalSize = ImVec2(textBound.x * textScale, textBound.y * textScale);
                                            
                                            ImVec2 textPos = ImVec2(anchor_on_canvas.x - finalSize.x/2, anchor_on_canvas.y - finalSize.y/2);
                                            
                                            // Text background for readability
                                            draw_list->AddRectFilled(ImVec2(textPos.x - 5, textPos.y - 5), ImVec2(textPos.x + finalSize.x + 5, textPos.y + finalSize.y + 5), IM_COL32(0, 0, 0, 150));
                                            draw_list->AddText(previewFont, textSize, textPos, IM_COL32(255, 255, 255, 255), asset.text.c_str());
                                            draw_list->AddRect(ImVec2(textPos.x - 5, textPos.y - 5), ImVec2(textPos.x + finalSize.x + 5, textPos.y + finalSize.y + 5), IM_COL32(255, 255, 0, 100));
                                        }

                                        

                                        // Crosshair at anchor point

                                        draw_list->AddLine(ImVec2(anchor_on_canvas.x - 10, anchor_on_canvas.y), ImVec2(anchor_on_canvas.x + 10, anchor_on_canvas.y), IM_COL32(255, 0, 0, 255), 2.0f);

                                        draw_list->AddLine(ImVec2(anchor_on_canvas.x, anchor_on_canvas.y - 10), ImVec2(anchor_on_canvas.x, anchor_on_canvas.y + 10), IM_COL32(255, 0, 0, 255), 2.0f);

                                        draw_list->PopClipRect();

                        

                ImGui::InvisibleButton("##canvas", canvas_size);
                if (ImGui::IsItemActive() && ImGui::IsMouseDragging(0)) {
                    ImVec2 mouse = ImGui::GetIO().MousePos;
                    asset.x = (int)((mouse.x - canvas_pos.x) / v_scale);
                    asset.y = (int)((mouse.y - canvas_pos.y) / v_scale);
                    if (asset.x < 0) asset.x = 0; if (asset.x > 1920) asset.x = 1920;
                    if (asset.y < 0) asset.y = 0; if (asset.y > 1080) asset.y = 1080;
                }

                ImGui::Separator();
                ImGui::DragFloat("Fade In (s)", &asset.fadeIn, 0.05f, 0.0f, 2.0f, "%.2f");
                ImGui::DragFloat("Fade Out (s)", &asset.fadeOut, 0.05f, 0.0f, 2.0f, "%.2f");
                if (ImGui::Button("OK", ImVec2(100, 30))) m_assetEditIdx = -1;
                ImGui::End();
            }
        }
        ImGui::End();
    }
    ImGui::End();
}

std::string MainWindow::browseForFile(const char* filter) {
    if (m_dialogActive) return "";
    m_dialogActive = true;
    OPENFILENAMEA ofn; char szFile[260] = { 0 };
    ZeroMemory(&ofn, sizeof(ofn)); ofn.lStructSize = sizeof(ofn);
    ofn.lpstrFile = szFile; ofn.nMaxFile = sizeof(szFile);
    ofn.lpstrFilter = filter; ofn.Flags = OFN_PATHMUSTEXIST | OFN_FILEMUSTEXIST;
    std::string result = "";
    if (GetOpenFileNameA(&ofn) == TRUE) result = ToUtf8(szFile);
    for (int i = 0; i < 5; i++) ImGui::GetIO().MouseDown[i] = false;
    m_dialogActive = false;
    return result;
}

void MainWindow::openFileDialog() {} 
void MainWindow::openSaveDialog() {}