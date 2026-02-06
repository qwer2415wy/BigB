#include "DependencyManager.hpp"
#include <iostream>
#include <fstream>
#include <cstdlib>
#include <filesystem>
#include <windows.h>
#include <shellapi.h>
#include <vector>

namespace fs = std::filesystem;

// Helper to get executable directory
std::string DependencyManager::getAppDir() const {
    wchar_t buffer[MAX_PATH];
    GetModuleFileNameW(NULL, buffer, MAX_PATH);
    fs::path exePath(buffer);
    return exePath.parent_path().string();
}

// Helper for silent execution with WideChar support
bool runSilentCommand(const std::string& utf8Cmd) {
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));

    int wlen = MultiByteToWideChar(CP_UTF8, 0, utf8Cmd.c_str(), -1, NULL, 0);
    std::vector<wchar_t> wbuf(wlen);
    MultiByteToWideChar(CP_UTF8, 0, utf8Cmd.c_str(), -1, wbuf.data(), wlen);

    std::wstring fullCmd = L"cmd.exe /c \"" + std::wstring(wbuf.data()) + L"\"";
    
    if (CreateProcessW(NULL, (LPWSTR)fullCmd.c_str(), NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
        WaitForSingleObject(pi.hProcess, INFINITE);
        DWORD exitCode = 0;
        GetExitCodeProcess(pi.hProcess, &exitCode);
        CloseHandle(pi.hProcess);
        CloseHandle(pi.hThread);
        return exitCode == 0;
    }
    return false;
}

bool DependencyManager::checkFFmpeg() {
    fs::path appDir = getAppDir();
    fs::path localFFmpeg = appDir / m_localToolsDir / "ffmpeg.exe";
    fs::path localFFprobe = appDir / m_localToolsDir / "ffprobe.exe";

    if (fs::exists(localFFmpeg) && fs::exists(localFFprobe)) {
        m_ffmpegPath = localFFmpeg.string();
        m_ffprobePath = localFFprobe.string();
        return true;
    }

    if (isCommandAvailable("ffmpeg -version") && isCommandAvailable("ffprobe -version")) {
        m_ffmpegPath = "ffmpeg";
        m_ffprobePath = "ffprobe";
        return true;
    }

    return false;
}

bool DependencyManager::checkWhisper() {
    fs::path appDir = getAppDir();
    fs::path localWhisper = appDir / m_localToolsDir / "whisper.exe";

    if (fs::exists(localWhisper)) {
        m_whisperPath = localWhisper.string();
        return true;
    } else if (isCommandAvailable("whisper.exe --help")) {
        m_whisperPath = "whisper.exe";
        return true;
    }
    return false;
}

bool DependencyManager::checkWhisperModel(const std::string& modelName) {
    fs::path modelPath = fs::path(getAppDir()) / m_modelDir / ("ggml-" + modelName + ".bin");
    if (fs::exists(modelPath)) {
        m_whisperModelPath = modelPath.string();
        return true;
    }
    return false;
}

bool DependencyManager::hasEncoder(const std::string& encoderName) {
    char tempPath[MAX_PATH];
    GetTempPathA(MAX_PATH, tempPath);
    std::string logFile = std::string(tempPath) + "bigb_enc_check.txt";
    
    // Use the same path-safe execution as other commands
    std::string cmd = "\"" + getFFmpegPath() + "\" -encoders > \"" + logFile + "\" 2>&1";
    
    // Run it silently
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    ZeroMemory(&pi, sizeof(pi));
    // Use WideChar support for cmd execution
    std::wstring wCmd;
    int wlen = MultiByteToWideChar(CP_UTF8, 0, cmd.c_str(), -1, NULL, 0);
    if (wlen > 0) {
        std::vector<wchar_t> wbuf(wlen);
        MultiByteToWideChar(CP_UTF8, 0, cmd.c_str(), -1, wbuf.data(), wlen);
        wCmd = std::wstring(wbuf.data());
    }
    
    std::wstring fullCmd = L"cmd.exe /c " + wCmd;
    if (CreateProcessW(NULL, (LPWSTR)fullCmd.c_str(), NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
        WaitForSingleObject(pi.hProcess, 5000); // 5s timeout
        CloseHandle(pi.hProcess);
        CloseHandle(pi.hThread);
    }
    
    std::ifstream ifs(logFile);
    if (!ifs.is_open()) return false;
    
    std::string line;
    bool found = false;
    while (std::getline(ifs, line)) {
        // Look for the specific encoder string
        if (line.find(encoderName) != std::string::npos) {
            found = true;
            break;
        }
    }
    ifs.close();
    fs::remove(logFile);
    return found;
}

bool DependencyManager::isCommandAvailable(const std::string& cmd) {
    std::string checkCmd = cmd + " > nul 2>&1";
    return std::system(checkCmd.c_str()) == 0;
}

bool DependencyManager::installFFmpeg() {
    fs::path appDir = getAppDir();
    fs::path toolsDir = appDir / m_localToolsDir;
    if (!fs::exists(toolsDir)) fs::create_directories(toolsDir);

    std::string url = "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip";
    std::string zipPath = (toolsDir / "ffmpeg.zip").string();
    
    std::string psDownload = "powershell -NoProfile -Command \"Invoke-WebRequest -Uri '" + url + "' -OutFile '" + zipPath + "'\"";
    if (!runSilentCommand(psDownload)) return false;

    std::string psUnzip = "powershell -NoProfile -Command \"Expand-Archive -Path '" + zipPath + "' -DestinationPath '" + toolsDir.string() + "' -Force\"";
    if (!runSilentCommand(psUnzip)) return false;

    for (auto& p : fs::recursive_directory_iterator(toolsDir)) {
        if (p.path().filename() == "ffmpeg.exe") fs::rename(p.path(), toolsDir / "ffmpeg.exe");
        else if (p.path().filename() == "ffprobe.exe") fs::rename(p.path(), toolsDir / "ffprobe.exe");
    }

    fs::remove(zipPath);
    return checkFFmpeg();
}

bool DependencyManager::downloadWhisperModel(const std::string& modelName) {
    fs::path modelDirPath = fs::path(getAppDir()) / m_modelDir;
    if (!fs::exists(modelDirPath)) fs::create_directories(modelDirPath);

    std::string url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-" + modelName + ".bin";
    std::string outputPath = (modelDirPath / ("ggml-" + modelName + ".bin")).string();
    std::string progressFile = (fs::path(getAppDir()) / "download_progress.txt").string();

    std::string psScript = 
        "$url = '" + url + "'; " +
        "$out = '" + outputPath + "'; " +
        "$prog = '" + progressFile + "'; " +
        "Import-Module BitsTransfer; " +
        "$job = Start-BitsTransfer -Source $url -Destination $out -Description 'DownloadingModel' -Asynchronous; " +
        "while ($job.JobState -eq 'Transferring' -or $job.JobState -eq 'Connecting' -or $job.JobState -eq 'Queued') { " +
        "  if ($job.BytesTotal -gt 0) { $p = [int](($job.BytesTransferred / $job.BytesTotal) * 100); $p | Out-File $prog -Encoding ascii }; " +
        "  Start-Sleep -Milliseconds 500; " +
        "  $job = Get-BitsTransfer -Description 'DownloadingModel' | where { $_.JobId -eq $job.JobId }; " +
        "} " +
        "Complete-BitsTransfer -BitsJob $job; " +
        "\"100\" | Out-File $prog -Encoding ascii"; 
    
    std::string psCommand = "powershell -NoProfile -ExecutionPolicy Bypass -Command \"" + psScript + "\"";
    { std::ofstream ofs(progressFile); ofs << "0"; }

    if (!runSilentCommand(psCommand)) return false;
    m_whisperModelPath = fs::absolute(outputPath).string();
    return true;
}

bool DependencyManager::installWhisper() {
    fs::path appDir = getAppDir();
    fs::path toolsDir = appDir / m_localToolsDir;
    if (!fs::exists(toolsDir)) fs::create_directories(toolsDir);

    std::string url = "https://github.com/ggerganov/whisper.cpp/releases/download/v1.5.4/whisper-cublas-12.2.0-bin-x64.zip"; 
    std::string zipPath = (toolsDir / "whisper.zip").string();
    
    std::string psDownload = "powershell -NoProfile -Command \"Invoke-WebRequest -Uri '" + url + "' -OutFile '" + zipPath + "'\"";
    if (!runSilentCommand(psDownload)) return false;

    std::string psUnzip = "powershell -NoProfile -Command \"Expand-Archive -Path '" + zipPath + "' -DestinationPath '" + toolsDir.string() + "' -Force\"";
    if (!runSilentCommand(psUnzip)) return false;

    for (auto& p : fs::recursive_directory_iterator(toolsDir)) {
        if (p.path().filename().string().find("main.exe") != std::string::npos || 
            p.path().filename().string().find("whisper.exe") != std::string::npos) {
            fs::rename(p.path(), toolsDir / "whisper.exe");
            break;
        }
    }

    fs::remove(zipPath);
    return checkWhisper();
}

std::string DependencyManager::getFFmpegPath() const { return m_ffmpegPath; }
std::string DependencyManager::getFFprobePath() const { return m_ffprobePath; }
std::string DependencyManager::getWhisperPath() const { return m_whisperPath; }
std::string DependencyManager::getWhisperModelPath() const { return m_whisperModelPath; }