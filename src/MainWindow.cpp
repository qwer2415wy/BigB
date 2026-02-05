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
    std::string outputUtf8 = m_outputPathBuf;
    if (strlen(m_filePathBuf) == 0 || outputUtf8.empty()) {
        log("Error: Paths not set.");
        return;
    }
    if (fs::exists(ToWide(outputUtf8))) {
        int msgboxID = MessageBoxW((HWND)m_hwnd, L"Overwrite existing file?", L"Confirm", MB_YESNO);
        if (msgboxID == IDNO) return;
    }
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

        std::string inputUtf8 = m_filePathBuf;
        std::wstring inputWide = ToWide(inputUtf8);
        if (!fs::exists(inputWide)) { log("Error: Input missing."); m_isProcessing = false; return; }

        // Use system temp directory
        wchar_t tempPathW[MAX_PATH];
        GetTempPathW(MAX_PATH, tempPathW);
        fs::path systemTempDir = fs::path(tempPathW);

        std::string audioWav = (systemTempDir / "temp_audio.wav").string();
        std::string whisperJson = audioWav + ".json";
        std::string silenceLog = (systemTempDir / "silence.txt").string();

        log("Step 0: Detecting Video Duration...");
        std::string ffprobe = depMgr.getFFprobePath();
        std::string durLog = (systemTempDir / "dur.txt").string();
        std::string durCmd = "\"" + ffprobe + "\" -v error -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 \"" + inputUtf8 + "\" > \"" + durLog + "\"";
        if (runSystemCommand(durCmd) == 0) {
            std::ifstream ifs(ToWide(durLog).c_str());
            ifs >> m_videoDuration;
            ifs.close();
            fs::remove(ToWide(durLog));
        }

        double tStart = 0.0, tEnd = m_videoDuration;

        log("Step 1: Extracting Audio for Whisper...");
        std::string extractCmd = "\"" + depMgr.getFFmpegPath() + "\" -y -i \"" + inputUtf8 + "\" -ar 16000 -ac 1 -c:a pcm_s16le \"" + audioWav + "\"";
        log("Executing: " + extractCmd);
        if (runSystemCommand(extractCmd) != 0) {
            log("Error: Audio extraction failed.");
        } else {
            if (fs::exists(ToWide(audioWav))) {
                log("Success: Audio extracted, size: " + std::to_string(fs::file_size(ToWide(audioWav))) + " bytes");
            } else {
                log("Error: Audio file not found after extraction!");
            }
        }

        log("Step 2: Running Whisper (Traditional Chinese)...");
        std::string whisperExe = depMgr.getWhisperPath();
        std::string modelPath = depMgr.getWhisperModelPath();
        
        log("Checking Whisper files:");
        log(" - Exe: " + whisperExe + (fs::exists(ToWide(whisperExe)) ? " [OK]" : " [MISSING]"));
        log(" - Model: " + modelPath + (fs::exists(ToWide(modelPath)) ? " [OK]" : " [MISSING]"));
        
        // Redirect whisper stderr to a file for debugging
        std::string whisperErrLog = audioWav + ".err.log";
        // Fixed: changed --initial-prompt to --prompt based on your debug log
        // Added -sow (split on word) for word-level precision
        std::string whisperCmd = "\"" + whisperExe + "\" -m \"" + modelPath + "\" -f \"" + audioWav + "\" -oj -sow -l zh --prompt \"以下是繁體中文內容。\" 2> \"" + whisperErrLog + "\"";
        
        log("Executing Whisper: " + whisperCmd);
        int whisperResult = runSystemCommand(whisperCmd);
        if (whisperResult != 0) {
            log("Error: Whisper failed with code " + std::to_string(whisperResult));
            std::ifstream errFile(ToWide(whisperErrLog).c_str());
            if (errFile.is_open()) {
                std::string errLine;
                while (std::getline(errFile, errLine)) log("Whisper Err: " + errLine);
                errFile.close();
            }
        }

        log("Step 3: Detecting Silence...");
        std::string silenceCmd = "\"" + depMgr.getFFmpegPath() + "\" -i \"" + inputUtf8 + "\" -af silencedetect=n=-40dB:d=0.2 -f null - 2> \"" + silenceLog + "\"";
        runSystemCommand(silenceCmd);

                log("Step 4: Analyzing Keywords...");

                TranscriptionAnalyzer analyzer;

                log("Looking for JSON at: " + whisperJson);

                if (fs::exists(ToWide(whisperJson))) {

                    log("Success: JSON found, size: " + std::to_string(fs::file_size(ToWide(whisperJson))) + " bytes");

                    std::ifstream jsonFile(ToWide(whisperJson).c_str());

                    if (jsonFile.is_open()) {

                        std::stringstream ss; ss << jsonFile.rdbuf();

                        std::string content = ss.str(); // Declare content here

                        analyzer.parseJson(content);

                        jsonFile.close();

        

                        log("--- Whisper Transcription ---");

                        const auto& segments = analyzer.getSegments();

                        if (segments.empty()) {

                            log("(No segments parsed. Raw JSON Preview:)");

                            log(content.substr(0, std::min((size_t)500, content.length())) + "...");

                        }

                        for (const auto& seg : segments) {                    char timeBuf[64];
                    sprintf(timeBuf, "[%.2fs - %.2fs] ", seg.start, seg.end);
                    log(std::string(timeBuf) + seg.text);
                }
                log("-----------------------------");
            }
        } else {
            log("Error: Whisper JSON not found.");
            // Read any remaining error log
            std::ifstream errFile(ToWide(whisperErrLog).c_str());
            if (errFile.is_open()) {
                std::string errLine;
                while (std::getline(errFile, errLine)) log("Whisper Debug: " + errLine);
                errFile.close();
            }
        }

        SilenceDetector sd;
        std::ifstream logFile(ToWide(silenceLog).c_str());
        if (logFile.is_open()) {
            std::stringstream ss; ss << logFile.rdbuf();
            sd.parseLog(ss.str());
            logFile.close();
            
            log("--- Silence Detection Log ---");
            for (const auto& inter : sd.getSilenceIntervals()) {
                char sBuf[128];
                sprintf(sBuf, "Silence: %.3fs - %.3fs (Dur: %.3fs)", inter.start, inter.end, inter.duration);
                log(sBuf);
            }
            log("-----------------------------");
        }

        const auto& actor = m_actorMgr.getActors()[m_currentActorIdx];
        double kwStart = analyzer.findStartKeyword(actor.startKeywords);
        double kwEnd = analyzer.findEndKeyword(actor.endKeywords);

        const auto& segments = analyzer.getSegments();
        if (!segments.empty()) {
            const auto& lastSeg = segments.back();
            if (lastSeg.text.find("好") != std::string::npos || lastSeg.text.find("OK") != std::string::npos) {
                if (kwEnd == 0.0 || kwEnd > lastSeg.start) {
                    kwEnd = lastSeg.start;
                    log("Detected trailing 'Hao/OK', adjusting end point.");
                }
            }
        }

        log("Keywords: StartRef=" + std::to_string(kwStart) + "s, EndRef=" + std::to_string(kwEnd) + "s");

        // Logic for Start:
        double searchStartFrom = 0.0;
        if (kwStart > 0.0 && kwStart < 5.0) {
            searchStartFrom = kwStart;
            log("Countdown detected via Whisper at " + std::to_string(kwStart) + "s.");
        } else {
            if (kwStart >= 5.0) log("Warning: Countdown ignored as false positive (>5s).");
            
            // Refined Blind Skip Logic:
            // p1 = Start of '3', p2 = Start of '2', p3 = Start of Actor
            double p1 = sd.getFirstNonSilentPointAfter(0.0);
            double p2 = sd.getFirstNonSilentPointAfter(p1 + 0.1);
            double p3 = sd.getFirstNonSilentPointAfter(p2 + 0.1);
            
            if (p3 > 0.0 && p3 < 5.0) {
                searchStartFrom = p3;
                log("Blind skip: Skipped two sound bursts, starting at " + std::to_string(searchStartFrom) + "s.");
            } else if (p2 > 0.0 && p2 < 5.0) {
                searchStartFrom = p2;
                log("Blind skip: Skipped one sound burst, starting at " + std::to_string(searchStartFrom) + "s.");
            } else {
                searchStartFrom = p1;
                log("No clear bursts, starting at first sound: " + std::to_string(searchStartFrom) + "s.");
            }
        }
        
        tStart = searchStartFrom; 

        double searchEndLimit = (kwEnd > 0.0) ? kwEnd : m_videoDuration;
        tEnd = sd.getLastNonSilentPointBefore(searchEndLimit, tStart);
        
        if (tEnd <= tStart || tEnd > m_videoDuration) tEnd = m_videoDuration;

        log("Auto-Detected precise points: Start=" + std::to_string(tStart) + "s, End=" + std::to_string(tEnd) + "s");

        fs::remove(ToWide(audioWav));
        fs::remove(ToWide(whisperJson));
        fs::remove(ToWide(silenceLog));

        CommandBuilder cmdBuilder;
        cmdBuilder.setExecutable(depMgr.getFFmpegPath());
        cmdBuilder.setMainVideo(inputUtf8);
        if (actor.introEnabled) cmdBuilder.setIntro(actor.introPath);
        if (actor.trailerEnabled) cmdBuilder.setTrailer(actor.trailerPath);
        if (actor.barEnabled) cmdBuilder.setBar(actor.barPath, "image");
        cmdBuilder.setTrimRange(tStart, tEnd);
        cmdBuilder.setOutput(m_outputPathBuf);

        std::string finalCmd = cmdBuilder.build();
        log("Step 5: Executing Final FFmpeg Render...");
        if (runSystemCommand(finalCmd) != 0) {
            log("Error: Render failed.");
        } else {
            log("SUCCESS: Video created!");
        }
        m_isProcessing = false;
        m_progress = 1.0f;
    } catch (const std::exception& e) { 
        log("Exception in pipeline: " + std::string(e.what()));
        m_isProcessing = false; 
    } catch (...) { 
        log("Unknown error in pipeline.");
        m_isProcessing = false; 
    }
}

void MainWindow::openFileDialog() {
    OPENFILENAMEA ofn;
    char szFile[260] = { 0 };
    ZeroMemory(&ofn, sizeof(ofn));
    ofn.lStructSize = sizeof(ofn);
    ofn.lpstrFile = szFile;
    ofn.nMaxFile = sizeof(szFile);
    ofn.lpstrFilter = "Video Files\0*.mp4;*.mov\0All Files\0*.*\0";
    ofn.Flags = OFN_PATHMUSTEXIST | OFN_FILEMUSTEXIST;
    if (GetOpenFileNameA(&ofn) == TRUE) {
        std::string utf8Path = ToUtf8(szFile);
        strncpy(m_filePathBuf, utf8Path.c_str(), sizeof(m_filePathBuf) - 1);
        log("Video selected: " + utf8Path);
    }
}

unsigned int MainWindow::loadTextureFromFile(const char* filename) {
    return 0; 
}

void MainWindow::Render() {
    const ImGuiViewport* viewport = ImGui::GetMainViewport();
    ImGui::SetNextWindowPos(viewport->WorkPos);
    ImGui::SetNextWindowSize(viewport->WorkSize);
    ImGui::Begin("Main Panel", nullptr, ImGuiWindowFlags_NoDecoration);

    ImGui::Text("Full-Auto Video Automation Tool (Whisper Powered)");
    ImGui::Separator();

    if (ImGui::Button("Select Video Source")) openFileDialog();
    ImGui::SameLine(); ImGui::TextUnformatted(m_filePathBuf);

    ImGui::Separator();
    ImGui::TextColored(ImVec4(0, 1, 0, 1), "Fully Automated Workflow:");
    ImGui::BulletText("Whisper AI: Detects start keywords (e.g., '3, 2').");
    ImGui::BulletText("Whisper AI: Detects end keywords (e.g., 'Bye Bye').");
    ImGui::BulletText("FFmpeg: Refines cuts with silence detection.");
    ImGui::BulletText("Final Render: Composes intro, bar, and trailer.");

    ImGui::Separator();
    if (m_isProcessing) {
        ImGui::Button("PROCESSING...", ImVec2(200, 40));
    } else {
        if (ImGui::Button("START FULL AUTO RENDER", ImVec2(200, 40))) startProcessing();
    }

    ImGui::Text("Logs:");
    ImGui::InputTextMultiline("##logs", (char*)m_logBuffer.c_str(), m_logBuffer.size() + 1, ImVec2(-1, -1), ImGuiInputTextFlags_ReadOnly);
    ImGui::End();
}

void MainWindow::openSaveDialog() {} 
std::string MainWindow::browseForFile(const char* f) { return ""; } 
