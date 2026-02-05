#include "MainWindow.hpp"
#include <windows.h>
#include <commdlg.h>
#include <iostream>
#include <fstream>
#include <vector>
#include <filesystem>
#include "DependencyManager.hpp"

namespace fs = std::filesystem;
#include "CommandBuilder.hpp"
#include "TranscriptionAnalyzer.hpp"
#include "SilenceDetector.hpp"

// Helper to convert UTF-8 to WideChar (UTF-16)
std::wstring ToWide(const std::string& utf8) {
    if (utf8.empty()) return L"";
    int wlen = MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, NULL, 0);
    std::vector<wchar_t> wbuf(wlen);
    MultiByteToWideChar(CP_UTF8, 0, utf8.c_str(), -1, wbuf.data(), wlen);
    return std::wstring(wbuf.data());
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

MainWindow::MainWindow(void* nativeWindow) : m_hwnd(nativeWindow) {
    if (!m_actorMgr.load()) {
        m_actorMgr.save(); // Save defaults
    }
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
}

// Helper to execute UTF-8 commands on Windows using CreateProcessW
int runSystemCommand(const std::string& utf8Cmd) {
    std::string wrappedCmd = "\"" + utf8Cmd + "\"";
    int wlen = MultiByteToWideChar(CP_UTF8, 0, wrappedCmd.c_str(), -1, NULL, 0);
    if (wlen <= 0) return -1;
    std::vector<wchar_t> wbuf(wlen);
    MultiByteToWideChar(CP_UTF8, 0, wrappedCmd.c_str(), -1, wbuf.data(), wlen);
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));
    std::wstring fullCmd = L"cmd.exe /c " + std::wstring(wbuf.data());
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
        DependencyManager depMgr;
        depMgr.checkFFmpeg();
        depMgr.checkWhisper();
        depMgr.checkWhisperModel("base");

        wchar_t tempPathW[MAX_PATH];
        GetTempPathW(MAX_PATH, tempPathW);
        fs::path systemTempDir = fs::path(tempPathW);

        auto processVideo = [&](const std::string& input, const std::string& label, float progBase) -> std::pair<double, double> {
            if (input.empty()) return {0.0, -1.0};
            log("Analyzing " + label + "...");
            m_progress = progBase + 0.05f;
            
            double duration = 0.0;
            std::string durLog = (systemTempDir / (label + "_dur.txt")).string();
            std::string durCmd = "\"" + depMgr.getFFprobePath() + "\" -v error -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 \"" + input + "\" > \"" + durLog + "\"";
            if (runSystemCommand(durCmd) == 0) {
                std::ifstream ifs(ToWide(durLog).c_str()); ifs >> duration; ifs.close(); fs::remove(ToWide(durLog));
            }

            std::string audioWav = (systemTempDir / (label + "_temp.wav")).string();
            const double HEAD_SIZE = 5.0;
            const double TAIL_SIZE = 10.0;
            bool isLong = (duration > (HEAD_SIZE + TAIL_SIZE + 5.0));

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
            m_progress = progBase + 0.15f;

            std::string whisperJson = audioWav + ".json";
            std::string whisperCmd = "\"" + depMgr.getWhisperPath() + "\" -m \"" + depMgr.getWhisperModelPath() + "\" -f \"" + audioWav + "\" -oj -sow -l zh --prompt \"以下是繁體中文內容。\"";
            runSystemCommand(whisperCmd);
            m_progress = progBase + 0.25f;

            std::string silenceLog = audioWav + ".silence.txt";
            std::string silenceCmd = "\"" + depMgr.getFFmpegPath() + "\" -i \"" + input + "\" "
                                     "-af \"aselect='lt(t," + std::to_string(HEAD_SIZE + 2.0) + ")+gt(t," + std::to_string(duration - TAIL_SIZE - 2.0) + ")',silencedetect=n=-40dB:d=0.1\" "
                                     "-f null - 2> \"" + silenceLog + "\"";
            runSystemCommand(silenceCmd);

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

            const auto& segments = analyzer.getSegments();
            if (!segments.empty()) {
                const auto& lastSeg = segments.back();
                if (lastSeg.text.find("好") != std::string::npos || lastSeg.text.find("OK") != std::string::npos) {
                    double gLastS = lastSeg.start;
                    if (isLong && lastSeg.start > HEAD_SIZE) gLastS = (lastSeg.start - HEAD_SIZE) + (duration - TAIL_SIZE);
                    if (globalKwEnd == 0.0 || globalKwEnd > gLastS) globalKwEnd = gLastS;
                }
            }
            double searchEndLimit = (globalKwEnd > 0.0) ? globalKwEnd : duration;
            double tE = sd.getLastNonSilentPointBefore(searchEndLimit, tS);

            fs::remove(ToWide(audioWav)); fs::remove(ToWide(whisperJson)); fs::remove(ToWide(silenceLog));
            m_progress = progBase + 0.35f;
            return {tS, tE};
        };

        auto resP = processVideo(m_previewPathBuf, "Preview", 0.0f);
        auto resM = processVideo(m_mainPathBuf, "Main", 0.4f);

        log("Step 5: Final Rendering...");
        m_progress = 0.85f;
        CommandBuilder cmd;
        cmd.setExecutable(depMgr.getFFmpegPath());
        if (m_previewPathBuf[0] != '\0') cmd.setPreview(m_previewPathBuf, resP.first, resP.second);
        cmd.setMainVideo(m_mainPathBuf, resM.first, resM.second);

        const auto& actor = m_actorMgr.getActors()[m_currentActorIdx];
        cmd.setActorAssets(actor.assets);
        cmd.setOutput(m_outputPathBuf);

        if (runSystemCommand(cmd.build()) == 0) log("SUCCESS: BigB video created!");
        else log("Error: Render failed.");

        m_isProcessing = false;
        m_progress = 1.0f;
    } catch (...) { m_isProcessing = false; }
}

unsigned int MainWindow::loadTextureFromFile(const char* filename) { return 0; }

void MainWindow::Render() {
    const ImGuiViewport* viewport = ImGui::GetMainViewport();
    ImGui::SetNextWindowPos(viewport->WorkPos); ImGui::SetNextWindowSize(viewport->WorkSize);
    ImGui::Begin("Main Panel", nullptr, ImGuiWindowFlags_NoDecoration);

    ImGui::Text("Full-Auto Video Automation Tool (BigB)");
    ImGui::Separator();

    auto& actors = m_actorMgr.getActors();
    ImGui::Text("Step 1: Select Actor Profile");
    if (!actors.empty()) {
        if (ImGui::BeginCombo("##ActorCombo", actors[m_currentActorIdx].name.c_str())) {
            for (int n = 0; n < (int)actors.size(); n++) if (ImGui::Selectable(actors[n].name.c_str(), m_currentActorIdx == n)) m_currentActorIdx = n;
            ImGui::EndCombo();
        }
    }
    ImGui::SameLine(); if (ImGui::Button("Manage Actors...")) m_showActorEditor = true;

    ImGui::Separator();
    ImGui::Text("Step 2: Select Video Sources");
    if (ImGui::Button("Browse Preview...")) { std::string p = browseForFile("*.mp4;*.mov\0"); if (!p.empty()) strncpy(m_previewPathBuf, p.c_str(), 255); }
    ImGui::SameLine(); ImGui::TextUnformatted(m_previewPathBuf[0] == '\0' ? "(None)" : m_previewPathBuf);
    if (ImGui::Button("Browse Main Feature...")) { std::string p = browseForFile("*.mp4;*.mov\0"); if (!p.empty()) strncpy(m_mainPathBuf, p.c_str(), 255); }
    ImGui::SameLine(); ImGui::TextUnformatted(m_mainPathBuf[0] == '\0' ? "(None)" : m_mainPathBuf);

    ImGui::Separator();
    if (m_isProcessing) { ImGui::ProgressBar(m_progress, ImVec2(-1, 0)); ImGui::TextColored(ImVec4(1, 1, 0, 1), "Processing..."); }
    else if (ImGui::Button("START FULL AUTO RENDER", ImVec2(200, 40))) startProcessing();

    ImGui::Text("Logs:");
    ImGui::InputTextMultiline("##logs", (char*)m_logBuffer.c_str(), m_logBuffer.size() + 1, ImVec2(-1, -1), ImGuiInputTextFlags_ReadOnly);

    // --- Actor Manager ---
    if (m_showActorEditor) {
        ImGui::Begin("Actor Asset Manager", &m_showActorEditor, ImGuiWindowFlags_AlwaysAutoResize);
        static int editingIdx = -1;

        if (ImGui::BeginChild("ActorList", ImVec2(150, 300), true)) {
            for (int i = 0; i < (int)actors.size(); i++) {
                if (ImGui::Selectable(actors[i].name.c_str(), editingIdx == i)) { 
                    editingIdx = i; 
                    m_assetEditIdx = -1; 
                }
            }
            ImGui::EndChild();
        }
        ImGui::SameLine();
        if (editingIdx != -1) {
            auto& a = actors[editingIdx];
            ImGui::BeginGroup();
            
            char nB[128]; strncpy(nB, a.name.c_str(), 127);
            if (ImGui::InputText("Actor Name", nB, 128)) a.name = nB;
            
            ImGui::Separator();
            ImGui::Text("Assets (Count: %d):", (int)a.assets.size());
            for (int i = 0; i < (int)a.assets.size(); i++) {
                auto& asset = a.assets[i];
                ImGui::PushID(i);
                ImGui::Checkbox("##en", &asset.enabled); ImGui::SameLine();
                ImGui::Text("%s", asset.name.c_str()); ImGui::SameLine();
                
                if (ImGui::Button("Edit")) {
                    m_assetEditIdx = i;
                    log("DEBUG: Edit clicked for Asset [" + asset.name + "] at index " + std::to_string(i));
                }
                
                ImGui::SameLine();
                if (ImGui::Button("X")) { 
                    log("DEBUG: Removing Asset at index " + std::to_string(i));
                    a.assets.erase(a.assets.begin() + i); 
                    m_assetEditIdx = -1; 
                }
                ImGui::PopID();
            }
            if (ImGui::Button("Add New Asset")) { 
                AssetConfig na; na.name = "New Asset"; a.assets.push_back(na); 
                m_assetEditIdx = (int)a.assets.size() - 1;
                log("DEBUG: Added New Asset. Total count: " + std::to_string(a.assets.size()));
            }
            if (ImGui::Button("Save Actor")) {
                m_actorMgr.save();
                log("DEBUG: Actor data saved to disk.");
            }
            ImGui::EndGroup();

            // --- Individual Asset Editor Popup ---
            if (m_assetEditIdx != -1 && m_assetEditIdx < (int)a.assets.size()) {
                auto& asset = a.assets[m_assetEditIdx];
                ImGui::SetNextWindowSize(ImVec2(450, 500), ImGuiCond_Appearing);
                if (ImGui::Begin("Edit Asset Properties", nullptr, ImGuiWindowFlags_NoCollapse)) {
                    
                    char abB[128]; strncpy(abB, asset.name.c_str(), 127);
                    if (ImGui::InputText("Asset Name", abB, 128)) asset.name = abB;

                    char apB[256]; strncpy(apB, asset.path.c_str(), 255);
                    if (ImGui::InputText("Path", apB, 256)) asset.path = apB;
                    ImGui::SameLine(); 
                    if (ImGui::Button("B##ap")) { 
                        std::string p = browseForFile("*.mp4;*.mov;*.png\0"); 
                        if(!p.empty()) { asset.path = p; log("DEBUG: Asset path updated: " + p); }
                    }

                    const char* items[] = { "Before Preview", "Between Preview/Main", "After Main", "Always On Top" };
                    int current_item = (int)asset.placement;
                    if (ImGui::Combo("Placement", &current_item, items, IM_ARRAYSIZE(items))) {
                        asset.placement = (AssetPlacement)current_item;
                        log("DEBUG: Asset placement changed to " + std::to_string(current_item));
                    }

                    ImGui::Separator();
                    ImGui::Text("Transform:");
                    ImGui::DragInt("X Offset", &asset.x);
                    ImGui::DragInt("Y Offset", &asset.y);
                    
                    ImGui::Separator();
                    ImGui::Text("Effects:");
                    ImGui::DragFloat("Fade In (s)", &asset.fadeIn, 0.1f, 0.0f, 5.0f);
                    ImGui::DragFloat("Fade Out (s)", &asset.fadeOut, 0.1f, 0.0f, 5.0f);
                    
                    ImGui::Separator();
                    ImGui::TextColored(ImVec4(0, 1, 1, 1), "Sequence Timing:");
                    ImGui::DragFloat("Overlap Next (s)", &asset.overlapNext, 0.1f, 0.0f, 5.0f);
                    ImGui::TextWrapped("Overlap Next: How many seconds the NEXT clip should start BEFORE this one ends.");

                    if (ImGui::Button("OK", ImVec2(120, 40))) {
                        log("DEBUG: Closing Asset Editor.");
                        m_assetEditIdx = -1;
                    }
                    ImGui::End();
                }
            }
        }
        if (ImGui::Button("Close Manager")) {
            m_showActorEditor = false;
            log("DEBUG: Closing Actor Manager.");
        }
        ImGui::End();
    }
    ImGui::End();
}

std::string MainWindow::browseForFile(const char* filter) {
    OPENFILENAMEA ofn; char szFile[260] = { 0 };
    ZeroMemory(&ofn, sizeof(ofn)); ofn.lStructSize = sizeof(ofn);
    ofn.lpstrFile = szFile; ofn.nMaxFile = sizeof(szFile);
    ofn.lpstrFilter = filter; ofn.Flags = OFN_PATHMUSTEXIST | OFN_FILEMUSTEXIST;
    if (GetOpenFileNameA(&ofn) == TRUE) return ToUtf8(szFile);
    return "";
}

void MainWindow::openFileDialog() {} 
void MainWindow::openSaveDialog() {}