#include "DependencyManager.hpp"
#include <iostream>
#include <fstream>
#include <cstdlib>
#include <filesystem>
#include <windows.h>
#include <shellapi.h>
#include <vector>

namespace fs = std::filesystem;

namespace {
const char* kWhisperExecutableCandidates[] = {
    "whisper.exe",
    "whisper-cli.exe",
    "main.exe"
};
}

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

bool runVisibleCommand(const std::string& utf8Cmd) {
    return std::system(utf8Cmd.c_str()) == 0;
}

bool DependencyManager::checkFFmpeg() {
    fs::path appDir = getAppDir();
    fs::path localFFmpeg = appDir / m_localToolsDir / "ffmpeg.exe";
    fs::path localFFprobe = appDir / m_localToolsDir / "ffprobe.exe";

    if (fs::exists(localFFmpeg) && fs::exists(localFFprobe)) {
        m_ffmpegPath = (const char*)localFFmpeg.u8string().c_str();
        m_ffprobePath = (const char*)localFFprobe.u8string().c_str();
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
    for (const char* candidate : kWhisperExecutableCandidates) {
        fs::path localWhisper = appDir / m_localToolsDir / candidate;
        if (fs::exists(localWhisper)) {
            m_whisperPath = (const char*)localWhisper.u8string().c_str();
            return true;
        }
    }

    for (const char* candidate : kWhisperExecutableCandidates) {
        std::string command = std::string(candidate) + " --help";
        if (isCommandAvailable(command)) {
            m_whisperPath = candidate;
            return true;
        }
    }
    return false;
}

bool DependencyManager::checkWhisperModel(const std::string& modelName) {
    fs::path modelPath = fs::path(getAppDir()) / m_modelDir / ("ggml-" + modelName + ".bin");
    if (fs::exists(modelPath)) {
        m_whisperModelPath = (const char*)modelPath.u8string().c_str();
        return true;
    }
    return false;
}

bool DependencyManager::hasEncoder(const std::string& encoderName) {
    // Real-world test: Try to encode a tiny blank video with the target encoder
    // This verifies both FFmpeg support and Driver/Hardware compatibility.
    std::string testCmd = "\"" + getFFmpegPath() + "\" -f lavfi -i nullsrc -c:v " + encoderName + " -t 0.01 -f null -";
    
    STARTUPINFOW si;
    PROCESS_INFORMATION pi;
    ZeroMemory(&si, sizeof(si));
    si.cb = sizeof(si);
    si.dwFlags |= STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    ZeroMemory(&pi, sizeof(pi));
    
    std::wstring wCmd;
    int wlen = MultiByteToWideChar(CP_UTF8, 0, testCmd.c_str(), -1, NULL, 0);
    if (wlen > 0) {
        std::vector<wchar_t> wbuf(wlen);
        MultiByteToWideChar(CP_UTF8, 0, testCmd.c_str(), -1, wbuf.data(), wlen);
        wCmd = std::wstring(wbuf.data());
    }
    
    std::wstring fullCmd = L"cmd.exe /c \"" + wCmd + L"\"";
    if (CreateProcessW(NULL, (LPWSTR)fullCmd.c_str(), NULL, NULL, FALSE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
        WaitForSingleObject(pi.hProcess, 3000); // 3s timeout
        DWORD exitCode = 0;
        GetExitCodeProcess(pi.hProcess, &exitCode);
        CloseHandle(pi.hProcess);
        CloseHandle(pi.hThread);
        return (exitCode == 0); // If exit code is 0, the GPU encoder is working!
    }
    return false;
}

bool DependencyManager::isCommandAvailable(const std::string& cmd) {
    std::string checkCmd = cmd + " > nul 2>&1";
    return std::system(checkCmd.c_str()) == 0;
}

bool DependencyManager::installFFmpeg(bool showProgress) {
    fs::path appDir = getAppDir();
    fs::path toolsDir = appDir / m_localToolsDir;
    if (!fs::exists(toolsDir)) fs::create_directories(toolsDir);

    std::string url = "https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip";
    std::string zipPath = (toolsDir / "ffmpeg.zip").string();
    
    std::string psDownload = "powershell -NoProfile -Command \"$ProgressPreference='Continue'; Invoke-WebRequest -Uri '" + url + "' -OutFile '" + zipPath + "'\"";
    if (showProgress) {
        if (!runVisibleCommand(psDownload)) return false;
    } else {
        if (!runSilentCommand(psDownload)) return false;
    }

    std::string psUnzip = "powershell -NoProfile -Command \"Expand-Archive -Path '" + zipPath + "' -DestinationPath '" + toolsDir.string() + "' -Force\"";
    if (showProgress) {
        if (!runVisibleCommand(psUnzip)) return false;
    } else {
        if (!runSilentCommand(psUnzip)) return false;
    }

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

bool DependencyManager::installWhisper(bool showProgress) {
    fs::path appDir = getAppDir();
    fs::path toolsDir = appDir / m_localToolsDir;
    if (!fs::exists(toolsDir)) fs::create_directories(toolsDir);

    std::string url = "https://github.com/ggerganov/whisper.cpp/releases/download/v1.5.4/whisper-cublas-12.2.0-bin-x64.zip"; 
    std::string zipPath = (toolsDir / "whisper.zip").string();
    
    std::string psDownload = "powershell -NoProfile -Command \"$ProgressPreference='Continue'; Invoke-WebRequest -Uri '" + url + "' -OutFile '" + zipPath + "'\"";
    if (showProgress) {
        if (!runVisibleCommand(psDownload)) return false;
    } else {
        if (!runSilentCommand(psDownload)) return false;
    }

    std::string psUnzip = "powershell -NoProfile -Command \"Expand-Archive -Path '" + zipPath + "' -DestinationPath '" + toolsDir.string() + "' -Force\"";
    if (showProgress) {
        if (!runVisibleCommand(psUnzip)) return false;
    } else {
        if (!runSilentCommand(psUnzip)) return false;
    }

    for (const char* candidate : kWhisperExecutableCandidates) {
        for (auto& p : fs::recursive_directory_iterator(toolsDir)) {
            if (p.path().filename() == candidate) {
                fs::rename(p.path(), toolsDir / candidate);
                fs::remove(zipPath);
                return checkWhisper();
            }
        }
    }

    fs::remove(zipPath);
    return false;
}

std::string DependencyManager::getFFmpegPath() const { return m_ffmpegPath; }
std::string DependencyManager::getFFprobePath() const { return m_ffprobePath; }
std::string DependencyManager::getWhisperPath() const { return m_whisperPath; }
std::string DependencyManager::getWhisperModelPath() const { return m_whisperModelPath; }
